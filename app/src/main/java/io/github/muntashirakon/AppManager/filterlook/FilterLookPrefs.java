// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fork (白い熊, 2026-12-15): what the filter look remembers per screen — whether the fold-under is
 * open and in which size, the order of the group lines, the order of the chips inside each group,
 * and which filters are pinned into the row (in their row order). One file,
 * {@code shiroikuma_filters}, beside the measures of {@link FilterStyle}; it travels in the UI
 * page's export, and “Reset filter order” in Maintenance clears the orders and pins.
 *
 * <p>Keys: {@code <screen>.open}, {@code <screen>.wide}, {@code <screen>.groups},
 * {@code <screen>.chips.<group>}, {@code <screen>.pins}. Lists are joined with U+001F, a pin is
 * {@code <group>U+001E<chip>}. A screen key and a group or chip id are wire format: never rename.
 */
public final class FilterLookPrefs {
    private FilterLookPrefs() {
    }

    public static final String PREF_FILE = "shiroikuma_filters";
    private static final String SEP = "\u001F";
    public static final String PIN_SEP = "\u001E";

    @NonNull
    private static SharedPreferences sp(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    public static boolean isOpen(@NonNull Context context, @NonNull String screen) {
        return sp(context).getBoolean(screen + ".open", false);
    }

    public static void setOpen(@NonNull Context context, @NonNull String screen, boolean open) {
        sp(context).edit().putBoolean(screen + ".open", open).apply();
    }

    public static boolean isWide(@NonNull Context context, @NonNull String screen) {
        return sp(context).getBoolean(screen + ".wide", false);
    }

    public static void setWide(@NonNull Context context, @NonNull String screen, boolean wide) {
        sp(context).edit().putBoolean(screen + ".wide", wide).apply();
    }

    @NonNull
    private static List<String> list(@NonNull Context context, @NonNull String key) {
        String s = sp(context).getString(key, null);
        if (TextUtils.isEmpty(s)) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(s.split(SEP)));
    }

    private static void putList(@NonNull Context context, @NonNull String key, @NonNull List<String> list) {
        sp(context).edit().putString(key, TextUtils.join(SEP, list)).apply();
    }

    @NonNull
    public static List<String> groupOrder(@NonNull Context context, @NonNull String screen) {
        return list(context, screen + ".groups");
    }

    public static void setGroupOrder(@NonNull Context context, @NonNull String screen, @NonNull List<String> order) {
        putList(context, screen + ".groups", order);
    }

    @NonNull
    public static List<String> chipOrder(@NonNull Context context, @NonNull String screen, @NonNull String group) {
        return list(context, screen + ".chips." + group);
    }

    public static void setChipOrder(@NonNull Context context, @NonNull String screen, @NonNull String group,
                                    @NonNull List<String> order) {
        putList(context, screen + ".chips." + group, order);
    }

    /** The pins, or null when this screen's pins were never set (the screen's defaults apply). */
    @Nullable
    public static List<String> pins(@NonNull Context context, @NonNull String screen) {
        if (!sp(context).contains(screen + ".pins")) return null;
        return list(context, screen + ".pins");
    }

    public static void setPins(@NonNull Context context, @NonNull String screen, @NonNull List<String> pins) {
        putList(context, screen + ".pins", pins);
    }

    @NonNull
    public static String pin(@NonNull String group, @NonNull String chip) {
        return group + PIN_SEP + chip;
    }

    /** “Reset filter order”: every screen's group order, chip order and pins back to the defaults. */
    public static void resetOrder(@NonNull Context context) {
        SharedPreferences s = sp(context);
        SharedPreferences.Editor e = s.edit();
        for (String k : s.getAll().keySet()) {
            if (k.endsWith(".groups") || k.endsWith(".pins") || k.contains(".chips.")) e.remove(k);
        }
        e.apply();
    }
}
