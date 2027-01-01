// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.io.IoUtils;

/**
 * Fork (白い熊, 2026-12-31): what the file dialog remembers — the order and the hidden ones for all its
 * uses, the look for each of the four uses, the path of the tag list (these travel in the export),
 * and the directories it was finished in (these do not: they belong to this phone).
 */
public final class FileDialogPrefs {
    private FileDialogPrefs() {
    }

    public static final String PREF_FILE = "shiroikuma_file_dialog";
    /** Device-local: named in {@code SettingsBackupManager.EXCLUDED_PREFS}. */
    public static final String USED_PREF_FILE = "shiroikuma_file_dialog_used";

    private static final int USED_MOST = 6;

    // The names are stored: never rename one.
    enum Look {
        COLUMNS(R.string.fd_look_columns, R.drawable.ic_fd_look_columns),
        ONE_COLUMN(R.string.fd_look_one_column, R.drawable.ic_fd_look_list),
        COMPACT(R.string.fd_look_compact, R.drawable.ic_fd_look_compact),
        TILES(R.string.fd_look_tiles, R.drawable.ic_fd_look_tiles),
        LARGE_TILES(R.string.fd_look_large_tiles, R.drawable.ic_fd_look_large_tiles);

        @StringRes
        final int label;
        @DrawableRes
        final int icon;

        Look(@StringRes int label, @DrawableRes int icon) {
            this.label = label;
            this.icon = icon;
        }

        boolean isTiles() {
            return this == TILES || this == LARGE_TILES;
        }
    }

    enum Order {
        NAME(R.string.fd_order_name, R.drawable.ic_fd_order_name),
        NEWEST(R.string.fd_order_newest, R.drawable.ic_fd_order_newest),
        LARGEST(R.string.fd_order_largest, R.drawable.ic_fd_order_size),
        KIND(R.string.fd_order_kind, R.drawable.ic_fd_order_kind);

        @StringRes
        final int label;
        @DrawableRes
        final int icon;

        Order(@StringRes int label, @DrawableRes int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    /** The uses whose look is remembered separately. */
    enum Use {DIRECTORY, OPEN, PICTURES, SAVE}

    @NonNull
    private static SharedPreferences sp(@NonNull Context context, @NonNull String file) {
        return context.getApplicationContext().getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    @NonNull
    static Order order(@NonNull Context context) {
        String name = sp(context, PREF_FILE).getString("order", null);
        for (Order o : Order.values()) if (o.name().equals(name)) return o;
        return Order.NAME;
    }

    static void setOrder(@NonNull Context context, @NonNull Order order) {
        sp(context, PREF_FILE).edit().putString("order", order.name()).apply();
    }

    static boolean isHiddenShown(@NonNull Context context) {
        return sp(context, PREF_FILE).getBoolean("hidden", false);
    }

    static void setHiddenShown(@NonNull Context context, boolean shown) {
        sp(context, PREF_FILE).edit().putBoolean("hidden", shown).apply();
    }

    @NonNull
    static Look look(@NonNull Context context, @NonNull Use use) {
        String name = sp(context, PREF_FILE).getString("look_" + use.name(), null);
        for (Look l : Look.values()) if (l.name().equals(name)) return l;
        return use == Use.PICTURES ? Look.TILES : Look.COLUMNS;
    }

    static void setLook(@NonNull Context context, @NonNull Use use, @NonNull Look look) {
        sp(context, PREF_FILE).edit().putString("look_" + use.name(), look.name()).apply();
    }

    /** The directories the dialog was finished in, the newest first. */
    @NonNull
    private static List<String> usedRaw(@NonNull Context context) {
        List<String> out = new ArrayList<>();
        for (String s : sp(context, USED_PREF_FILE).getString("used", "").split("\n")) if (!s.isEmpty()) out.add(s);
        return out;
    }

    /** Up to six of them, without those that no longer exist and the open one. */
    @NonNull
    static List<File> used(@NonNull Context context, @NonNull File here) {
        List<File> out = new ArrayList<>();
        for (String s : usedRaw(context)) {
            File f = new File(s);
            if (out.size() < USED_MOST && !f.equals(here) && f.isDirectory()) out.add(f);
        }
        return out;
    }

    static void addUsed(@NonNull Context context, @NonNull File directory) {
        List<String> all = usedRaw(context);
        all.remove(directory.getPath());
        all.add(0, directory.getPath());
        // One more than is shown, for the one that is open is left out of the menu.
        while (all.size() > USED_MOST + 1) all.remove(all.size() - 1);
        sp(context, USED_PREF_FILE).edit().putString("used", android.text.TextUtils.join("\n", all)).apply();
    }

    // ---- the tag list: an Org file that all sister apps read ----

    private static List<TagNames.Tag> sTags = Collections.emptyList();
    private static String sTagsOf = "";

    /** The path of the tag list; empty while none is chosen. */
    @NonNull
    public static String tagListPath(@NonNull Context context) {
        return sp(context, PREF_FILE).getString("tag_list", "");
    }

    public static void setTagListPath(@NonNull Context context, @NonNull String path) {
        sp(context, PREF_FILE).edit().putString("tag_list", path).apply();
    }

    /** The tags of the list; read again when the file has changed. Reads the disk: not on the main thread. */
    @NonNull
    static synchronized List<TagNames.Tag> tags(@NonNull Context context) {
        String path = tagListPath(context);
        if (path.isEmpty()) return Collections.emptyList();
        File file = new File(path);
        String state = path + "|" + file.length() + "|" + file.lastModified();
        if (!state.equals(sTagsOf)) {
            try (InputStream in = new FileInputStream(file)) {
                sTags = TagNames.parseList(new String(IoUtils.readFully(in, -1, true), StandardCharsets.UTF_8));
            } catch (IOException e) {
                Log.w("FileDialogPrefs", "The tag list could not be read.", e);
                sTags = Collections.emptyList();
            }
            sTagsOf = state;
        }
        return sTags;
    }
}
