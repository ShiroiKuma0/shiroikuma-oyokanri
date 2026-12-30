// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.content.res.AppCompatResources;

import io.github.muntashirakon.AppManager.fonts.ColorPrefs;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.MenuPills;
import io.github.muntashirakon.AppManager.utils.Pills;

/**
 * Fork (白い熊, 2026-12-30): the look of the App info page, in one place. One rule carries it:
 * <b>a bright frame can be tapped, everything else is only read</b>. A thing that opens another
 * screen or a dialog is an outlined pill with a ›, an action is an outlined pill without one, and a
 * fact is plain text — a bold label with its value in the dim gold. Every line has an icon in a
 * colour of the palette. All colours are roles, so the page follows the UI settings.
 *
 * <p>Everything here is safe to call again on a recycled view.
 */
final class AppInfoLook {
    /** Text of a pill and of a row's label. */
    static final float LABEL_SP = 14f;
    static final float VALUE_SP = 13f;
    static final float TAG_SP = 12f;
    static final float HEADING_SP = 15f;
    /** From the start of a row or pill to its icon: one icon column for pills and plain rows alike. */
    static final float PAD_H_DP = 12f;
    private static final float PILL_PAD_V_DP = 6f;
    private static final float ICON_GAP_DP = 8f;
    private static final String CHEVRON = "  ›";

    private AppInfoLook() {
    }

    static int px(@NonNull Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** The dim gold of values and explanations. */
    @ColorInt
    static int dim(@NonNull Context context) {
        return ColorPrefs.getColor(context, ColorPrefs.SETTINGS_DESCRIPTION);
    }

    /** The icon role of an action, told from the name of its label — the menus' word table. */
    @NonNull
    static String roleOf(@NonNull Context context, @StringRes int titleRes) {
        try {
            return MenuPills.roleForName(context.getResources().getResourceEntryName(titleRes));
        } catch (Throwable th) {
            return ForkPalette.ICON_VIEW;
        }
    }

    /** An icon is as tall as its label's line: 1.25 × the text size, 18 dp at least. */
    private static int iconSize(@NonNull TextView view) {
        return Math.max(px(view.getContext(), 18), Math.round(1.25f * view.getTextSize()));
    }

    static void icon(@NonNull TextView view, @DrawableRes int iconRes, @ColorInt int color) {
        Drawable glyph = iconRes == 0 ? null : AppCompatResources.getDrawable(view.getContext(), iconRes);
        if (glyph != null) {
            glyph = glyph.mutate();
            glyph.setTint(color);
            int size = iconSize(view);
            glyph.setBounds(0, 0, size, size);
        }
        view.setCompoundDrawablePadding(px(view.getContext(), ICON_GAP_DP));
        view.setCompoundDrawablesRelative(glyph, null, null, null);
    }

    /** Where a label's text starts, so that the value beneath stands under it. */
    static int textStart(@NonNull TextView label) {
        Context context = label.getContext();
        return px(context, PAD_H_DP) + iconSize(label) + px(context, ICON_GAP_DP);
    }

    private static void line(@NonNull TextView view, float sp, boolean bold) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        view.setIncludeFontPadding(false);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }

    /** An outlined pill, 1.25 dp, never filled. {@code opens} adds the ›. */
    static void pill(@NonNull TextView view, @NonNull CharSequence text, float sp, boolean opens,
                     @ColorInt int frame, @ColorInt int ink) {
        Context context = view.getContext();
        line(view, sp, false);
        int padH = px(context, PAD_H_DP);
        int padV = px(context, PILL_PAD_V_DP);
        view.setBackground(Pills.frame(context, false, frame));
        view.setPaddingRelative(padH, padV, padH, padV);
        view.setTextColor(ink);
        view.setText(opens ? TextUtils.concat(text, CHEVRON) : text);
        view.setContentDescription(text);
        view.setClickable(true);
        view.setFocusable(true);
    }

    static void pill(@NonNull TextView view, @NonNull CharSequence text, float sp, boolean opens) {
        Context context = view.getContext();
        pill(view, text, sp, opens, ForkPalette.get(context, ForkPalette.BUTTON_FRAME),
                ForkPalette.get(context, ForkPalette.BUTTON_TEXT));
    }

    /** The label of a line that is only read: bold, no frame. */
    static void label(@NonNull TextView view, @NonNull CharSequence text) {
        Context context = view.getContext();
        line(view, LABEL_SP, true);
        view.setPaddingRelative(px(context, PAD_H_DP), 0, 0, 0);
        view.setTextColor(ForkPalette.get(context, ForkPalette.TEXT));
        view.setText(text);
    }

    static void value(@NonNull TextView view, CharSequence text, boolean monospace, boolean selectable) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, VALUE_SP);
        view.setTypeface(monospace ? Typeface.MONOSPACE : Typeface.DEFAULT);
        view.setTextColor(dim(view.getContext()));
        view.setText(text);
        view.setTextIsSelectable(selectable);
    }

    static void heading(@NonNull TextView view, CharSequence text) {
        Context context = view.getContext();
        line(view, HEADING_SP, true);
        view.setPaddingRelative(px(context, PAD_H_DP), px(context, 8), px(context, PAD_H_DP), px(context, 5));
        view.setTextColor(ForkPalette.get(context, ForkPalette.HEADING));
        view.setText(text);
    }
}
