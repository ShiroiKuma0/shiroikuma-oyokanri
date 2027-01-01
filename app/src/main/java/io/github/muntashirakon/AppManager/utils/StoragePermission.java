// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCaller;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;

import io.github.muntashirakon.AppManager.BuildConfig;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.self.SelfPermissions;

public class StoragePermission {
    @NonNull
    public static StoragePermission init(@NonNull ActivityResultCaller caller) {
        return new StoragePermission(caller);
    }

    public interface StoragePermissionCallback {
        void onResult(boolean granted);
    }

    private BetterActivityResult<String, Boolean> mStoragePerm;
    @RequiresApi(api = Build.VERSION_CODES.R)
    private BetterActivityResult<Intent, ActivityResult> mStoragePermApi30;

    private StoragePermission(@NonNull ActivityResultCaller caller) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mStoragePermApi30 = BetterActivityResult.registerForActivityResult(caller, new ActivityResultContracts.StartActivityForResult());
        } else {
            mStoragePerm = BetterActivityResult.registerForActivityResult(caller, new ActivityResultContracts.RequestPermission());
        }
    }

    @SuppressWarnings("InlinedApi")
    public void request(@Nullable StoragePermissionCallback callback) {
        if (SelfPermissions.checkSelfStoragePermission()) {
            if (callback != null) callback.onResult(true);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openPage(callback);
        } else {
            mStoragePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE, result -> {
                if (callback != null) {
                    callback.onResult(SelfPermissions.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE));
                }
            });
        }
    }

    public void request() {
        request(null);
    }

    /** Fork (2026-12-31): Android’s page with the switch for this very app, also when it is on already. */
    @RequiresApi(api = Build.VERSION_CODES.R)
    public void openPage(@Nullable StoragePermissionCallback callback) {
        BetterActivityResult.OnActivityResult<ActivityResult> back = result -> {
            if (callback != null) callback.onResult(Environment.isExternalStorageManager());
        };
        try {
            mStoragePermApi30.launch(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.fromParts("package", BuildConfig.APPLICATION_ID, null)), back);
        } catch (ActivityNotFoundException e) {
            try {
                mStoragePermApi30.launch(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), back);
            } catch (ActivityNotFoundException none) {
                back.onActivityResult(null);
            }
        }
    }

    /** Whether this process has asked at a start already. */
    private static boolean sAsked;

    public static boolean isAsked() {
        return sAsked;
    }

    /**
     * Fork (白い熊, 2026-12-31): “All files access” is checked at every start by hand and requested right
     * there. {@code then} runs once it is granted, refused or put off; at once when it is granted already.
     *
     * @param onAnswer runs with the tap on a button, before {@code then}
     * @return the dialog, or null when there was nothing to ask
     */
    @Nullable
    public AlertDialog askAtStart(@NonNull Activity activity, @Nullable Runnable onAnswer, @NonNull Runnable then) {
        sAsked = true;
        // Before Android 11 there is no such access.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
            then.run();
            return null;
        }
        Runnable later = () -> {
            if (onAnswer != null) onAnswer.run();
            then.run();
        };
        return ForkDialog.present(ForkDialog.builder(activity)
                .setTitle(R.string.storage_ask_title)
                .setMessage(R.string.storage_ask_text)
                .setPositiveButton(R.string.storage_ask_grant, (d, w) -> {
                    if (onAnswer != null) onAnswer.run();
                    openPage(granted -> then.run());
                })
                .setNegativeButton(R.string.storage_ask_later, (d, w) -> later.run())
                .setOnCancelListener(d -> later.run()));
    }

}
