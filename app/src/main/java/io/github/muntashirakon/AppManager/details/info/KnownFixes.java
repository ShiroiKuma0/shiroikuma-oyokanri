// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.app.AppOpsManager;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.snooping.SnoopingCatalog;

/**
 * Fork (白い熊, +141): one-tap fixes for a named app — an app-op that app needs set a certain way on
 * this phone, offered as a pill in its app info so that it can be put right without a cable.
 *
 * <p><b>A new case is one line in {@link #FIXES}</b>: the package, the op by its {@code AppOpsManager}
 * name, the mode it must have, and the texts. Nothing here is applied by itself; the pill shows
 * whether the fix is in place and writes it when tapped.
 *
 * <p>The first entry, and the reason this exists (2026-11-30): Android Auto 18.2 paints its wallpaper
 * into the area a car reserves with content insets — a blue frame — unless its own setting "Use
 * phone's wallpaper" is on. On the Mate XT that setting switched itself off silently: the wallpaper
 * read is checked against {@code READ_MEDIA_IMAGES}, whose uid mode is {@code ignore} because 18.2
 * holds all-files access but no longer requests the old storage permission, and the Android 12 base
 * does not take all-files access for it. See {@code .claude/reference/installer-downgrade.md}.
 */
final class KnownFixes {
    static final class Fix {
        @NonNull
        final String packageName;
        /** The op's {@code AppOpsManager} name without the {@code OP_} prefix, as {@code appops} prints it. */
        @NonNull
        final String opName;
        @AppOpsManagerCompat.Mode
        final int mode;
        @StringRes
        final int labelRes;
        @StringRes
        final int descriptionRes;
        @DrawableRes
        final int iconRes;

        Fix(@NonNull String packageName, @NonNull String opName, @AppOpsManagerCompat.Mode int mode,
            @StringRes int labelRes, @StringRes int descriptionRes, @DrawableRes int iconRes) {
            this.packageName = packageName;
            this.opName = opName;
            this.mode = mode;
            this.labelRes = labelRes;
            this.descriptionRes = descriptionRes;
            this.iconRes = iconRes;
        }

        /** The op's number on this platform, or a negative value when the platform does not know it. */
        int op() {
            return SnoopingCatalog.opCodeOf(opName);
        }
    }

    private static final Fix[] FIXES = {
            new Fix("com.google.android.projection.gearhead", "READ_MEDIA_IMAGES", AppOpsManager.MODE_ALLOWED,
                    R.string.known_fix_aa_wallpaper, R.string.known_fix_aa_wallpaper_description,
                    R.drawable.ic_image),
    };

    private KnownFixes() {
    }

    /** The fixes known for this package that this platform can express; usually none. */
    @NonNull
    static List<Fix> forPackage(@NonNull String packageName) {
        List<Fix> fixes = null;
        for (Fix fix : FIXES) {
            if (fix.packageName.equals(packageName) && fix.op() >= 0) {
                if (fixes == null) fixes = new ArrayList<>(1);
                fixes.add(fix);
            }
        }
        return fixes != null ? fixes : Collections.emptyList();
    }

    /** Whether the op answers with the wanted mode right now — the effective mode, uid and package level together. */
    @WorkerThread
    static boolean isApplied(@NonNull Fix fix, int uid) {
        try {
            return new AppOpsManagerCompat().checkOperation(fix.op(), uid, fix.packageName) == fix.mode;
        } catch (Throwable th) {
            return false;
        }
    }

    /**
     * Write the mode at both levels, then <b>read it back</b>: the platform accepts and discards some
     * writes, so only the re-read says what landed.
     *
     * @return whether the op answers with the wanted mode afterwards
     */
    @WorkerThread
    static boolean apply(@NonNull Fix fix, int uid) {
        try {
            new AppOpsManagerCompat().setModeBothLevels(fix.op(), uid, fix.packageName, fix.mode);
        } catch (Throwable th) {
            return false;
        }
        return isApplied(fix, uid);
    }
}
