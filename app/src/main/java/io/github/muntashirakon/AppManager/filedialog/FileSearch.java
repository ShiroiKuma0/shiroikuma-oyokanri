// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Fork (白い熊, 2026-12-31): one search of a directory tree for the file dialog — walked once, filtered
 * many times (the model is 白い熊 書類管理’s {@code SkSearchSession}). The names under the directory are
 * kept in memory from the opening of the search on; every further key and chip filters that list, and
 * results appear while the walk is still running.
 */
final class FileSearch {
    /** What is looked for: the text, how it is read, and the filters that are on. */
    static final class Spec {
        final String query;
        final boolean regex;
        final FileDialogPrefs.Order order;
        @Nullable
        final FileEntry.Group kind;
        /** Tags every name must carry, as they are written. */
        final Set<String> tags;
        final boolean untagged;

        Spec(@NonNull String query, boolean regex, @NonNull FileDialogPrefs.Order order, @Nullable FileEntry.Group kind,
             @NonNull Set<String> tags, boolean untagged) {
            this.query = query;
            this.regex = regex;
            this.order = order;
            this.kind = kind;
            this.tags = new HashSet<>(tags);
            this.untagged = untagged;
        }
    }

    /** What was found so far, counted. The kinds are counted before a kind is chosen: they are the shares of the bar. */
    static final class Found {
        List<FileDialogAdapter.Row> rows;
        int count;
        int total;
        boolean done;
        @Nullable
        String error;
        int[] kinds;
        TagNames.Counts tags;
    }

    interface Listener {
        /** On the main thread; only for the newest {@link Spec}. */
        void onFound(@NonNull Found found);

        /** The tags of all names under the directory, whatever is looked for, and the tag list. */
        void onAllTags(@NonNull TagNames.Counts all, @NonNull List<TagNames.Tag> list);
    }

    private static final long WAKE_MS = 400;
    private static final int MOST_NAMES = 1_000_000;

    private final Context mContext;
    private final File mRoot;
    private final boolean mHidden;
    private final Listener mListener;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mWalker = Executors.newSingleThreadExecutor();
    private final ExecutorService mFilter = Executors.newSingleThreadExecutor();

    // The walked tree; appended to by the walk, under the lock.
    private final List<File> mWalked = new ArrayList<>();
    private boolean mWalkDone;

    private volatile int mWanted;
    private volatile boolean mClosed;

    // Everything below belongs to the filter thread.
    @Nullable
    private Spec mSpec;
    private int mRunning;
    @Nullable
    private TagNames.Query mQuery;
    private final List<String> mTagForms = new ArrayList<>();
    private int mScanned;
    private int mCounted;
    private boolean mCountDone;
    private final List<FileEntry> mFound = new ArrayList<>();
    private int[] mKinds = new int[FileEntry.Group.values().length];
    private TagNames.Counts mTags = new TagNames.Counts();
    private final TagNames.Counts mAll = new TagNames.Counts();

    FileSearch(@NonNull Context context, @NonNull File root, boolean hidden, @NonNull Listener listener) {
        mContext = context.getApplicationContext();
        mRoot = root;
        mHidden = hidden;
        mListener = listener;
        mWalker.execute(this::walk);
    }

    /** Look for {@code spec} from now on; null while nothing is typed. */
    void setSpec(@Nullable Spec spec) {
        int id = ++mWanted;
        run(() -> {
            mSpec = spec;
            mRunning = id;
            mScanned = 0;
            mFound.clear();
            mKinds = new int[FileEntry.Group.values().length];
            mTags = new TagNames.Counts();
            mTagForms.clear();
            mQuery = null;
            if (spec != null) {
                mQuery = TagNames.Query.parse(spec.query, spec.regex, FileDialogPrefs.tags(mContext));
                for (String t : spec.tags) mTagForms.add(TagNames.fold(t));
            }
            advance();
        });
    }

    void close() {
        mClosed = true;
        mWalker.shutdownNow();
        mFilter.shutdownNow();
    }

    @AnyThread
    private void run(@NonNull Runnable r) {
        try {
            mFilter.execute(r);
        } catch (RejectedExecutionException ignore) {
            // Closed in between.
        }
    }

    private void walk() {
        ArrayDeque<File> open = new ArrayDeque<>();
        open.add(mRoot);
        List<File> fresh = new ArrayList<>();
        long last = System.currentTimeMillis();
        int total = 0;
        while (!open.isEmpty() && !mClosed && total < MOST_NAMES) {
            File directory = open.poll();
            File[] children = directory.listFiles();
            if (children == null) continue;
            String real = realPath(directory);
            for (File child : children) {
                if (mClosed) return;
                if (!mHidden && child.getName().startsWith(".")) continue;
                fresh.add(child);
                total++;
                // A link to a directory is a name like any other, and is not followed: it may lead back up.
                if (child.isDirectory() && (real == null || (real + "/" + child.getName()).equals(realPath(child)))) {
                    open.add(child);
                }
            }
            if (System.currentTimeMillis() - last > WAKE_MS) {
                add(fresh, false);
                last = System.currentTimeMillis();
            }
        }
        add(fresh, true);
    }

    @Nullable
    private static String realPath(@NonNull File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return null;
        }
    }

    private void add(@NonNull List<File> fresh, boolean done) {
        synchronized (mWalked) {
            mWalked.addAll(fresh);
            mWalkDone = done;
        }
        fresh.clear();
        run(this::advance);
    }

    /** Filter the names that came since the last time, and hand over what there is. */
    private void advance() {
        List<File> names;
        boolean done;
        synchronized (mWalked) {
            names = new ArrayList<>(mWalked.subList(Math.min(mScanned, mCounted), mWalked.size()));
            done = mWalkDone;
        }
        int from = Math.min(mScanned, mCounted);
        Spec spec = mSpec;
        for (int i = mScanned - from; spec != null && i < names.size(); i++) {
            // A newer search is waiting: it starts over anyway.
            if (mClosed || mRunning != mWanted) return;
            test(names.get(i), spec);
        }
        int end = from + names.size();
        if (spec != null) mScanned = end;
        if (spec != null && mRunning == mWanted) {
            Found f = new Found();
            f.rows = rows(spec.order);
            f.count = mFound.size();
            f.total = end;
            f.done = done;
            f.error = mQuery != null ? mQuery.error : null;
            f.kinds = mKinds.clone();
            f.tags = mTags.copy();
            int id = mRunning;
            mMain.post(() -> {
                if (!mClosed && id == mWanted) mListener.onFound(f);
            });
        }
        if (mCountDone) return;
        for (int i = mCounted - from; i < names.size(); i++) {
            String name = names.get(i).getName();
            if (name.contains(TagNames.SEPARATOR)) mAll.add(new TagNames.Name(name));
        }
        mCounted = end;
        mCountDone = done;
        TagNames.Counts all = mAll.copy();
        List<TagNames.Tag> list = FileDialogPrefs.tags(mContext);
        mMain.post(() -> {
            if (!mClosed) mListener.onAllTags(all, list);
        });
    }

    private void test(@NonNull File file, @NonNull Spec spec) {
        String name = file.getName();
        if (mQuery == null || !mQuery.matches(name)) return;
        TagNames.Name parts = new TagNames.Name(name);
        if (spec.untagged && !parts.tags.isEmpty()) return;
        for (String form : mTagForms) if (!parts.hasTag(form)) return;
        FileEntry entry = new FileEntry(file);
        mKinds[entry.kind.group.ordinal()]++;
        if (spec.kind != null && spec.kind != entry.kind.group) return;
        mFound.add(entry);
        mTags.add(parts);
    }

    /** What was found, by directory: a heading with the directory and its count, then its entries. */
    @NonNull
    private List<FileDialogAdapter.Row> rows(@NonNull FileDialogPrefs.Order order) {
        Map<String, List<FileEntry>> byDirectory = new TreeMap<>((a, b) -> {
            int c = String.CASE_INSENSITIVE_ORDER.compare(a, b);
            return c != 0 ? c : a.compareTo(b);
        });
        for (FileEntry e : mFound) {
            String parent = e.file.getParent();
            List<FileEntry> l = byDirectory.get(parent);
            if (l == null) byDirectory.put(parent, l = new ArrayList<>());
            l.add(e);
        }
        List<FileDialogAdapter.Row> out = new ArrayList<>();
        String root = mRoot.getPath().equals("/") ? "" : mRoot.getPath();
        for (Map.Entry<String, List<FileEntry>> d : byDirectory.entrySet()) {
            String below = d.getKey().substring(Math.min(root.length(), d.getKey().length()));
            String label = below.isEmpty() || below.equals("/") ? "/" : below.replace("/", " / ").trim();
            out.add(new FileDialogAdapter.Row(new File(d.getKey()), label, d.getValue().size()));
            Collections.sort(d.getValue(), FileEntry.comparator(order));
            for (FileEntry e : d.getValue()) out.add(new FileDialogAdapter.Row(e));
        }
        return out;
    }
}
