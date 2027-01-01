// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fonts;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatSeekBar;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.UIUtils;

/**
 * Fork: the colour picker — hex field, live preview, A/R/G/B sliders and preset swatches. Out of
 * {@link FontsPreferences} since 2026-12-31, because the editor of a share pill asks for a colour too.
 */
public final class ColorPickerDialog {
    private ColorPickerDialog() {
    }

    public interface Picked {
        void onPicked(@ColorInt int color);
    }

    /** Draws what is coloured, as it looks in that colour. */
    public interface Preview {
        @NonNull
        View of(@ColorInt int color);
    }

    private interface Show {
        void show(@ColorInt int color);
    }

    /** With a swatch as the preview. {@code onReset} is what “Default” does; null: no such button. */
    public static void show(@NonNull Context context, @NonNull CharSequence title, @ColorInt int current,
                            @NonNull Picked onPicked, @Nullable Runnable onReset) {
        show(context, title, current, null, onPicked, onReset);
    }

    /**
     * @param of what is coloured, following every movement; null shows the colour itself. With it the
     *           opacity has no slider, only its two digits in the hex field.
     */
    public static void show(@NonNull Context context, @NonNull CharSequence title, @ColorInt int current,
                            @Nullable Preview of, @NonNull Picked onPicked, @Nullable Runnable onReset) {
        View body = LayoutInflater.from(context).inflate(R.layout.dialog_color_picker, null);
        // The dialog's A/R/G/B value labels are the dim-gold description colour too; this is a
        // separate view tree painted at the XML default, so recolour it to the role straight.
        int cpDef = ContextCompat.getColor(context, R.color.settings_description);
        int cpRole = ColorPrefs.getColor(context, ColorPrefs.SETTINGS_DESCRIPTION);
        if (cpDef != cpRole) recolorMatching(body, cpDef, cpRole);
        final FrameLayout box = body.findViewById(R.id.cp_preview);
        final Show preview = color -> {
            if (of == null) {
                box.setBackground(swatch(context, color));
                return;
            }
            box.removeAllViews();
            box.addView(of.of(color), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        };
        final EditText hexInput = body.findViewById(R.id.cp_hex);
        final LinearLayoutCompat presets = body.findViewById(R.id.cp_presets);
        final AppCompatSeekBar aSeek = body.findViewById(R.id.cp_alpha);
        final AppCompatSeekBar rSeek = body.findViewById(R.id.cp_red);
        final AppCompatSeekBar gSeek = body.findViewById(R.id.cp_green);
        final AppCompatSeekBar bSeek = body.findViewById(R.id.cp_blue);
        final AppCompatTextView aVal = body.findViewById(R.id.cp_alpha_val);
        final AppCompatTextView rVal = body.findViewById(R.id.cp_red_val);
        final AppCompatTextView gVal = body.findViewById(R.id.cp_green_val);
        final AppCompatTextView bVal = body.findViewById(R.id.cp_blue_val);
        if (of != null) ((View) aSeek.getParent()).setVisibility(View.GONE);
        final int[] argb = new int[4];
        final boolean[] updating = {false};
        hexInput.setText(hex(current));
        preview.show(current);
        argb[0] = Color.alpha(current);
        argb[1] = Color.red(current);
        argb[2] = Color.green(current);
        argb[3] = Color.blue(current);
        wireColorChannel(aSeek, aVal, argb, 0, hexInput, preview, updating);
        wireColorChannel(rSeek, rVal, argb, 1, hexInput, preview, updating);
        wireColorChannel(gSeek, gVal, argb, 2, hexInput, preview, updating);
        wireColorChannel(bSeek, bVal, argb, 3, hexInput, preview, updating);
        hexInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                if (updating[0]) return;
                Integer col = parseColor(e.toString());
                if (col == null) return;
                preview.show(col);
                argb[0] = Color.alpha(col);
                argb[1] = Color.red(col);
                argb[2] = Color.green(col);
                argb[3] = Color.blue(col);
                updating[0] = true;
                aSeek.setProgress(argb[0]);
                rSeek.setProgress(argb[1]);
                gSeek.setProgress(argb[2]);
                bSeek.setProgress(argb[3]);
                aVal.setText(String.valueOf(argb[0]));
                rVal.setText(String.valueOf(argb[1]));
                gVal.setText(String.valueOf(argb[2]));
                bVal.setText(String.valueOf(argb[3]));
                updating[0] = false;
            }
        });
        int[] palette = {
                ContextCompat.getColor(context, R.color.theme_bright_orange),
                ContextCompat.getColor(context, R.color.theme_bright_yellow),
                ContextCompat.getColor(context, R.color.theme_ice_blue),
                ContextCompat.getColor(context, io.github.muntashirakon.ui.R.color.stopped),
                Color.MAGENTA,
                ContextCompat.getColor(context, io.github.muntashirakon.ui.R.color.textColorSecondary),
                Color.WHITE,
                Color.BLACK,
        };
        int sz = (int) dp(context, 32);
        int m = (int) dp(context, 3);
        for (int p : palette) {
            View sw = new View(context);
            LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(sz, sz);
            lp.setMargins(m, 0, m, 0);
            sw.setLayoutParams(lp);
            sw.setBackground(swatch(context, p));
            sw.setOnClickListener(v -> {
                hexInput.setText(hex(p));
                preview.show(p);
            });
            presets.addView(sw);
        }
        MaterialAlertDialogBuilder builder = ForkDialog.builder(context)
                .setTitle(title)
                .setView(body)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    Integer col = parseColor(hexInput.getText().toString());
                    if (col != null) onPicked.onPicked(col);
                    else UIUtils.displayShortToast(R.string.pref_color_invalid);
                })
                .setNegativeButton(R.string.cancel, null);
        if (onReset != null) builder.setNeutralButton(R.string.pref_color_reset, (d, w) -> onReset.run());
        ForkDialog.present(builder);
    }

    /** Wire one slider: a drag updates argb[index], the hex field and the preview (the hex stays canonical). */
    private static void wireColorChannel(@NonNull AppCompatSeekBar seek, @NonNull AppCompatTextView val,
                                  @NonNull int[] argb, int index, @NonNull EditText hexInput,
                                  @NonNull Show preview, @NonNull boolean[] updating) {
        seek.setMax(255);
        seek.setProgress(argb[index]);
        val.setText(String.valueOf(argb[index]));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                val.setText(String.valueOf(progress));
                if (!fromUser) return;
                argb[index] = progress;
                int col = Color.argb(argb[0], argb[1], argb[2], argb[3]);
                updating[0] = true;
                hexInput.setText(hex(col));
                updating[0] = false;
                preview.show(col);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
    }

    private static void recolorMatching(@NonNull View v, int from, int to) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                recolorMatching(g.getChildAt(i), from, to);
            }
            return;
        }
        if (v instanceof TextView && ((TextView) v).getCurrentTextColor() == from) {
            ((TextView) v).setTextColor(to);
        }
        android.graphics.drawable.Drawable bg = v.getBackground();
        if (bg instanceof android.graphics.drawable.ColorDrawable
                && ((android.graphics.drawable.ColorDrawable) bg).getColor() == from) {
            v.setBackgroundColor(to);
        }
    }

    @NonNull
    private static GradientDrawable swatch(@NonNull Context context, @ColorInt int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(context, 4));
        d.setColor(color);
        d.setStroke((int) dp(context, 1), 0xFF666666);
        return d;
    }

    @NonNull
    private static String hex(int c) {
        if (Color.alpha(c) == 255) return String.format("#%06X", 0xFFFFFF & c);
        return String.format("#%08X", c);
    }

    @Nullable
    private static Integer parseColor(@NonNull String s) {
        s = s.trim();
        if (s.isEmpty()) return null;
        if (!s.startsWith("#")) s = "#" + s;
        try {
            return Color.parseColor(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static float dp(@NonNull Context context, float v) {
        return v * context.getResources().getDisplayMetrics().density;
    }
}
