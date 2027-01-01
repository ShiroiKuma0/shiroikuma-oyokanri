// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.fonts.ColorPrefs;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.ForkPalette;

/**
 * Fork (白い熊, 2026-12-31): the colour roles of the share dialog that no other part has; its pills wear
 * the menu roles. They are {@link ColorPrefs} keys: never rename one.
 */
public final class ShareStyle {
    private ShareStyle() {
    }

    static final String COUNT_TEXT = "share_count_text";
    static final String COUNT_GROUND = "share_count_ground";
    static final String SCROLL_GRIP = "share_scroll_grip";
    static final String SCROLL_LINE = "share_scroll_line";
    static final String PROTECTED = "share_protected";

    /** Every role with its label, in the order of the UI page: {key, label}. */
    public static final Object[][] ROLES = {
            {COUNT_TEXT, R.string.share_role_count_text}, {COUNT_GROUND, R.string.share_role_count_ground},
            {SCROLL_GRIP, R.string.share_role_scroll_grip}, {SCROLL_LINE, R.string.share_role_scroll_line},
            {PROTECTED, R.string.share_role_protected},
    };

    /** The default of one of these roles, or null when {@code key} is not one. */
    @Nullable
    public static Integer defaultColor(@NonNull String key) {
        switch (key) {
            case COUNT_TEXT:
                return 0xFFC8C800;
            case COUNT_GROUND:
                return ForkPalette.get(ForkPalette.DIALOG_BG);
            case SCROLL_GRIP:
                return ForkPalette.get(ForkPalette.DIALOG_TEXT);
            case SCROLL_LINE:
                return ForkPalette.get(ForkPalette.DIVIDER);
            case PROTECTED:
                return 0xFFFF8000;
            default:
                return null;
        }
    }

    @ColorInt
    static int color(@NonNull String key) {
        return ColorPrefs.getColor(ContextUtils.getContext(), key);
    }
}
