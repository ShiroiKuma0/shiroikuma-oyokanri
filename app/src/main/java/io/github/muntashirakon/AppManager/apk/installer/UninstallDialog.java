// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import android.Manifest;
import android.annotation.UserIdInt;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.UserHandleHidden;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.appcompat.app.AlertDialog;
import androidx.annotation.WorkerThread;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.ActivityManagerCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.fonts.ColorPrefs;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.profiles.ProtectedAppsProfile;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.utils.BroadcastUtils;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.ScrollableDialogBuilder;

/**
 * Fork (白い熊, 2026-12-30): the one uninstall dialog for a single app — the main list's pane, App
 * info and the 盗み見 page all ask through it. It names the app, says in red what is lost, offers to
 * keep the data and, for an updated system app, to remove only the updates.
 *
 * <p>An app of the 必要 profile is refused before anything is asked. Every privileged question runs
 * on a worker: it may wait for the privileged server to be bound.
 */
public final class UninstallDialog {
    public static final String TAG = UninstallDialog.class.getSimpleName();

    public interface Listener {
        /** The uninstallation starts; show progress. */
        @UiThread
        default void onStarted() {
        }

        /** It ended. The toast has been shown already. */
        @UiThread
        void onFinished(boolean successful, boolean updatesOnly);
    }

    private UninstallDialog() {
    }

    @UiThread
    public static void show(@NonNull Activity activity, @NonNull String packageName, @UserIdInt int userId,
                            @Nullable CharSequence appLabel, @Nullable Listener listener) {
        final CharSequence label = appLabel != null ? appLabel : packageName;
        ThreadUtils.postOnBackgroundThread(() -> {
            if (ProtectedAppsProfile.isProtected(packageName)) {
                ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(R.string.protected_profile_block, label));
                return;
            }
            if (userId != UserHandleHidden.myUserId()
                    && !SelfPermissions.checkSelfOrRemotePermission(Manifest.permission.DELETE_PACKAGES)) {
                // Another user's app and no privilege to remove it: the platform's own uninstaller.
                ThreadUtils.postOnMainThread(() -> openPlatformUninstaller(packageName, userId));
                return;
            }
            int flags = 0;
            try {
                flags = PackageManagerCompat.getApplicationInfo(packageName,
                        PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES
                                | PackageManagerCompat.MATCH_DISABLED_COMPONENTS
                                | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES, userId).flags;
            } catch (Throwable th) {
                Log.w(TAG, "No application info for " + packageName, th);
            }
            final boolean system = (flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            final boolean updatedSystem = (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            ThreadUtils.postOnMainThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                ask(activity, packageName, userId, label, system, updatedSystem, listener);
            });
        });
    }

    @UiThread
    private static void ask(@NonNull Activity activity, @NonNull String packageName, @UserIdInt int userId,
                            @NonNull CharSequence label, boolean system, boolean updatedSystem,
                            @Nullable Listener listener) {
        ScrollableDialogBuilder builder = new ScrollableDialogBuilder(activity,
                message(activity, packageName, system))
                .setTitle(activity.getString(R.string.uninstall_app, label))
                .setCheckboxLabel(R.string.keep_data_and_app_signing_signatures)
                // Fork: the safe choice is the main button (see Pills).
                .setNegativeButton(R.string.uninstall, (dialog, which, keepData) ->
                        run(activity, packageName, userId, keepData, label, false, listener))
                .setPositiveButton(R.string.cancel, null);
        if (updatedSystem) {
            builder.setNeutralButton(R.string.uninstall_updates, (dialog, which, keepData) ->
                    run(activity, packageName, UserHandleHidden.USER_ALL, keepData, label, true, listener));
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        TextView keepData = dialog.findViewById(android.R.id.checkbox);
        if (keepData != null) keepData.setTextColor(ForkPalette.get(activity, ForkPalette.DIALOG_TEXT));
    }

    @NonNull
    private static CharSequence message(@NonNull Context context, @NonNull String packageName, boolean system) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(packageName);
        sb.setSpan(new ForegroundColorSpan(ColorPrefs.getColor(context, ColorPrefs.SETTINGS_DESCRIPTION)),
                0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append("\n\n").append(context.getString(system
                ? R.string.uninstall_system_app_message : R.string.uninstall_app_message)).append("\n\n");
        int start = sb.length();
        sb.append(context.getString(R.string.uninstall_warning));
        sb.setSpan(new ForegroundColorSpan(ForkPalette.get(context, ForkPalette.DELETE)), start, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    @UiThread
    private static void run(@NonNull Activity activity, @NonNull String packageName, @UserIdInt int userId,
                            boolean keepData, @NonNull CharSequence label, boolean updatesOnly,
                            @Nullable Listener listener) {
        final Context context = activity.getApplicationContext();
        if (listener != null) listener.onStarted();
        ThreadUtils.postOnBackgroundThread(() -> {
            final boolean successful = uninstall(packageName, userId, keepData, label);
            if (successful) {
                // The platform's own broadcast does not come for every app (a hidden one, a system
                // app removed for one user), so the list is told here.
                BroadcastUtils.sendPackageAltered(context, new String[]{packageName});
            }
            ThreadUtils.postOnMainThread(() -> {
                int message;
                if (updatesOnly) {
                    message = successful ? R.string.update_uninstalled_successfully
                            : R.string.failed_to_uninstall_updates;
                } else {
                    message = successful ? R.string.uninstalled_successfully : R.string.failed_to_uninstall;
                }
                UIUtils.displayLongToast(message, label);
                if (listener != null && !activity.isDestroyed()) listener.onFinished(successful, updatesOnly);
            });
        });
    }

    @WorkerThread
    private static boolean uninstall(@NonNull String packageName, @UserIdInt int userId, boolean keepData,
                                     @NonNull CharSequence label) {
        try {
            PackageInstallerCompat installer = PackageInstallerCompat.getNewInstance();
            installer.setAppLabel(label);
            return installer.uninstall(packageName, userId, keepData);
        } catch (Throwable th) {
            Log.e(TAG, "Uninstall failed for " + packageName, th);
            return false;
        }
    }

    @UiThread
    private static void openPlatformUninstaller(@NonNull String packageName, @UserIdInt int userId) {
        try {
            Intent intent = new Intent(Intent.ACTION_DELETE);
            intent.setData(Uri.parse("package:" + packageName));
            ActivityManagerCompat.startActivity(intent, userId);
        } catch (Throwable th) {
            UIUtils.displayLongToast("Error: " + th.getLocalizedMessage());
        }
    }
}
