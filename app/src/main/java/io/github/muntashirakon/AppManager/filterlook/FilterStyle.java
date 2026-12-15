// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.fonts.ColorPrefs;

/**
 * Fork (白い熊, 2026-12-15): the colours and measures of the filter look — the black-yellow skill's
 * “Filters — one look for every list that is narrowed”. Every one of them is a role on the UI page,
 * section “Filters”: the colours are {@link ColorPrefs} keys (so they travel and reset with every
 * other colour), the measures live in this app's {@code shiroikuma_filters} file beside the order
 * and pins of {@link FilterLookPrefs}.
 *
 * <p>The meaning colours follow the skill: allowed green, blocked red, bypassed orange, excluded
 * heavy blue, notes light blue, the base (“All”, sort, 族) yellow. Group headings take the seven
 * section-icon colours of the UI page ({@code ForkPalette.SECTION_*}).
 */
public final class FilterStyle {
    private FilterStyle() {
    }

    // ---- colour roles (ColorPrefs keys — never rename: they are stored and exported) ----
    public static final String FIELD_FRAME = "filter_field_frame";
    public static final String FIELD_TEXT = "filter_field_text";
    public static final String FIELD_HINT = "filter_field_hint";
    public static final String COUNT_FOUND = "filter_count_found";
    public static final String COUNT_TOTAL = "filter_count_total";
    public static final String CLEAR_ALL = "filter_clear_all";
    public static final String BASE = "filter_base";
    public static final String BADGE_GROUND = "filter_badge_ground";
    public static final String BADGE_TEXT = "filter_badge_text";
    public static final String PANEL_FRAME = "filter_panel_frame";
    public static final String PANEL_GROUND = "filter_panel_ground";
    public static final String HELP = "filter_help";
    public static final String DROP_MARK = "filter_drop_mark";
    public static final String GREEN = "filter_mean_allowed";
    public static final String RED = "filter_mean_blocked";
    public static final String ORANGE = "filter_mean_bypassed";
    public static final String BLUE = "filter_mean_excluded";
    public static final String LIGHT_BLUE = "filter_mean_notes";
    public static final String ROSE = "filter_mean_rose";
    public static final String VIOLET = "filter_mean_violet";

    /** Every colour role, in the order the UI page lists them, with its label. */
    public static final String[] COLOR_KEYS = {
            FIELD_FRAME, FIELD_TEXT, FIELD_HINT, COUNT_FOUND, COUNT_TOTAL, CLEAR_ALL, BASE,
            BADGE_GROUND, BADGE_TEXT, PANEL_FRAME, PANEL_GROUND, HELP, DROP_MARK,
            GREEN, RED, ORANGE, BLUE, LIGHT_BLUE, ROSE, VIOLET,
    };
    @StringRes
    public static final int[] COLOR_LABELS = {
            R.string.fl_role_field_frame, R.string.fl_role_field_text, R.string.fl_role_field_hint,
            R.string.fl_role_count_found, R.string.fl_role_count_total, R.string.fl_role_clear_all,
            R.string.fl_role_base, R.string.fl_role_badge_ground, R.string.fl_role_badge_text,
            R.string.fl_role_panel_frame, R.string.fl_role_panel_ground, R.string.fl_role_help,
            R.string.fl_role_drop_mark,
            R.string.fl_role_green, R.string.fl_role_red, R.string.fl_role_orange, R.string.fl_role_blue,
            R.string.fl_role_light_blue, R.string.fl_role_rose, R.string.fl_role_violet,
    };

    /** The default of one of this class's colour roles, or null when {@code key} is not one. */
    @Nullable
    public static Integer defaultColor(@NonNull String key) {
        switch (key) {
            case FIELD_FRAME:
            case FIELD_TEXT:
            case COUNT_FOUND:
            case CLEAR_ALL:
            case BASE:
            case BADGE_GROUND:
            case PANEL_FRAME:
            case DROP_MARK:
                return 0xFFFFFF00;
            case FIELD_HINT:
            case COUNT_TOTAL:
                return 0x99FFFF00;
            case BADGE_TEXT:
            case PANEL_GROUND:
                return 0xFF000000;
            case HELP:
                return 0xFFC8C800;
            case GREEN:
                return 0xFF00C060;
            case RED:
                return 0xFFFF3030;
            case ORANGE:
                return 0xFFFF8000;
            case BLUE:
                return 0xFF2F7BFF;
            case LIGHT_BLUE:
                return 0xFF00B0FF;
            case ROSE:
                return 0xFFFF3D7F;
            case VIOLET:
                return 0xFFB070FF;
            default:
                return null;
        }
    }

    @ColorInt
    public static int color(@NonNull Context context, @NonNull String key) {
        return ColorPrefs.getColor(context, key);
    }

    // ---- measures ----

    public static final class Measure {
        @NonNull
        public final String key;
        @StringRes
        public final int labelRes;
        public final float def;
        public final float min;
        public final float max;
        public final float step;
        /** "dp", "sp" or "%". */
        @NonNull
        public final String unit;

        Measure(@NonNull String key, @StringRes int labelRes, float def, float min, float max, float step,
                @NonNull String unit) {
            this.key = key;
            this.labelRes = labelRes;
            this.def = def;
            this.min = min;
            this.max = max;
            this.step = step;
            this.unit = unit;
        }
    }

    public static final Measure FRAME_OFF = new Measure("m_frame_off", R.string.fl_measure_frame_off, 1.25f, 0.5f, 4f, 0.25f, "dp");
    public static final Measure FRAME_ON = new Measure("m_frame_on", R.string.fl_measure_frame_on, 3f, 1f, 6f, 0.25f, "dp");
    public static final Measure GLOW = new Measure("m_glow", R.string.fl_measure_glow, 5f, 0f, 12f, 0.5f, "dp");
    public static final Measure GLOW_STRENGTH = new Measure("m_glow_strength", R.string.fl_measure_glow_strength, 70f, 0f, 100f, 5f, "%");
    public static final Measure CHIP_HEIGHT = new Measure("m_chip_height", R.string.fl_measure_chip_height, 30f, 22f, 44f, 1f, "dp");
    public static final Measure CHIP_TEXT = new Measure("m_chip_text", R.string.fl_measure_chip_text, 13f, 9f, 20f, 0.5f, "sp");
    public static final Measure FIELD_HEIGHT = new Measure("m_field_height", R.string.fl_measure_field_height, 42f, 32f, 60f, 1f, "dp");
    public static final Measure FIELD_FRAME_W = new Measure("m_field_frame", R.string.fl_measure_field_frame, 1.25f, 0.5f, 4f, 0.25f, "dp");
    public static final Measure BAR_HEIGHT = new Measure("m_bar_height", R.string.fl_measure_bar_height, 5f, 2f, 14f, 0.5f, "dp");
    public static final Measure BAR_CHOSEN = new Measure("m_bar_chosen", R.string.fl_measure_bar_chosen, 9f, 3f, 20f, 0.5f, "dp");
    public static final Measure BAR_DIM = new Measure("m_bar_dim", R.string.fl_measure_bar_dim, 38f, 0f, 100f, 1f, "%");
    public static final Measure BAR_MIN = new Measure("m_bar_min", R.string.fl_measure_bar_min, 14f, 4f, 48f, 1f, "dp");
    public static final Measure ROUND_BUTTON = new Measure("m_round_button", R.string.fl_measure_round_button, 34f, 26f, 52f, 1f, "dp");
    public static final Measure BADGE = new Measure("m_badge", R.string.fl_measure_badge, 16f, 10f, 26f, 1f, "dp");
    public static final Measure PANEL_FRAME_W = new Measure("m_panel_frame", R.string.fl_measure_panel_frame, 1.25f, 0.5f, 4f, 0.25f, "dp");
    public static final Measure PANEL_RADIUS = new Measure("m_panel_radius", R.string.fl_measure_panel_radius, 14f, 0f, 32f, 1f, "dp");

    public static final Measure[] MEASURES = {
            FRAME_OFF, FRAME_ON, GLOW, GLOW_STRENGTH, CHIP_HEIGHT, CHIP_TEXT, FIELD_HEIGHT, FIELD_FRAME_W,
            BAR_HEIGHT, BAR_CHOSEN, BAR_DIM, BAR_MIN, ROUND_BUTTON, BADGE, PANEL_FRAME_W, PANEL_RADIUS,
    };

    private static volatile int sEpoch = 1;

    /** Bumped by every measure change; a head rebuilds itself when it sees a new one. */
    public static int epoch() {
        return sEpoch;
    }

    @NonNull
    private static SharedPreferences sp(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(FilterLookPrefs.PREF_FILE, Context.MODE_PRIVATE);
    }

    public static float get(@NonNull Context context, @NonNull Measure m) {
        return sp(context).getFloat(m.key, m.def);
    }

    public static boolean isSet(@NonNull Context context, @NonNull Measure m) {
        return sp(context).contains(m.key);
    }

    public static void set(@NonNull Context context, @NonNull Measure m, float value) {
        value = Math.max(m.min, Math.min(m.max, value));
        sp(context).edit().putFloat(m.key, value).apply();
        sEpoch++;
    }

    public static void reset(@NonNull Context context, @NonNull Measure m) {
        sp(context).edit().remove(m.key).apply();
        sEpoch++;
    }

    /** A measure in pixels ("dp" measures) — or in scaled pixels for "sp". */
    public static float px(@NonNull Context context, @NonNull Measure m) {
        android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float v = get(context, m);
        if ("sp".equals(m.unit)) {
            return android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, dm);
        }
        return v * dm.density;
    }

    /** {@code px} of a plain dp value — for spacing that is not a role. */
    public static int dp(@NonNull Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** The glow colour of an ink: the ink at the glow strength. */
    @ColorInt
    public static int glowOf(@NonNull Context context, @ColorInt int ink) {
        float strength = get(context, GLOW_STRENGTH) / 100f;
        int a = Math.round(android.graphics.Color.alpha(ink) * strength);
        return (ink & 0x00FFFFFF) | (a << 24);
    }

    /** An ink dimmed to the share bar's dim percentage. */
    @ColorInt
    public static int dimmed(@NonNull Context context, @ColorInt int ink) {
        float f = get(context, BAR_DIM) / 100f;
        int a = Math.round(android.graphics.Color.alpha(ink) * f);
        return (ink & 0x00FFFFFF) | (a << 24);
    }
}
