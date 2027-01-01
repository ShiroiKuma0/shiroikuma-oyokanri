// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.fm.FmProvider;
import io.github.muntashirakon.io.Paths;

/**
 * Fork (白い熊, 2026-12-31): what the share dialog offers — the apps that take what is shared, the direct
 * targets (a place inside another app, such as one paired device of 魔法絨毯), the order and the hidden
 * apps. A port of 記事’s {@code SkShareLinks} and of the order part of its {@code SkShare}. The contract
 * between the 白い熊 apps: an app that answers {@link #ACTION_PICK} lets one of its destinations be chosen
 * and gives back an opaque text, which goes with every later share.
 */
public final class ShareTargets {
    private ShareTargets() {
    }

    /** Travels in the export, as Appearance. */
    public static final String PREF_FILE = "shiroikuma_share";

    // A wire format shared by the sister apps: never rename one.
    static final String ACTION_PICK = "shiroikuma.action.PICK_SHARE_DESTINATION";
    static final String ACTION_SEND_TO = "shiroikuma.action.SEND_TO_DESTINATION";
    static final String EXTRA_DESTINATION = "shiroikuma.extra.SHARE_DESTINATION";
    static final String EXTRA_LABEL = "shiroikuma.extra.SHARE_DESTINATION_LABEL";
    static final String EXTRA_ICON = "shiroikuma.extra.SHARE_DESTINATION_ICON";
    static final String EXTRA_PROTECTED = "shiroikuma.extra.SHARE_DESTINATION_PROTECTED";
    /** The meta-data of an activity for {@link #ACTION_SEND_TO} that takes a text without a file. */
    private static final String META_TEXT = "shiroikuma.share.TEXT";

    private static final String ORDER = "order", LINKS = "links", HIDDEN = "hidden", EDITS = "edits";

    /**
     * A direct target. {@code destination} is the other app’s own text, never read; {@code name} and
     * {@code picture} (a small PNG in Base64) are what that app gave with it. What was changed in the
     * editor is an {@link Edit}.
     */
    static final class Link {
        final String app;
        final String destination;
        final String name;
        @Nullable
        final String picture;

        Link(@NonNull String app, @NonNull String destination, @NonNull String name, @Nullable String picture) {
            this.app = app;
            this.destination = destination;
            this.name = name;
            this.picture = picture;
        }

        @NonNull
        String key() {
            return "link:" + app + ":" + destination;
        }
    }

    /** What was changed on a pill, only what differs from the pill as it is by itself; null: its own. */
    static final class Edit {
        @Nullable
        final String name;
        /** A key of {@link SharePill#GLYPHS}. */
        @Nullable
        final String icon;
        @Nullable
        final Integer color;
        final boolean frame;
        final boolean text;
        /** Stands in the place of {@link #icon}: an app’s icon or a picture, a PNG ({@link SharePicture}). */
        @Nullable
        final String picture;
        final boolean appIcon;

        Edit(@Nullable String name, @Nullable String icon, @Nullable Integer color, boolean frame, boolean text,
             @Nullable String picture, boolean appIcon) {
            this.picture = picture;
            this.appIcon = picture != null && appIcon;
            this.name = name;
            this.icon = icon;
            this.color = color;
            this.frame = color != null && frame;
            this.text = color != null && text;
        }

        boolean isChanged() {
            return name != null || icon != null || color != null || picture != null;
        }
    }

    /** One pill: an app, or a direct target ({@code link}), which has no component. */
    static final class Target {
        final String key;
        /** The original name; the list’s first order goes by it, so that renaming moves nothing. */
        final String label;
        /** The icon of the app behind it; null when the app is gone. */
        @Nullable
        final Drawable icon;
        @Nullable
        final ComponentName component;
        @Nullable
        final Link link;

        Target(@NonNull ComponentName component, @NonNull String label, @Nullable Drawable icon) {
            this.component = component;
            this.key = component.flattenToString();
            this.label = label;
            this.icon = icon;
            this.link = null;
        }

        Target(@NonNull Link link, @Nullable Drawable icon) {
            this.component = null;
            this.key = link.key();
            this.label = link.name;
            this.icon = icon;
            this.link = link;
        }
    }

    @NonNull
    private static SharedPreferences sp(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    @NonNull
    private static List<String> strings(@NonNull Context c, @NonNull String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (JSONException e) {
            out.clear();
        }
        return out;
    }

    private static void putStrings(@NonNull Context c, @NonNull String key, @NonNull List<String> list) {
        sp(c).edit().putString(key, new JSONArray(list).toString()).apply();
    }

    /** Names and icons of some thirty apps are read from their packages: not on the main thread. */
    @NonNull
    static List<Target> all(@NonNull Context c, @NonNull Intent send) {
        PackageManager pm = c.getPackageManager();
        List<Target> out = new ArrayList<>();
        List<String> hidden = hidden(c);
        for (ResolveInfo info : pm.queryIntentActivities(send, PackageManager.MATCH_DEFAULT_ONLY)) {
            if (!info.activityInfo.exported || info.activityInfo.packageName.equals(c.getPackageName())) continue;
            ComponentName name = new ComponentName(info.activityInfo.packageName, info.activityInfo.name);
            if (hidden.contains(name.flattenToString())) continue;
            out.add(new Target(name, info.loadLabel(pm).toString(), info.loadIcon(pm)));
        }
        Collator collator = Collator.getInstance();
        Collections.sort(out, (a, b) -> collator.compare(a.label, b.label));
        List<Link> links = links(c);
        for (int i = 0; i < links.size(); i++) {
            Drawable icon = null;
            try {
                icon = pm.getApplicationIcon(links.get(i).app);
            } catch (PackageManager.NameNotFoundException e) {
                // The app is gone; the pill stays, so that it can be removed.
            }
            out.add(i, new Target(links.get(i), icon));
        }
        // An app without a place, a new one, keeps to the alphabet behind those that have one.
        Map<String, Integer> places = new HashMap<>();
        for (String key : strings(c, ORDER)) places.put(key, places.size());
        Collections.sort(out, (a, b) -> Integer.compare(place(places, a), place(places, b)));
        return out;
    }

    private static int place(@NonNull Map<String, Integer> places, @NonNull Target t) {
        Integer at = places.get(t.key);
        return at == null ? Integer.MAX_VALUE : at;
    }

    static boolean hasOrder(@NonNull Context c) {
        return !strings(c, ORDER).isEmpty();
    }

    static void resetOrder(@NonNull Context c) {
        sp(c).edit().remove(ORDER).apply();
    }

    static void keepOrder(@NonNull Context c, @NonNull List<Target> targets) {
        List<String> shown = new ArrayList<>();
        for (Target t : targets) shown.add(t.key);
        putStrings(c, ORDER, merge(strings(c, ORDER), shown));
    }

    /**
     * The dialog shows only the apps for the kind of thing being shared. Those not on it stay behind
     * the one they used to follow.
     */
    @NonNull
    static List<String> merge(@NonNull List<String> before, @NonNull List<String> shown) {
        List<String> merged = new ArrayList<>();
        Map<String, List<String>> behind = new HashMap<>();
        String last = null;
        for (String key : before) {
            if (shown.contains(key)) {
                last = key;
            } else if (last == null) {
                merged.add(key);
            } else {
                List<String> list = behind.get(last);
                if (list == null) behind.put(last, list = new ArrayList<>());
                list.add(key);
            }
        }
        for (String key : shown) {
            merged.add(key);
            List<String> list = behind.get(key);
            if (list != null) merged.addAll(list);
        }
        return merged;
    }

    // ---- hidden apps ----

    @NonNull
    static List<String> hidden(@NonNull Context c) {
        return strings(c, HIDDEN);
    }

    static void setHidden(@NonNull Context c, @NonNull String component, boolean hide) {
        List<String> list = hidden(c);
        list.remove(component);
        if (hide) list.add(component);
        putStrings(c, HIDDEN, list);
    }

    // ---- direct targets ----

    @NonNull
    private static List<Link> links(@NonNull Context c) {
        List<Link> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(LINKS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String picture = o.optString("picture");
                out.add(new Link(o.getString("app"), o.getString("destination"), o.optString("name"),
                        picture.isEmpty() ? null : picture));
            }
        } catch (JSONException e) {
            // What was read so far is still good.
        }
        return out;
    }

    @NonNull
    private static String json(@NonNull List<Link> links) {
        JSONArray a = new JSONArray();
        try {
            for (Link l : links) {
                a.put(new JSONObject().put("app", l.app).put("destination", l.destination).put("name", l.name)
                        .putOpt("picture", l.picture));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only for a null key or a number that is none
        }
        return a.toString();
    }

    /** The edits by the key of their pill. That of an app that is gone stays: it may come back. */
    @NonNull
    static Map<String, Edit> edits(@NonNull Context c) {
        Map<String, Edit> out = new LinkedHashMap<>();
        try {
            JSONObject all = new JSONObject(sp(c).getString(EDITS, "{}"));
            for (Iterator<String> i = all.keys(); i.hasNext(); ) {
                String key = i.next();
                JSONObject o = all.optJSONObject(key);
                if (o == null) continue;
                String name = o.optString("name"), icon = o.optString("icon"), picture = o.optString("picture");
                out.put(key, new Edit(name.isEmpty() ? null : name, icon.isEmpty() ? null : icon,
                        o.has("color") ? (Integer) o.optInt("color") : null, o.optBoolean("frame"), o.optBoolean("text"),
                        picture.isEmpty() ? null : picture, o.optBoolean("appIcon")));
            }
        } catch (JSONException e) {
            // What was read so far is still good.
        }
        return out;
    }

    @NonNull
    private static String json(@NonNull Map<String, Edit> edits) {
        JSONObject all = new JSONObject();
        try {
            for (Map.Entry<String, Edit> i : edits.entrySet()) {
                Edit e = i.getValue();
                JSONObject o = new JSONObject().putOpt("name", e.name).putOpt("icon", e.icon).putOpt("color", e.color)
                        .putOpt("picture", e.picture);
                if (e.appIcon) o.put("appIcon", true);
                if (e.frame) o.put("frame", true);
                if (e.text) o.put("text", true);
                all.put(i.getKey(), o);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return all.toString();
    }

    static void setEdit(@NonNull Context c, @NonNull String key, @Nullable Edit edit) {
        Map<String, Edit> edits = edits(c);
        if (edit != null) edits.put(key, edit);
        else edits.remove(key);
        sp(c).edit().putString(EDITS, json(edits)).apply();
    }

    /**
     * Puts {@code link} in the place of the one with {@code oldKey}, or before all others when that is
     * null. With another destination the key is another one: its place and its edits move along, all in
     * one write. Returns false, and writes nothing, when another pill has the destination already.
     */
    static boolean saveLink(@NonNull Context c, @Nullable String oldKey, @NonNull Link link, @Nullable Edit edit) {
        String key = link.key();
        List<Link> links = links(c);
        int at = links.size();
        for (int i = 0; i < links.size(); i++) {
            String k = links.get(i).key();
            if (k.equals(oldKey)) at = i;
            else if (k.equals(key)) return false;
        }
        if (at < links.size()) links.set(at, link);
        else links.add(link);
        Map<String, Edit> edits = edits(c);
        edits.remove(key);
        if (oldKey != null) edits.remove(oldKey);
        if (edit != null) edits.put(key, edit);
        sp(c).edit().putString(LINKS, json(links))
                .putString(ORDER, new JSONArray(moved(strings(c, ORDER), oldKey, key)).toString())
                .putString(EDITS, json(edits)).apply();
        return true;
    }

    /** The order with {@code key} in the place of {@code oldKey}, or first when there was none. */
    @NonNull
    static List<String> moved(@NonNull List<String> order, @Nullable String oldKey, @NonNull String key) {
        List<String> out = new ArrayList<>(order);
        if (key.equals(oldKey)) return out;
        out.remove(key);
        if (oldKey == null) {
            out.add(0, key);
        } else {
            int at = out.indexOf(oldKey);
            if (at >= 0) out.set(at, key);
        }
        return out;
    }

    static boolean hasLink(@NonNull Context c, @NonNull String key) {
        for (Link l : links(c)) if (l.key().equals(key)) return true;
        return false;
    }

    static void remove(@NonNull Context c, @NonNull Link link) {
        String key = link.key();
        List<Link> links = links(c);
        for (int i = links.size() - 1; i >= 0; i--) if (links.get(i).key().equals(key)) links.remove(i);
        List<String> order = strings(c, ORDER);
        order.remove(key);
        Map<String, Edit> edits = edits(c);
        edits.remove(key);
        sp(c).edit().putString(LINKS, json(links)).putString(ORDER, new JSONArray(order).toString())
                .putString(EDITS, json(edits)).apply();
    }

    /**
     * The picture of a destination, as we keep it. It comes from another app: its size is looked at
     * before it is decoded, and what is kept is encoded anew. One that is not as agreed is left out.
     */
    @Nullable
    static String readPicture(@Nullable byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > 128 * 1024) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (!"image/png".equals(o.outMimeType) || o.outWidth < 1 || o.outWidth > 96 || o.outHeight < 1
                    || o.outHeight > 96) return null;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap == null) return null;
            return SharePicture.encode(bitmap);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The apps that have places of their own to offer: package and name. */
    @NonNull
    static Map<String, String> offering(@NonNull Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, String> out = new LinkedHashMap<>();
        for (ResolveInfo i : pm.queryIntentActivities(new Intent(ACTION_PICK), PackageManager.MATCH_DEFAULT_ONLY)) {
            if (i.activityInfo.exported && !i.activityInfo.packageName.equals(c.getPackageName())) {
                out.put(i.activityInfo.packageName, i.activityInfo.applicationInfo.loadLabel(pm).toString());
            }
        }
        return out;
    }

    /** The intent that sends files to the target at once; null when the app is gone. */
    @Nullable
    static Intent sending(@NonNull Context c, @NonNull Link link, @NonNull ArrayList<Uri> files, @NonNull String type) {
        // First the app’s own small dialog over our screen, else its ordinary share.
        String share = files.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND;
        for (String action : new String[]{ACTION_SEND_TO, share}) {
            Intent intent = new Intent(action).setPackage(link.app).setType(type);
            for (ResolveInfo i : c.getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
                if (!i.activityInfo.exported) continue;
                intent.setComponent(new ComponentName(i.activityInfo.packageName, i.activityInfo.name));
                intent.putExtra(EXTRA_DESTINATION, link.destination);
                if (files.size() > 1) intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
                else intent.putExtra(Intent.EXTRA_STREAM, files.get(0));
                // The system fills the clip data for its own send actions only, and the right to read
                // goes by the clip data.
                ClipData clip = ClipData.newRawUri("", files.get(0));
                for (Uri file : files.subList(1, files.size())) clip.addItem(new ClipData.Item(file));
                intent.setClipData(clip);
                return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        }
        return null;
    }

    /** The intent that sends a text to the target as it is; null when the app does not say that it takes one. */
    @Nullable
    static Intent sendingText(@NonNull Context c, @NonNull Link link, @Nullable String title, @NonNull CharSequence text) {
        Intent intent = new Intent(ACTION_SEND_TO).setPackage(link.app).setType("text/plain");
        for (ResolveInfo i : c.getPackageManager().queryIntentActivities(intent,
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.GET_META_DATA)) {
            if (!i.activityInfo.exported || i.activityInfo.metaData == null
                    || !i.activityInfo.metaData.getBoolean(META_TEXT)) continue;
            return intent.setComponent(new ComponentName(i.activityInfo.packageName, i.activityInfo.name))
                    .putExtra(EXTRA_DESTINATION, link.destination)
                    .putExtra(Intent.EXTRA_SUBJECT, title)
                    .putExtra(Intent.EXTRA_TEXT, text);
        }
        return null;
    }

    /** A direct target that takes only files gets a shared text as one. */
    @NonNull
    static Uri textFile(@NonNull Context c, @Nullable String title, @NonNull String text) throws IOException {
        String name = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").trim();
        if (name.isEmpty()) name = c.getString(R.string.app_name);
        if (name.codePointCount(0, name.length()) > 60) name = name.substring(0, name.offsetByCodePoints(0, 60)).trim();
        File root = new File(c.getCacheDir(), "share");
        long now = System.currentTimeMillis();
        File[] old = root.listFiles();
        if (old != null) {
            for (File d : old) {
                if (now - d.lastModified() <= 24 * 3600 * 1000L) continue;
                File[] files = d.listFiles();
                if (files != null) for (File f : files) f.delete();
                d.delete();
            }
        }
        File directory = new File(root, String.valueOf(now));
        if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("No directory " + directory);
        File file = new File(directory, name + ".txt");
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return FmProvider.getContentUri(Paths.get(file));
    }

    @NonNull
    static String labelOf(@NonNull Context c, @NonNull String component) {
        PackageManager pm = c.getPackageManager();
        ComponentName name = ComponentName.unflattenFromString(component);
        if (name != null) {
            try {
                CharSequence label = pm.getActivityInfo(name, 0).loadLabel(pm);
                if (!TextUtils.isEmpty(label)) return label.toString();
            } catch (PackageManager.NameNotFoundException e) {
                // No longer installed: its address stands for the name.
            }
        }
        return component;
    }
}
