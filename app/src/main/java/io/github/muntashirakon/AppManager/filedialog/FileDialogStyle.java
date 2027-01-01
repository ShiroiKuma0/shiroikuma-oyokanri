// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.fonts.ColorPrefs;
import io.github.muntashirakon.AppManager.utils.ContextUtils;
import io.github.muntashirakon.AppManager.utils.ForkPalette;

/**
 * Fork (白い熊, 2026-12-31): the colour roles of the file dialog, listed in the section “File dialog” of
 * the UI page. They are {@link ColorPrefs} keys, so they travel and reset with every other colour:
 * never rename one. Menus, pills and the filter head have roles of their own elsewhere.
 */
public final class FileDialogStyle {
    private FileDialogStyle() {
    }

    static final String SURROUND = "fd_surround";
    static final String GROUND = "fd_ground";
    static final String FRAME = "fd_frame";
    static final String TITLE = "fd_title";
    static final String INFO = "fd_info";
    static final String DIVIDER = "fd_divider";
    static final String BOX_FRAME = "fd_box_frame";
    static final String SAVE = "fd_save";
    static final String OPEN = "fd_open";
    static final String DIRECTORY = "fd_directory";
    static final String NAME = "fd_name";
    static final String FIELD_TEXT = "fd_field_text";
    static final String FIELD_FRAME = "fd_field_frame";
    static final String TOOL = "fd_tool";
    static final String ENTRY = "fd_entry";
    static final String BACK = "fd_back";
    static final String MARK = "fd_mark";
    static final String ROW_LINE = "fd_row_line";
    static final String GRIP = "fd_grip";
    static final String BAR = "fd_bar";
    static final String WARNING = "fd_warning";
    static final String BY_NAME = "fd_by_name";
    static final String BY_TAGS = "fd_by_tags";
    static final String BY_REGEX = "fd_by_regex";
    static final String HOW = "fd_how";
    static final String KINDS = "fd_kinds";
    static final String CODES = "fd_codes";
    static final String YEARS = "fd_years";
    static final String KIND_DIRECTORIES = "fd_kind_directories";
    static final String KIND_PICTURES = "fd_kind_pictures";
    static final String KIND_VIDEOS = "fd_kind_videos";
    static final String KIND_AUDIO = "fd_kind_audio";
    static final String KIND_DOCUMENTS = "fd_kind_documents";
    static final String KIND_ARCHIVES = "fd_kind_archives";
    static final String KIND_APPS = "fd_kind_apps";
    static final String KIND_OTHER = "fd_kind_other";

    /** Every role with its label, in the order of the UI page: {key, label}. */
    public static final Object[][] ROLES = {
            {SURROUND, R.string.fd_role_surround}, {GROUND, R.string.fd_role_ground},
            {FRAME, R.string.fd_role_frame}, {TITLE, R.string.fd_role_title}, {INFO, R.string.fd_role_info},
            {DIVIDER, R.string.fd_role_divider}, {BOX_FRAME, R.string.fd_role_box_frame},
            {SAVE, R.string.fd_role_save}, {OPEN, R.string.fd_role_open}, {DIRECTORY, R.string.fd_role_directory},
            {NAME, R.string.fd_role_name}, {FIELD_TEXT, R.string.fd_role_field_text},
            {FIELD_FRAME, R.string.fd_role_field_frame}, {TOOL, R.string.fd_role_tool},
            {ENTRY, R.string.fd_role_entry}, {BACK, R.string.fd_role_back}, {MARK, R.string.fd_role_mark},
            {ROW_LINE, R.string.fd_role_row_line}, {GRIP, R.string.fd_role_grip}, {BAR, R.string.fd_role_bar},
            {WARNING, R.string.fd_role_warning}, {BY_NAME, R.string.fd_role_by_name},
            {BY_TAGS, R.string.fd_role_by_tags}, {BY_REGEX, R.string.fd_role_by_regex}, {HOW, R.string.fd_role_how},
            {KINDS, R.string.fd_role_kinds}, {CODES, R.string.fd_role_codes}, {YEARS, R.string.fd_role_years},
            {KIND_DIRECTORIES, R.string.fd_role_kind_directories}, {KIND_PICTURES, R.string.fd_role_kind_pictures},
            {KIND_VIDEOS, R.string.fd_role_kind_videos}, {KIND_AUDIO, R.string.fd_role_kind_audio},
            {KIND_DOCUMENTS, R.string.fd_role_kind_documents}, {KIND_ARCHIVES, R.string.fd_role_kind_archives},
            {KIND_APPS, R.string.fd_role_kind_apps}, {KIND_OTHER, R.string.fd_role_kind_other},
    };

    /** The default of one of these roles, or null when {@code key} is not one. */
    @Nullable
    public static Integer defaultColor(@NonNull String key) {
        if (!key.startsWith("fd_")) return null;
        int text = ForkPalette.get(ForkPalette.DIALOG_TEXT);
        int ground = ForkPalette.get(ForkPalette.DIALOG_BG);
        switch (key) {
            case SURROUND:
                return ColorUtils.setAlphaComponent(ground, Math.round(255 * 0.7f));
            case GROUND:
                return ground;
            case FRAME:
                return ForkPalette.get(ForkPalette.DIALOG_FRAME);
            case INFO:
            case BACK:
                return ColorPrefs.getColor(ContextUtils.getContext(), ColorPrefs.SETTINGS_DESCRIPTION);
            case DIVIDER:
            case BOX_FRAME:
                return ForkPalette.get(ForkPalette.DIVIDER);
            case ROW_LINE:
                return ColorUtils.blendARGB(ground, text, 0.3f);
            case SAVE:
            case BY_REGEX:
            case YEARS:
            case KIND_AUDIO:
                return 0xFFFF8000;
            case DIRECTORY:
            case HOW:
            case KINDS:
                return 0xFF0066FF;
            case OPEN:
            case NAME:
            case BY_TAGS:
            case KIND_PICTURES:
                return 0xFF00B0FF;
            case WARNING:
                return 0xFFFF0000;
            case BY_NAME:
            case KIND_VIDEOS:
                return 0xFFFF3D7F;
            case KIND_APPS:
                return 0xFF00C060;
            case KIND_DIRECTORIES:
                return Color.WHITE;
            case KIND_ARCHIVES:
                return ColorUtils.blendARGB(ground, text, 0.55f);
            case KIND_OTHER:
                return 0xFFB070FF;
            default:
                return text;
        }
    }

    @ColorInt
    static int color(@NonNull String key) {
        return ColorPrefs.getColor(ContextUtils.getContext(), key);
    }
}
