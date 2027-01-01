// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.Editable;
import android.text.InputType;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.AppManager.PerProcessActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.db.entity.FmFavorite;
import io.github.muntashirakon.AppManager.filterlook.FilterHead;
import io.github.muntashirakon.AppManager.filterlook.FilterModel;
import io.github.muntashirakon.AppManager.fm.FmFavoritesManager;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.SideClip;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.dialog.TextInputDialogBuilder;
import io.github.muntashirakon.widget.FlowLayout;

/**
 * Fork (白い熊, 2026-12-31): the file dialog itself, asked for through {@link FileDialog} and never
 * started by hand. A see-through activity, so that it answers like Android's picker and outlives a
 * fold of the phone. Its form — measures, words, order of the parts — is the black-yellow skill's
 * “File dialog”, the same in every sister app: <b>no measure is made larger without asking 白い熊.</b>
 *
 * <p>From the top: what is done; the tools, the path, the storage; the search with its filters; the
 * list in a box of its own; the name where a file is saved; Cancel and the main pill. In little room
 * the head and the storage step aside, then the tools and the name's label ({@link #fit}).
 */
public final class FileDialogActivity extends PerProcessActivity {
    private static final int WAY_NAME = 0, WAY_TAGS = 1, WAY_REGEX = 2;
    private static final int PANEL_NONE = 0, PANEL_HOW = 1, PANEL_TAGS = 2;
    private static final int CHIPS_MOST = 80;

    private static final class Volume {
        final File root;
        final String label;

        Volume(@NonNull File root, @NonNull String label) {
            this.root = root;
            this.label = label;
        }
    }

    private final ExecutorService mDisk = Executors.newSingleThreadExecutor();
    private float mDensity;
    private int mMode;
    @StringRes
    private int mWhat;
    private FileDialogPrefs.Use mUse;
    private List<Volume> mVolumes;
    private List<File> mBookmarks = Collections.emptyList();
    private List<File> mUsed = Collections.emptyList();
    private File mAt;
    @Nullable
    private Volume mVolume;
    private FileDialogPrefs.Order mOrder;
    private boolean mHidden;
    /** What lies in the open directory; null while it is read. */
    @Nullable
    private List<FileEntry> mLying;
    private boolean mUnreadable;
    private int mReading;

    // The search; mSearch is null while there is none.
    @Nullable
    private FileSearch mSearch;
    @Nullable
    private FileSearch.Found mFound;
    private boolean mLooking;
    private boolean mRegex;
    private int mPanelOpen = PANEL_NONE;
    @Nullable
    private FileEntry.Group mKind;
    private final Set<String> mTags = new LinkedHashSet<>();
    private boolean mUntagged;
    private TagNames.Counts mAllTags = new TagNames.Counts();
    private List<TagNames.Tag> mTagList = Collections.emptyList();
    private final Runnable mLookFor = this::lookFor;

    private FrameLayout mFrame;
    private View mHead, mHeadLine, mTools, mToolsGap, mPathBox, mNameLabel, mListBox;
    private ImageView mSearchTool, mOrderTool, mLookTool, mHiddenTool;
    private LinearLayout mSearchBox, mWays, mOffersRow, mOffers, mCrumbs, mRoom, mHelp;
    private FlowLayout mWayPills;
    private TextView mAllTagsPill, mStorage, mUsedText, mFreeText, mCount, mSide, mSays, mMain;
    private HorizontalScrollView mCrumbScroll;
    private View mBarUsed, mBarFree;
    private EditText mQuery, mName;
    private ImageView mNameIcon;
    private MostHigh mFilterRoom;
    private FilterHead mFilters;
    private RecyclerView mList;
    private GridLayoutManager mGrid;
    private FileDialogAdapter mAdapter;
    @Nullable
    private View mMenu;

    @Override
    public boolean getTransparentBackground() {
        return true;
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        mDensity = getResources().getDisplayMetrics().density;
        Intent intent = getIntent();
        mMode = intent.getIntExtra(FileDialog.EXTRA_MODE, FileDialog.MODE_DIRECTORY);
        mWhat = intent.getIntExtra(FileDialog.EXTRA_WHAT, 0);
        String[] endings = intent.getStringArrayExtra(FileDialog.EXTRA_ENDINGS);
        if (endings == null) endings = new String[0];
        mUse = useOf(endings);
        mOrder = FileDialogPrefs.order(this);
        mHidden = FileDialogPrefs.isHiddenShown(this);
        mVolumes = volumes();
        String start = state != null ? state.getString("at") : intent.getStringExtra(FileDialog.EXTRA_START);
        if (start == null) {
            List<File> used = FileDialogPrefs.used(this, new File(""));
            if (!used.isEmpty()) start = used.get(0).getPath();
        }
        mAdapter = new FileDialogAdapter(mMode, endings, new FileDialogAdapter.Listener() {
            @Override
            public void onOpenDirectory(@NonNull File directory) {
                enter(directory);
            }

            @Override
            public void onTapFile(@NonNull FileEntry file) {
                tapped(file);
            }
        });
        build();
        if (mName != null) {
            mName.setText(state != null ? state.getString("name", "") : intent.getStringExtra(FileDialog.EXTRA_NAME));
        }
        mAt = nearest(start == null ? null : new File(start));
        if (state != null) {
            ArrayList<String> marked = state.getStringArrayList("marked");
            if (marked != null) mAdapter.marked.addAll(marked);
        }
        showDirectory();
        if (state != null && state.getBoolean("searching")) {
            startSearch();
            mRegex = state.getBoolean("regex");
            write(state.getString("query", ""));
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mMenu != null) closeMenu();
                else if (mPanelOpen != PANEL_NONE) openPanel(PANEL_NONE);
                else finish();
            }
        });
        mDisk.execute(() -> {
            List<File> marks = new ArrayList<>();
            try {
                for (FmFavorite f : FmFavoritesManager.getAllFavorites()) {
                    Uri uri = Uri.parse(f.uri);
                    // An address inside an archive is no directory of the disk.
                    if (f.initUri != null || !"file".equals(uri.getScheme()) || uri.getPath() == null) continue;
                    File d = new File(uri.getPath());
                    if (d.isDirectory()) marks.add(d);
                }
            } catch (RuntimeException ignore) {
                // Without them the menu has one group less.
            }
            runOnUiThread(() -> mBookmarks = marks);
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("at", mAt.getPath());
        if (mName != null) out.putString("name", mName.getText().toString());
        out.putStringArrayList("marked", new ArrayList<>(mAdapter.marked));
        out.putBoolean("searching", mSearch != null);
        out.putBoolean("regex", mRegex);
        out.putString("query", mQuery.getText().toString());
    }

    @Override
    protected void onDestroy() {
        if (mSearch != null) mSearch.close();
        mDisk.shutdownNow();
        super.onDestroy();
    }

    @NonNull
    private FileDialogPrefs.Use useOf(@NonNull String[] endings) {
        if (mMode == FileDialog.MODE_SAVE) return FileDialogPrefs.Use.SAVE;
        if (mMode == FileDialog.MODE_DIRECTORY) return FileDialogPrefs.Use.DIRECTORY;
        boolean pictures = endings.length > 0;
        for (String e : endings) {
            FileEntry.Kind k = FileEntry.kindOf("a." + e);
            pictures &= k == FileEntry.Kind.PICTURE || k == FileEntry.Kind.VIDEO;
        }
        return pictures ? FileDialogPrefs.Use.PICTURES : FileDialogPrefs.Use.OPEN;
    }

    // ---------------------------------------------------------------- where

    @NonNull
    private List<Volume> volumes() {
        List<Volume> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            StorageManager sm = getSystemService(StorageManager.class);
            for (StorageVolume v : sm.getStorageVolumes()) {
                File root = v.getDirectory();
                if (root == null || !(Environment.MEDIA_MOUNTED.equals(v.getState())
                        || Environment.MEDIA_MOUNTED_READ_ONLY.equals(v.getState()))) continue;
                out.add(new Volume(root, v.isPrimary() ? getString(R.string.fd_internal) : v.getDescription(this)));
            }
        }
        if (out.isEmpty()) {
            out.add(new Volume(Environment.getExternalStorageDirectory(), getString(R.string.fd_internal)));
        }
        return out;
    }

    private static boolean holds(@NonNull File root, @NonNull File file) {
        return file.equals(root) || file.getPath().startsWith(root.getPath() + "/");
    }

    @Nullable
    private Volume volumeOf(@NonNull File at) {
        Volume best = null;
        for (Volume v : mVolumes) {
            if (holds(v.root, at) && (best == null || v.root.getPath().length() > best.root.getPath().length())) best = v;
        }
        return best;
    }

    /** The nearest directory from {@code at} upwards that is there, within the storages. */
    @NonNull
    private File nearest(@Nullable File at) {
        for (File d = at == null ? null : typed(at.getPath()); d != null && volumeOf(d) != null; d = d.getParentFile()) {
            if (d.isDirectory()) return d;
        }
        return mVolumes.get(0).root;
    }

    /** A typed path as a file; null when it is not one from the root. “/sdcard” is the phone's own storage. */
    @Nullable
    private static File typed(@NonNull String text) {
        String path = text.trim();
        if (path.startsWith("file://")) path = path.substring(7);
        if (!path.startsWith("/")) return null;
        for (String own : new String[]{"/sdcard", "/storage/self/primary"}) {
            if (path.equals(own) || path.startsWith(own + "/")) {
                path = Environment.getExternalStorageDirectory().getPath() + path.substring(own.length());
                break;
            }
        }
        return new File(path);
    }

    /** Another directory: the marks are dropped, and a search ends. */
    private void enter(@NonNull File directory) {
        closeMenu();
        if (mSearch != null) endSearch();
        if (directory.equals(mAt)) return;
        mAdapter.marked.clear();
        mAt = directory;
        showDirectory();
    }

    private void showDirectory() {
        mVolume = volumeOf(mAt);
        mStorage.setText(mVolume != null ? mVolume.label : "/");
        boolean alone = mVolume != null ? mAt.equals(mVolume.root) : "/".equals(mAt.getPath());
        style(mStorage, 15, alone ? FileDialogStyle.ENTRY : FileDialogStyle.INFO, alone);
        mCrumbs.removeAllViews();
        List<File> parts = new ArrayList<>();
        for (File d = mAt; d != null && !"/".equals(d.getPath()) && (mVolume == null || !d.equals(mVolume.root));
             d = d.getParentFile()) parts.add(0, d);
        for (File d : parts) {
            boolean last = d.equals(mAt);
            TextView sign = text("›", 15, FileDialogStyle.INFO, false);
            mCrumbs.addView(sign);
            TextView t = text(d.getName(), 15, last ? FileDialogStyle.ENTRY : FileDialogStyle.INFO, last);
            t.setSingleLine(true);
            t.setPadding(dp(8), dp(10), dp(8), dp(10));
            t.setOnClickListener(v -> {
                if (!last) enter(d);
            });
            t.setOnLongClickListener(v -> askPath());
            ripple(t, 14);
            mCrumbs.addView(t);
        }
        mCrumbScroll.post(() -> mCrumbScroll.fullScroll(View.FOCUS_RIGHT));
        mLying = null;
        mUnreadable = false;
        showList();
        read();
    }

    private void read() {
        File at = mAt;
        File root = mVolume != null ? mVolume.root : at;
        int id = ++mReading;
        mDisk.execute(() -> {
            File[] files = at.listFiles();
            List<FileEntry> all = new ArrayList<>();
            if (files != null) for (File f : files) all.add(new FileEntry(f));
            long total = root.getTotalSpace(), free = root.getUsableSpace();
            List<File> used = FileDialogPrefs.used(this, at);
            runOnUiThread(() -> {
                if (id != mReading || isFinishing()) return;
                mUnreadable = files == null;
                mLying = all;
                mUsed = used;
                showRoom(total, free);
                showList();
            });
        });
    }

    private void showRoom(long total, long free) {
        boolean low = total > 0 && free < total / 10;
        int warning = FileDialogStyle.color(FileDialogStyle.WARNING);
        mUsedText.setText(total > 0 ? getString(R.string.fd_used_space, FileEntry.size(total - free), FileEntry.size(total)) : " ");
        mFreeText.setText(total > 0 ? getString(R.string.fd_free_space, FileEntry.size(free)) : " ");
        mFreeText.setTextColor(low ? warning : FileDialogStyle.color(FileDialogStyle.INFO));
        float part = total > 0 ? Math.max(0, Math.min(1, (total - free) / (float) total)) : 0;
        mBarUsed.setBackground(box(low ? warning : FileDialogStyle.color(FileDialogStyle.BAR), 0, 0, 2));
        mBarUsed.setLayoutParams(new LinearLayout.LayoutParams(0, -1, part));
        mBarFree.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1 - part));
    }

    /** The list, what is said above and instead of it, and the pills that hang on it. */
    private void showList() {
        List<FileDialogAdapter.Row> rows = new ArrayList<>();
        int directories = 0;
        if (mLooking) {
            if (mFound != null) rows = mFound.rows;
        } else if (mLying != null) {
            List<FileEntry> shown = new ArrayList<>();
            for (FileEntry e : mLying) if (mHidden || !e.name.startsWith(".")) shown.add(e);
            Collections.sort(shown, FileEntry.comparator(mOrder));
            for (FileEntry e : shown) {
                rows.add(new FileDialogAdapter.Row(e));
                if (e.directory) directories++;
            }
        }
        mAdapter.submit(rows);
        String error = mLooking && mFound != null ? mFound.error : null;
        if (mLooking) mCount.setText(mFound == null || !mFound.done ? R.string.fd_searching : R.string.fd_results);
        else if (mLying == null) mCount.setText(R.string.fd_reading);
        else if (mUnreadable) mCount.setText("");
        else mCount.setText(getString(R.string.fd_count, directories, rows.size() - directories));
        CharSequence says = null;
        boolean warns = false;
        if (error != null) {
            says = getString(R.string.fd_regex_error, error);
            warns = true;
        } else if (rows.isEmpty() && mLooking) {
            if (mFound != null && mFound.done) says = getString(R.string.fd_nothing_fits);
        } else if (rows.isEmpty() && mLying != null) {
            warns = mUnreadable;
            says = getString(mUnreadable ? R.string.fd_unreadable : mLying.isEmpty() ? R.string.fd_empty : R.string.fd_nothing_fits);
        }
        mSays.setVisibility(says != null ? View.VISIBLE : View.GONE);
        mSays.setText(says);
        mSays.setTextColor(FileDialogStyle.color(warns ? FileDialogStyle.WARNING : FileDialogStyle.INFO));
        showFilters();
        showChoice();
    }

    private void tapped(@NonNull FileEntry file) {
        if (mMode == FileDialog.MODE_SAVE) {
            mName.setText(file.name);
            mName.setSelection(file.name.length());
            return;
        }
        String path = file.file.getPath();
        if (mMode == FileDialog.MODE_OPEN) {
            mAdapter.marked.clear();
            mAdapter.marked.add(path);
        } else if (!mAdapter.marked.remove(path)) {
            mAdapter.marked.add(path);
        }
        mAdapter.marksChanged();
        showChoice();
    }

    /** The marked files that are in sight: what is out of sight is not taken along. */
    @NonNull
    private ArrayList<String> taken() {
        Set<String> can = new HashSet<>(mAdapter.takable());
        ArrayList<String> out = new ArrayList<>();
        for (String p : mAdapter.marked) if (can.contains(p)) out.add(p);
        return out;
    }

    private void showChoice() {
        boolean ready = mLying != null && !mUnreadable;
        if (mMode == FileDialog.MODE_SAVE) {
            String name = mName.getText().toString().trim();
            ready &= !name.isEmpty() && !name.contains("/") && !name.equals(".") && !name.equals("..");
        } else if (mMode != FileDialog.MODE_DIRECTORY) {
            int taken = taken().size();
            ready &= taken > 0;
            mMain.setText(mMode == FileDialog.MODE_OPEN_SEVERAL && taken > 0
                    ? getString(R.string.fd_open_several, taken) : getString(R.string.fd_open));
        }
        mMain.setEnabled(ready);
        mMain.setAlpha(ready ? 1f : 0.38f);
        if (mMode == FileDialog.MODE_OPEN_SEVERAL) {
            List<String> can = mAdapter.takable();
            boolean all = !can.isEmpty() && mAdapter.marked.containsAll(can);
            mSide.setVisibility(can.isEmpty() ? View.GONE : View.VISIBLE);
            mSide.setText(all ? R.string.fd_mark_none : R.string.fd_mark_all);
            icon(mSide, all ? R.drawable.ic_fd_remove_done : R.drawable.ic_fd_done_all, 18, FileDialogStyle.TOOL);
        }
    }

    private void onSide() {
        if (mMode != FileDialog.MODE_OPEN_SEVERAL) {
            askDirectory();
            return;
        }
        List<String> can = mAdapter.takable();
        if (mAdapter.marked.containsAll(can)) mAdapter.marked.clear();
        else mAdapter.marked.addAll(can);
        mAdapter.marksChanged();
        showChoice();
    }

    // ---------------------------------------------------------------- the answer

    private void onMain() {
        if (mMode == FileDialog.MODE_DIRECTORY) {
            answer(mAt, new ArrayList<>(Collections.singletonList(mAt.getPath())));
            return;
        }
        if (mMode != FileDialog.MODE_SAVE) {
            ArrayList<String> taken = taken();
            if (taken.isEmpty()) return;
            File parent = taken.size() == 1 ? new File(taken.get(0)).getParentFile() : null;
            answer(parent != null ? parent : mAt, taken);
            return;
        }
        File file = new File(mAt, mName.getText().toString().trim());
        ArrayList<String> path = new ArrayList<>(Collections.singletonList(file.getPath()));
        if (file.isDirectory()) {
            UIUtils.displayLongToast(R.string.fd_is_directory);
        } else if (file.exists()) {
            // The safe choice is the main one, and what destroys something is red.
            Pills.danger(ForkDialog.present(ForkDialog.builder(this)
                    .setTitle(R.string.fd_replace_title)
                    .setMessage(getString(R.string.fd_replace_text, file.getName()))
                    .setNegativeButton(R.string.fd_replace, (d, w) -> answer(mAt, path))
                    .setPositiveButton(R.string.cancel, null)));
        } else if (!mAt.canWrite()) {
            UIUtils.displayLongToast(R.string.fd_unwritable);
        } else {
            answer(mAt, path);
        }
    }

    private void answer(@NonNull File directory, @NonNull ArrayList<String> paths) {
        FileDialogPrefs.addUsed(this, directory);
        setResult(Activity.RESULT_OK, new Intent().putStringArrayListExtra(FileDialog.EXTRA_PATHS, paths));
        finish();
    }

    // ---------------------------------------------------------------- asked beside the list

    private void askDirectory() {
        new TextInputDialogBuilder(this, R.string.fd_directory_name)
                .setTitle(R.string.fd_new_directory)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.fd_create, (dialog, which, input, checked) -> {
                    String name = input == null ? "" : input.toString().trim();
                    File made = new File(mAt, name);
                    if (name.isEmpty() || name.contains("/") || name.equals(".") || name.equals("..") || !made.mkdir()) {
                        UIUtils.displayLongToast(R.string.fd_create_failed);
                    } else {
                        enter(made);
                    }
                })
                .show();
    }

    private boolean askPath() {
        closeMenu();
        new TextInputDialogBuilder(this, R.string.fd_path)
                .setTitle(R.string.fd_go_to_path)
                .setInputText(mAt.getPath())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.fd_go, (dialog, which, input, checked) -> {
                    File there = input == null ? null : typed(input.toString());
                    if (there != null && there.isFile()) there = there.getParentFile();
                    if (there != null && there.isDirectory()) enter(there);
                    else UIUtils.displayLongToast(R.string.fd_no_path);
                })
                .show();
        return true;
    }

    // ---------------------------------------------------------------- the search

    private void startSearch() {
        resetSearch();
        mSearch = newSearch();
        showSearch();
        mQuery.requestFocus();
        mQuery.post(() -> {
            InputMethodManager imm = ContextCompat.getSystemService(this, InputMethodManager.class);
            if (imm != null) imm.showSoftInput(mQuery, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    @NonNull
    private FileSearch newSearch() {
        return new FileSearch(this, mAt, mHidden, new FileSearch.Listener() {
            @Override
            public void onFound(@NonNull FileSearch.Found found) {
                if (!mLooking) return;
                mFound = found;
                showList();
            }

            @Override
            public void onAllTags(@NonNull TagNames.Counts all, @NonNull List<TagNames.Tag> list) {
                mAllTags = all;
                mTagList = list;
                showOffers();
                if (mPanelOpen == PANEL_TAGS) showPanel();
            }
        });
    }

    private void resetSearch() {
        mFound = null;
        mLooking = false;
        mRegex = false;
        mPanelOpen = PANEL_NONE;
        clearFilters();
        mAllTags = new TagNames.Counts();
        mQuery.setText("");
        mQuery.removeCallbacks(mLookFor);
    }

    private void endSearch() {
        if (mSearch != null) mSearch.close();
        mSearch = null;
        resetSearch();
        hideKeyboard();
        showSearch();
        showList();
    }

    private void clearFilters() {
        mKind = null;
        mTags.clear();
        mUntagged = false;
    }

    private void hideKeyboard() {
        mFrame.requestFocus();
        InputMethodManager imm = ContextCompat.getSystemService(this, InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(mFrame.getWindowToken(), 0);
    }

    @NonNull
    private String query() {
        return mQuery.getText().toString();
    }

    /** The tags are searched as soon as “ -- ” stands in the text, and no longer when it is taken out. */
    private int way() {
        return mRegex ? WAY_REGEX : TagNames.Typing.tagsFrom(query()) >= 0 ? WAY_TAGS : WAY_NAME;
    }

    private void write(@NonNull String text) {
        mQuery.setText(text);
        mQuery.setSelection(text.length());
    }

    private void go(int to) {
        if (to == way()) return;
        if (to == WAY_REGEX) {
            // A sign with nothing behind it was only the way of the tags.
            if (query().trim().endsWith("--")) write(TagNames.Typing.toName(query()));
            mRegex = true;
        } else {
            mRegex = false;
            write(to == WAY_TAGS ? TagNames.Typing.withDivider(query()) : TagNames.Typing.toName(query()));
        }
        onQuery();
    }

    private void onQuery() {
        if (mSearch == null) return;
        if (mPanelOpen == PANEL_TAGS && way() != WAY_TAGS) mPanelOpen = PANEL_NONE;
        Editable text = mQuery.getText();
        for (Object span : text.getSpans(0, text.length(), Object.class)) {
            if (span instanceof ForegroundColorSpan || span instanceof StyleSpan) text.removeSpan(span);
        }
        if (way() == WAY_TAGS) {
            int from = TagNames.Typing.tagsFrom(text.toString());
            text.setSpan(new ForegroundColorSpan(FileDialogStyle.color(FileDialogStyle.BY_TAGS)), from, text.length(),
                    Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            text.setSpan(new StyleSpan(Typeface.BOLD), from, text.length(), Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        showSearch();
        mQuery.removeCallbacks(mLookFor);
        mQuery.postDelayed(mLookFor, 150);
    }

    private void lookFor() {
        if (mSearch == null) return;
        String text = mRegex ? query() : query().trim();
        boolean was = mLooking;
        mLooking = !query().trim().isEmpty();
        if (!mLooking) mFound = null;
        mSearch.setSpec(mLooking ? new FileSearch.Spec(text, mRegex, mOrder, mKind, mTags, mUntagged) : null);
        if (!mLooking || !was) showList();
        fit();
    }

    /** Everything of the search but the list. */
    private void showSearch() {
        boolean on = mSearch != null;
        mSearchBox.setVisibility(on ? View.VISIBLE : View.GONE);
        mSearchTool.setImageResource(on ? R.drawable.ic_fd_search_off : R.drawable.ic_fl_search);
        mSearchTool.setContentDescription(getString(on ? R.string.fd_search_end : R.string.fd_search));
        if (on) {
            int way = way();
            mWayPills.removeAllViews();
            addWay(WAY_NAME, "Aa", R.string.fd_way_name, FileDialogStyle.BY_NAME, way);
            addWay(WAY_TAGS, "--", R.string.fd_way_tags, FileDialogStyle.BY_TAGS, way);
            addWay(WAY_REGEX, "^…$", R.string.fd_way_regex, FileDialogStyle.BY_REGEX, way);
            boolean open = mPanelOpen == PANEL_HOW;
            TextView how = small(getString(R.string.fd_how), 15, open, ForkPalette.BUTTON_FRAME, ForkPalette.BUTTON_TEXT);
            icon(how, R.drawable.ic_fd_book_open, 18, FileDialogStyle.HOW);
            how.setOnClickListener(v -> openPanel(open ? PANEL_NONE : PANEL_HOW));
            mWayPills.addView(how);
        }
        showOffers();
        showPanel();
        fit();
    }

    private void addWay(int way, @NonNull String sign, @StringRes int label, @NonNull String role, int chosen) {
        boolean on = way == chosen;
        String word = getString(label);
        android.text.SpannableString s = new android.text.SpannableString(sign + "  " + word);
        s.setSpan(new ForegroundColorSpan(FileDialogStyle.color(role)), 0, sign.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new StyleSpan(Typeface.BOLD), 0, sign.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = small(s, 15, on, ForkPalette.BUTTON_FRAME, ForkPalette.BUTTON_TEXT);
        t.setContentDescription(word);
        t.setOnClickListener(v -> go(way));
        mWayPills.addView(t);
    }

    private void openPanel(int panel) {
        mPanelOpen = panel;
        if (panel != PANEL_NONE) hideKeyboard();
        showSearch();
    }

    @NonNull
    private TextView tagChip(@NonNull String tag, boolean on) {
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder(tag);
        int from = s.length();
        for (TagNames.Tag t : mTagList) {
            if (t.name.equals(tag) && !t.also.isEmpty()) {
                s.append("  ").append(t.also.get(0));
                s.setSpan(new ForegroundColorSpan(FileDialogStyle.color(FileDialogStyle.INFO)), from, s.length(), 0);
                break;
            }
        }
        int count = s.length();
        s.append("  ").append(String.valueOf(mAllTags.of(tag)));
        s.setSpan(new ForegroundColorSpan(FileDialogStyle.color(FileDialogStyle.BY_TAGS)), count, s.length(), 0);
        s.setSpan(new android.text.style.AbsoluteSizeSpan(13, true), from, s.length(), 0);
        return small(s, 14, on, FileDialogStyle.BY_TAGS, FileDialogStyle.ENTRY);
    }

    /** The tags that begin with the word being typed, and at the end of the line the way to all of them. */
    private void showOffers() {
        boolean on = mSearch != null && way() == WAY_TAGS && mPanelOpen != PANEL_HOW;
        mOffersRow.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        mOffers.removeAllViews();
        for (String tag : TagNames.offers(query(), mAllTags, mTagList, 24)) {
            TextView t = tagChip(tag, false);
            t.setOnClickListener(v -> write(TagNames.Typing.complete(query(), tag)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(6));
            mOffers.addView(t, lp);
        }
        boolean open = mPanelOpen == PANEL_TAGS;
        pill(mAllTagsPill, open, ForkPalette.BUTTON_FRAME, ForkPalette.BUTTON_TEXT);
        mAllTagsPill.setOnClickListener(v -> openPanel(open ? PANEL_NONE : PANEL_TAGS));
    }

    // ---------------------------------------------------------------- what stands in the place of the list

    private void showPanel() {
        mHelp.removeAllViews();
        if (mSearch == null || mPanelOpen == PANEL_NONE) return;
        int way = way();
        int title = mPanelOpen == PANEL_TAGS ? R.string.fd_choose_tags : way == WAY_TAGS ? R.string.fd_how_tags
                : way == WAY_REGEX ? R.string.fd_how_regex : R.string.fd_how_name;
        LinearLayout head = row();
        head.setPadding(dp(16), dp(6), dp(6), 0);
        head.addView(text(getString(title), 18, FileDialogStyle.TITLE, true), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(round(R.drawable.ic_close_24dp, R.string.close, 40, 20, v -> openPanel(PANEL_NONE)));
        mHelp.addView(head);
        if (mPanelOpen == PANEL_TAGS) {
            RecyclerView all = new RecyclerView(this);
            all.setLayoutManager(new LinearLayoutManager(this));
            all.setPadding(dp(16), 0, dp(16), dp(12));
            all.setClipToPadding(false);
            all.setAdapter(new AllTags());
            mHelp.addView(all, new LinearLayout.LayoutParams(-1, 0, 1));
            return;
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), 0, dp(16), dp(12));
        if (way == WAY_NAME) {
            line(body, R.string.fd_name_1, FileDialogStyle.ENTRY);
            line(body, R.string.fd_name_2, FileDialogStyle.ENTRY);
            line(body, R.string.fd_name_3, FileDialogStyle.INFO);
        } else if (way == WAY_TAGS) {
            line(body, R.string.fd_tags_1, FileDialogStyle.ENTRY);
            line(body, R.string.fd_tags_2, FileDialogStyle.ENTRY);
            word(body, getString(R.string.fd_examples));
            String role = FileDialogStyle.BY_TAGS;
            example(body, "sumo -- 相撲", R.string.fd_eg_both, role, true);
            example(body, "-- [227]", R.string.fd_eg_code, role, true);
            example(body, "-- 2019", R.string.fd_eg_year, role, true);
            example(body, "-- 相撲 歴史", R.string.fd_eg_and, role, true);
            example(body, "-- 相撲|歴史", R.string.fd_eg_or, role, true);
            example(body, "-- 相撲 -歴史", R.string.fd_eg_not, role, true);
            example(body, "--", R.string.fd_eg_all, role, true);
            line(body, R.string.fd_tags_3, FileDialogStyle.INFO);
            line(body, R.string.fd_tags_4, FileDialogStyle.INFO);
        } else {
            line(body, R.string.fd_regex_1, FileDialogStyle.ENTRY);
            word(body, getString(R.string.fd_signs));
            String role = FileDialogStyle.BY_REGEX;
            example(body, ".", R.string.fd_sign_any, role, false);
            example(body, ".*", R.string.fd_sign_many, role, false);
            example(body, "^   $", R.string.fd_sign_ends, role, false);
            example(body, "[abc]   [0-9]", R.string.fd_sign_set, role, false);
            example(body, "\\d", R.string.fd_sign_digit, role, false);
            example(body, "*   +   ?   {4}", R.string.fd_sign_times, role, false);
            example(body, "a|b   ( )", R.string.fd_sign_or, role, false);
            example(body, "\\.   \\[   \\(", R.string.fd_sign_self, role, false);
            word(body, getString(R.string.fd_examples));
            example(body, "\\.pdf$", R.string.fd_eg_pdf, role, true);
            example(body, "^IMG_2026", R.string.fd_eg_img, role, true);
            example(body, "\\.(jpg|png)$", R.string.fd_eg_pictures, role, true);
            example(body, "\\[227\\]", R.string.fd_eg_contains, role, true);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        mHelp.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @NonNull
    private static LinearLayout.LayoutParams under(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = top;
        return lp;
    }

    private void line(@NonNull LinearLayout body, @StringRes int says, @NonNull String role) {
        body.addView(text(getString(says), 15, role, false), under(dp(6)));
    }

    private void word(@NonNull LinearLayout body, @NonNull String word) {
        body.addView(text(word, 14, FileDialogStyle.INFO, true), under(dp(8)));
    }

    /** What is explained and its explanation: side by side, or on a narrow screen under each other. */
    private void example(@NonNull LinearLayout body, @NonNull String what, @StringRes int says, @NonNull String role,
                         boolean pill) {
        boolean narrow = mFrame.getWidth() < dp(480);
        TextView t;
        if (pill) {
            t = small(what, 14, false, role, role);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setOnClickListener(v -> {
                mPanelOpen = PANEL_NONE;
                write(what);
                showSearch();
            });
        } else {
            t = text(what, 15, role, true);
        }
        LinearLayout pair = new LinearLayout(this);
        pair.setOrientation(narrow ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        pair.setGravity(narrow ? Gravity.START : Gravity.CENTER_VERTICAL);
        TextView means = text(getString(says), narrow ? 14 : 15, FileDialogStyle.ENTRY, false);
        if (narrow) {
            pair.addView(t, new LinearLayout.LayoutParams(-2, -2));
            means.setPaddingRelative(dp(12), dp(2), 0, 0);
            pair.addView(means);
        } else {
            FrameLayout side = new FrameLayout(this);
            side.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL));
            pair.addView(side, new LinearLayout.LayoutParams(0, -2, 0.35f));
            pair.addView(means, new LinearLayout.LayoutParams(0, -2, 0.65f));
        }
        body.addView(pair, under(dp(6)));
    }

    /** Every tag in its group; laid in blocks, so that thousands of them are not drawn at once. */
    private final class AllTags extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        // A heading, or a block of tags.
        private final List<Object> mItems = new ArrayList<>();

        AllTags() {
            Set<String> listed = new HashSet<>();
            Map<String, List<String>> groups = new LinkedHashMap<>();
            for (TagNames.Tag t : mTagList) {
                listed.add(t.name);
                String group = t.group.isEmpty() ? getString(R.string.fd_way_tags) : t.group;
                List<String> of = groups.get(group);
                if (of == null) groups.put(group, of = new ArrayList<>());
                of.add(t.name);
            }
            List<String> unlisted = new ArrayList<>();
            for (String w : TagNames.Counts.sorted(mAllTags.words)) if (!listed.contains(w)) unlisted.add(w);
            List<String> chosen = new ArrayList<>();
            Set<String> every = new LinkedHashSet<>(listed);
            every.addAll(mAllTags.codes.keySet());
            every.addAll(mAllTags.years.keySet());
            every.addAll(unlisted);
            for (String t : every) if (isChosen(t)) chosen.add(t);
            add(getString(R.string.fd_chosen), chosen);
            for (Map.Entry<String, List<String>> g : groups.entrySet()) add(g.getKey(), g.getValue());
            add(getString(R.string.fd_codes), TagNames.Counts.sorted(mAllTags.codes));
            add(getString(R.string.fd_years), TagNames.Counts.sorted(mAllTags.years));
            // Without a list every tag is only what was found.
            add(getString(mTagList.isEmpty() ? R.string.fd_way_tags : R.string.fd_not_listed), unlisted);
        }

        private void add(@NonNull String name, @NonNull List<String> tags) {
            if (tags.isEmpty()) return;
            mItems.add(name);
            for (int i = 0; i < tags.size(); i += 60) mItems.add(tags.subList(i, Math.min(tags.size(), i + 60)));
        }

        @Override
        public int getItemCount() {
            return mItems.size() + 1;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout f = new FrameLayout(parent.getContext());
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            f.setLayoutParams(lp);
            return new RecyclerView.ViewHolder(f) {
            };
        }

        @SuppressWarnings("unchecked")
        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            FrameLayout f = (FrameLayout) h.itemView;
            f.removeAllViews();
            if (position == 0) {
                f.addView(text(getString(R.string.fd_choose_note), 14, FileDialogStyle.INFO, false));
                return;
            }
            Object item = mItems.get(position - 1);
            if (item instanceof String) {
                TextView t = text((String) item, 14, FileDialogStyle.INFO, true);
                t.setPadding(0, dp(8), 0, 0);
                f.addView(t);
                return;
            }
            FlowLayout flow = flow();
            for (String tag : (List<String>) item) {
                TextView t = tagChip(tag, isChosen(tag));
                t.setOnClickListener(v -> {
                    RecyclerView list = (RecyclerView) f.getParent();
                    LinearLayoutManager lm = list == null ? null : (LinearLayoutManager) list.getLayoutManager();
                    int first = lm == null ? 0 : lm.findFirstVisibleItemPosition();
                    write(TagNames.Typing.toggle(query(), tag, mTagList));
                    // The panel was made anew; it stays where it was.
                    View now = mHelp.getChildAt(1);
                    if (now instanceof RecyclerView && first > 0) ((RecyclerView) now).scrollToPosition(first);
                });
                flow.addView(t);
            }
            f.addView(flow, new FrameLayout.LayoutParams(-1, -2));
        }
    }

    private boolean isChosen(@NonNull String tag) {
        return !TagNames.Typing.termsOf(query(), tag, mTagList).isEmpty();
    }

    // ---------------------------------------------------------------- the filters over what was found

    private void showFilters() {
        FileSearch.Found f = mFound;
        if (!mLooking || f == null) return;
        FilterModel m = new FilterModel();
        m.allColor = FileDialogStyle.color(FileDialogStyle.KINDS);
        m.stateLabel = getString(R.string.fd_kinds);
        m.stateIcon = R.drawable.ic_fd_order_kind;
        for (FileEntry.Group g : FileEntry.Group.values()) {
            m.states.add(new FilterModel.State(g.name(), getString(g.label), g.icon, FileDialogStyle.color(g.role),
                    f.kinds[g.ordinal()]));
        }
        m.chosenState = mKind == null ? null : mKind.name();
        m.found = f.count;
        m.total = f.total;
        int tagInk = FileDialogStyle.color(FileDialogStyle.BY_TAGS);
        addTags(m, new FilterModel.Group("codes", getString(R.string.fd_codes), R.drawable.ic_fd_tag,
                FileDialogStyle.color(FileDialogStyle.CODES)), f.tags.codes, 1);
        addTags(m, new FilterModel.Group("years", getString(R.string.fd_years), R.drawable.ic_fd_year,
                FileDialogStyle.color(FileDialogStyle.YEARS)), f.tags.years, 2);
        FilterModel.Group words = new FilterModel.Group("tags", getString(R.string.fd_way_tags), R.drawable.ic_fd_tag, tagInk);
        words.add(new FilterModel.Chip("untagged", getString(R.string.fd_untagged), 0, tagInk)
                .on(mUntagged).count(f.tags.untagged).help(getString(R.string.fd_only_untagged)));
        addTags(m, words, f.tags.words, 0);
        mFilters.setModel(m);
        fit();
    }

    /** {@code sort}: 0 words, 1 codes, 2 years. What is on stays in sight, although nothing found may carry it. */
    private void addTags(@NonNull FilterModel m, @NonNull FilterModel.Group group, @NonNull Map<String, Integer> counts, int sort) {
        Set<String> tags = new LinkedHashSet<>();
        for (String t : mTags) if ((TagNames.isCode(t) ? 1 : TagNames.isYear(t) ? 2 : 0) == sort) tags.add(t);
        int most = tags.size() + CHIPS_MOST;
        for (String t : TagNames.Counts.sorted(counts)) if (tags.size() < most) tags.add(t);
        for (String t : tags) {
            Integer n = counts.get(t);
            group.add(new FilterModel.Chip("tag:" + t, t, 0, group.color).on(mTags.contains(t)).count(n == null ? 0 : n)
                    .help(getString(R.string.fd_only_tag, t)));
        }
        if (!group.chips.isEmpty()) m.groups.add(group);
    }

    private void flip(@NonNull FilterModel.Chip chip) {
        if ("untagged".equals(chip.id)) mUntagged = !mUntagged;
        else {
            String tag = chip.id.substring("tag:".length());
            if (!mTags.remove(tag)) mTags.add(tag);
        }
        lookFor();
    }

    // ---------------------------------------------------------------- the menus, inside the panel

    private void closeMenu() {
        if (mMenu != null) mFrame.removeView(mMenu);
        mMenu = null;
    }

    /** {@code below}: what was tapped; the menu opens under it, at the left or under the tools at the right. */
    @NonNull
    private LinearLayout openMenu(@NonNull View below, boolean left) {
        closeMenu();
        hideKeyboard();
        FrameLayout layer = new FrameLayout(this);
        layer.setOnClickListener(v -> closeMenu());
        ScrollView menu = new ScrollView(this);
        menu.setBackground(box(ForkPalette.get(this, ForkPalette.MENU_BG), 1.5f, ForkPalette.get(this, ForkPalette.MENU_FRAME), 18));
        menu.setClickable(true);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(10), dp(10), dp(10), dp(10));
        menu.addView(rows);
        int room = mFrame.getWidth() - mFrame.getPaddingLeft() - mFrame.getPaddingRight() - dp(28);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(room, dp(left ? 360 : 250)), -2,
                Gravity.TOP | (left ? Gravity.START : Gravity.END));
        int[] there = new int[2], here = new int[2];
        below.getLocationInWindow(there);
        mFrame.getLocationInWindow(here);
        lp.setMargins(dp(14), there[1] - here[1] + below.getHeight() - mFrame.getPaddingTop(), dp(14), dp(14));
        layer.addView(menu, lp);
        mFrame.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        mMenu = layer;
        return rows;
    }

    private void menuWord(@NonNull LinearLayout menu, @StringRes int word) {
        TextView t = text(getString(word), 13, FileDialogStyle.INFO, false);
        t.setPaddingRelative(dp(6), dp(2), 0, 0);
        menu.addView(t, under(menu.getChildCount() == 0 ? 0 : dp(8)));
    }

    private void menuRow(@NonNull LinearLayout menu, @DrawableRes int icon, @NonNull String role, @NonNull String label,
                         boolean chosen, @Nullable String below, @NonNull Runnable onTap) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(42));
        r.setPadding(dp(14), dp(6), dp(14), dp(6));
        r.setBackground(Pills.frame(this, chosen, ForkPalette.get(this, ForkPalette.BUTTON_FRAME)));
        r.setSelected(chosen);
        r.addView(image(icon, role), new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(label, 16, FileDialogStyle.ENTRY, chosen);
        t.setTextColor(ForkPalette.get(this, ForkPalette.MENU_TEXT));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(t);
        if (below != null) {
            TextView b = text(below, 12, FileDialogStyle.INFO, false);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.START);
            texts.addView(b);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(12));
        r.addView(texts, lp);
        if (chosen) {
            lp = new LinearLayout.LayoutParams(dp(20), dp(20));
            lp.setMarginStart(dp(8));
            ImageView tick = image(R.drawable.ic_fd_check, FileDialogStyle.ENTRY);
            tick.setImageTintList(ColorStateList.valueOf(ForkPalette.get(this, ForkPalette.MENU_TEXT)));
            r.addView(tick, lp);
        }
        r.setOnClickListener(v -> {
            closeMenu();
            onTap.run();
        });
        menu.addView(r, under(menu.getChildCount() == 0 ? 0 : dp(8)));
    }

    private void openOrders() {
        LinearLayout menu = openMenu(mTools, false);
        for (FileDialogPrefs.Order o : FileDialogPrefs.Order.values()) {
            menuRow(menu, o.icon, FileDialogStyle.TOOL, getString(o.label), o == mOrder, null, () -> {
                mOrder = o;
                FileDialogPrefs.setOrder(this, o);
                showTools();
                if (mLooking) lookFor();
                else showList();
            });
        }
    }

    private void openLooks() {
        LinearLayout menu = openMenu(mTools, false);
        FileDialogPrefs.Look now = FileDialogPrefs.look(this, mUse);
        for (FileDialogPrefs.Look l : FileDialogPrefs.Look.values()) {
            menuRow(menu, l.icon, FileDialogStyle.TOOL, getString(l.label), l == now, null, () -> {
                FileDialogPrefs.setLook(this, mUse, l);
                showTools();
                layList();
            });
        }
    }

    private void openPlaces() {
        LinearLayout menu = openMenu(mPathBox, true);
        menuWord(menu, R.string.fd_storages);
        for (Volume v : mVolumes) {
            menuRow(menu, R.drawable.ic_fd_storage, FileDialogStyle.DIRECTORY, v.label, v == mVolume, null, () -> enter(v.root));
        }
        if (!mBookmarks.isEmpty()) menuWord(menu, R.string.fd_bookmarks);
        for (File d : mBookmarks) {
            menuRow(menu, R.drawable.ic_fd_bookmark, FileDialogStyle.DIRECTORY, nameOf(d), false, d.getPath(), () -> enter(d));
        }
        if (!mUsed.isEmpty()) menuWord(menu, R.string.fd_used_last);
        for (File d : mUsed) {
            menuRow(menu, R.drawable.ic_history, FileDialogStyle.DIRECTORY, nameOf(d), false, d.getPath(), () -> enter(d));
        }
        menuRow(menu, R.drawable.ic_fd_keyboard, FileDialogStyle.TOOL, getString(R.string.fd_type_path), false, null, this::askPath);
    }

    @NonNull
    private String nameOf(@NonNull File directory) {
        for (Volume v : mVolumes) if (v.root.equals(directory)) return v.label;
        return directory.getName();
    }

    private void toggleHidden() {
        mHidden = !mHidden;
        FileDialogPrefs.setHiddenShown(this, mHidden);
        showTools();
        if (mSearch != null) {
            mSearch.close();
            mSearch = newSearch();
            if (mLooking) lookFor();
        }
        if (!mLooking) showList();
    }

    private void showTools() {
        mOrderTool.setImageResource(mOrder.icon);
        mLookTool.setImageResource(FileDialogPrefs.look(this, mUse).icon);
        mHiddenTool.setImageResource(mHidden ? R.drawable.ic_eye : R.drawable.ic_fd_eye_off);
        mHiddenTool.setContentDescription(getString(mHidden ? R.string.fd_hidden_shown : R.string.fd_hidden_off));
    }

    // ---------------------------------------------------------------- the room there is

    /** Which parts there is room for. Called after every change of size and of what is open. */
    private void fit() {
        float h = mFrame.getHeight() / mDensity;
        if (h == 0) return;
        boolean help = mSearch != null && mPanelOpen != PANEL_NONE;
        boolean filters = mLooking && mFound != null && mFound.error == null && !help;
        // Opened filters take the room of the head, the path and the storage, never that of the list.
        boolean filtering = filters && mFilters.isOpen() && h < 1100;
        boolean low = filtering || h < (mSearch == null ? 560 : 700);
        boolean veryLow = h < 330;
        show(mHead, !low);
        show(mHeadLine, !low);
        show(mTools, !veryLow);
        show(mToolsGap, veryLow);
        show(mWays, !veryLow);
        show(mPathBox, !help && !filtering);
        show(mRoom, !help && !low);
        show(mFilterRoom, filters && !veryLow);
        mFilterRoom.setMost(dp(Math.round(Math.max(120, Math.min(370, (h - 350) / 2)))));
        mFilters.setBarShown(!low || mFilters.isOpen());
        show(mListBox, !help);
        show(mHelp, help);
        if (mNameLabel != null) show(mNameLabel, !veryLow);
    }

    private static void show(@NonNull View v, boolean on) {
        int to = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != to) v.setVisibility(to);
    }

    /** The look of the list, and as many columns as it has room for. */
    private void layList() {
        FileDialogPrefs.Look look = FileDialogPrefs.look(this, mUse);
        int width = mList.getWidth();
        if (width == 0) return;
        int least = look == FileDialogPrefs.Look.COLUMNS ? 300 : look == FileDialogPrefs.Look.TILES ? 104
                : look == FileDialogPrefs.Look.LARGE_TILES ? 168 : 0;
        int columns = least == 0 ? 1 : Math.max(1, width / dp(least));
        if (columns != mGrid.getSpanCount()) mGrid.setSpanCount(columns);
        mList.setPadding(0, look.isTiles() ? dp(2) : 0, 0, dp(8));
        mAdapter.setLook(look, mFrame.getWidth() >= dp(560));
    }

    // ---------------------------------------------------------------- building

    private void build() {
        FrameLayout around = new FrameLayout(this);
        around.setBackgroundColor(FileDialogStyle.color(FileDialogStyle.SURROUND));
        // A tap beside the panel does nothing.
        around.setClickable(true);
        ViewCompat.setOnApplyWindowInsetsListener(around, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime());
            v.setPadding(i.left + dp(10), i.top + dp(10), i.right + dp(10), i.bottom + dp(10));
            return WindowInsetsCompat.CONSUMED;
        });
        mFrame = new FrameLayout(this);
        mFrame.setBackground(box(FileDialogStyle.color(FileDialogStyle.GROUND), 3, FileDialogStyle.color(FileDialogStyle.FRAME), 24));
        mFrame.setPadding(dp(3), dp(3), dp(3), dp(3));
        round(mFrame, 24);
        // The focus rests here, so that the keyboard comes with a tap on a field and not by itself.
        mFrame.setFocusableInTouchMode(true);
        around.addView(mFrame, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        mFrame.addView(column, new FrameLayout.LayoutParams(-1, -1));

        buildHead(column);
        buildTools(column);
        buildSearch(column);
        mHelp = new LinearLayout(this);
        mHelp.setOrientation(LinearLayout.VERTICAL);
        mHelp.setBackground(box(Color.TRANSPARENT, 1.25f, ForkPalette.get(this, ForkPalette.BUTTON_FRAME), 16));
        round(mHelp, 16);
        column.addView(mHelp, sides(14, 0, 4, 1));
        buildPath(column);
        buildRoom(column);
        buildFilters(column);
        buildList(column);
        buildFoot(column);
        setContentView(around);
        mFrame.requestFocus();
        showTools();
        showSearch();
        mFrame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - t == ob - ot) return;
            v.post(() -> {
                closeMenu();
                fit();
                layList();
                if (r - l != or - ol && mPanelOpen == PANEL_HOW) showPanel();
            });
        });
    }

    /** Full width, {@code side} dp from the panel's sides; with {@code weight} it takes the height that is left. */
    @NonNull
    private LinearLayout.LayoutParams sides(int side, int top, int bottom, int weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, weight > 0 ? 0 : -2, weight);
        lp.setMargins(dp(side), dp(top), dp(side), dp(bottom));
        return lp;
    }

    @NonNull
    private String modeRole() {
        return mMode == FileDialog.MODE_SAVE ? FileDialogStyle.SAVE
                : mMode == FileDialog.MODE_DIRECTORY ? FileDialogStyle.DIRECTORY : FileDialogStyle.OPEN;
    }

    @DrawableRes
    private int modeIcon() {
        return mMode == FileDialog.MODE_SAVE ? R.drawable.ic_content_save
                : mMode == FileDialog.MODE_DIRECTORY ? R.drawable.ic_fd_directory : R.drawable.ic_file;
    }

    private void buildHead(@NonNull LinearLayout column) {
        LinearLayout head = row();
        head.setPadding(dp(16), dp(12), dp(16), dp(12));
        FrameLayout ring = new FrameLayout(this);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setStroke(Math.round(2.5f * mDensity), FileDialogStyle.color(modeRole()));
        ring.setBackground(oval);
        ring.addView(image(modeIcon(), modeRole()), new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
        head.addView(ring, new LinearLayout.LayoutParams(dp(50), dp(50)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(getString(mMode == FileDialog.MODE_SAVE ? R.string.fd_save_title
                : mMode == FileDialog.MODE_DIRECTORY ? R.string.fd_directory_title : R.string.fd_open_title),
                22, FileDialogStyle.TITLE, true);
        ViewCompat.setAccessibilityHeading(title, true);
        texts.addView(title);
        if (mWhat != 0) {
            TextView what = text(getString(mWhat), 14, FileDialogStyle.INFO, false);
            what.setMaxLines(2);
            what.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(what, under(dp(2)));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginStart(dp(14));
        head.addView(texts, lp);
        column.addView(mHead = head);
        column.addView(mHeadLine = divider(), new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void buildTools(@NonNull LinearLayout column) {
        LinearLayout tools = row();
        tools.setPaddingRelative(dp(18), 0, dp(10), 0);
        TextView where = text(getString(mMode == FileDialog.MODE_SAVE ? R.string.fd_save_in : R.string.fd_location),
                18, FileDialogStyle.TITLE, false);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.END);
        tools.addView(where, new LinearLayout.LayoutParams(0, -2, 1));
        tools.addView(mSearchTool = round(R.drawable.ic_fl_search, R.string.fd_search, 44, 24, v -> {
            if (mSearch == null) startSearch();
            else endSearch();
        }));
        tools.addView(mOrderTool = round(R.drawable.ic_fd_order_name, R.string.fd_order, 44, 24, v -> openOrders()));
        tools.addView(mLookTool = round(R.drawable.ic_fd_look_columns, R.string.fd_look, 44, 24, v -> openLooks()));
        tools.addView(mHiddenTool = round(R.drawable.ic_eye, R.string.fd_hidden_off, 44, 24, v -> toggleHidden()));
        column.addView(mTools = tools, new LinearLayout.LayoutParams(-1, dp(52)));
        column.addView(mToolsGap = new View(this), new LinearLayout.LayoutParams(-1, dp(10)));
    }

    private void buildSearch(@NonNull LinearLayout column) {
        mSearchBox = new LinearLayout(this);
        mSearchBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout field = row();
        field.setPaddingRelative(dp(12), 0, 0, 0);
        field.setBackground(box(Color.TRANSPARENT, 1.25f, ForkPalette.get(this, ForkPalette.BUTTON_FRAME), 100));
        field.addView(image(R.drawable.ic_fl_search, FileDialogStyle.TOOL), new LinearLayout.LayoutParams(dp(20), dp(20)));
        mQuery = field(16);
        mQuery.setHint(R.string.fd_search_hint);
        mQuery.setHintTextColor(FileDialogStyle.color(FileDialogStyle.INFO));
        mQuery.setPaddingRelative(dp(8), dp(10), 0, dp(10));
        mQuery.setSingleLine(true);
        mQuery.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        mQuery.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            return true;
        });
        mQuery.addTextChangedListener(new After(this::onQuery));
        field.addView(mQuery, new LinearLayout.LayoutParams(0, -2, 1));
        field.addView(round(R.drawable.ic_close_24dp, R.string.fd_search_empty, 40, 20, v -> {
            if (query().isEmpty()) {
                endSearch();
                return;
            }
            mRegex = false;
            mPanelOpen = PANEL_NONE;
            clearFilters();
            write("");
        }));
        mSearchBox.addView(field, sides(14, 0, 8, 0));
        mWays = new LinearLayout(this);
        mWays.setOrientation(LinearLayout.VERTICAL);
        mWayPills = flow();
        mWays.addView(mWayPills, sides(14, 0, 8, 0));
        mOffersRow = row();
        HorizontalScrollView scroll = SideClip.of(new HorizontalScrollView(this));
        scroll.setHorizontalScrollBarEnabled(false);
        mOffers = row();
        scroll.addView(mOffers);
        mOffersRow.addView(scroll, new LinearLayout.LayoutParams(0, -2, 1));
        mAllTagsPill = small(getString(R.string.fd_all_tags), 14, false, ForkPalette.BUTTON_FRAME, ForkPalette.BUTTON_TEXT);
        endIcon(mAllTagsPill, R.drawable.ic_expand_more, 18, ForkPalette.get(this, ForkPalette.BUTTON_TEXT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(8));
        mOffersRow.addView(mAllTagsPill, lp);
        mWays.addView(mOffersRow, sides(14, 0, 8, 0));
        mSearchBox.addView(mWays);
        column.addView(mSearchBox);
    }

    private void buildPath(@NonNull LinearLayout column) {
        LinearLayout path = row();
        path.setBackground(box(Color.TRANSPARENT, 1.25f, FileDialogStyle.color(FileDialogStyle.BOX_FRAME), 14));
        round(path, 14);
        LinearLayout first = row();
        first.setPaddingRelative(dp(12), 0, 0, 0);
        first.addView(image(R.drawable.ic_fd_directory, FileDialogStyle.DIRECTORY), new LinearLayout.LayoutParams(dp(22), dp(22)));
        mStorage = text("", 15, FileDialogStyle.INFO, false);
        mStorage.setSingleLine(true);
        mStorage.setEllipsize(TextUtils.TruncateAt.END);
        mStorage.setMaxWidth(dp(180));
        mStorage.setPaddingRelative(dp(8), dp(10), 0, dp(10));
        first.addView(mStorage);
        first.addView(image(R.drawable.ic_expand_more, FileDialogStyle.INFO), new LinearLayout.LayoutParams(dp(20), dp(20)));
        first.setContentDescription(getString(R.string.fd_places));
        first.setOnClickListener(v -> openPlaces());
        first.setOnLongClickListener(v -> askPath());
        ripple(first, 14);
        path.addView(first);
        mCrumbScroll = SideClip.of(new HorizontalScrollView(this));
        mCrumbScroll.setHorizontalScrollBarEnabled(false);
        mCrumbScroll.setFillViewport(true);
        mCrumbs = row();
        mCrumbs.setPaddingRelative(0, 0, dp(8), 0);
        mCrumbs.setOnLongClickListener(v -> askPath());
        mCrumbScroll.addView(mCrumbs, new FrameLayout.LayoutParams(-2, -1));
        path.addView(mCrumbScroll, new LinearLayout.LayoutParams(0, -2, 1));
        column.addView(mPathBox = path, sides(14, 0, 0, 0));
    }

    private void buildRoom(@NonNull LinearLayout column) {
        mRoom = new LinearLayout(this);
        mRoom.setOrientation(LinearLayout.VERTICAL);
        LinearLayout words = row();
        words.addView(mUsedText = text(" ", 12, FileDialogStyle.INFO, false), new LinearLayout.LayoutParams(0, -2, 1));
        words.addView(mFreeText = text(" ", 12, FileDialogStyle.INFO, false));
        mRoom.addView(words);
        LinearLayout bar = row();
        bar.setBackground(box(ColorUtils.setAlphaComponent(FileDialogStyle.color(FileDialogStyle.DIVIDER), 128), 0, 0, 2));
        bar.addView(mBarUsed = new View(this), new LinearLayout.LayoutParams(0, -1, 0));
        bar.addView(mBarFree = new View(this), new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(4));
        lp.topMargin = dp(2);
        mRoom.addView(bar, lp);
        column.addView(mRoom, sides(18, 8, 0, 0));
    }

    private void buildFilters(@NonNull LinearLayout column) {
        mFilters = new FilterHead(this, "file_dialog");
        mFilters.setCountInRow();
        mFilters.setListener(new FilterHead.Listener() {
            @Override
            public void onClearAll() {
                clearFilters();
                lookFor();
            }

            @Override
            public void onState(@Nullable String id) {
                mKind = id == null ? null : FileEntry.Group.valueOf(id);
                lookFor();
            }

            @Override
            public void onChip(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
                flip(chip);
            }

            @Override
            public void onTokenRemoved(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
                flip(chip);
            }
        });
        boolean[] open = {mFilters.isOpen()};
        mFilters.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (open[0] == mFilters.isOpen()) return;
            open[0] = mFilters.isOpen();
            v.post(this::fit);
        });
        mFilterRoom = new MostHigh(this);
        mFilterRoom.addView(mFilters);
        column.addView(mFilterRoom, sides(4, 0, 0, 0));
    }

    private void buildList(@NonNull LinearLayout column) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(box(Color.TRANSPARENT, 1.25f, FileDialogStyle.color(FileDialogStyle.BOX_FRAME), 16));
        int inside = Math.max(1, Math.round(1.25f * mDensity));
        box.setPadding(inside, inside, inside, inside);
        round(box, 16);
        LinearLayout head = row();
        head.setMinimumHeight(dp(48));
        head.setPaddingRelative(dp(16), 0, dp(8), 0);
        mCount = text("", 14, FileDialogStyle.INFO, false);
        mCount.setMaxLines(2);
        mCount.setPaddingRelative(0, 0, dp(8), 0);
        head.addView(mCount, new LinearLayout.LayoutParams(0, -2, 1));
        mSide = bigPill(getString(R.string.fd_new_directory), 14, false);
        icon(mSide, R.drawable.ic_fd_directory_new, 18, FileDialogStyle.DIRECTORY);
        mSide.setOnClickListener(v -> onSide());
        if (mMode != FileDialog.MODE_OPEN) head.addView(mSide);
        box.addView(head);
        box.addView(divider(), new LinearLayout.LayoutParams(-1, dp(1)));
        FrameLayout area = new FrameLayout(this);
        mList = new RecyclerView(this);
        mList.setClipToPadding(false);
        mList.setItemAnimator(null);
        mGrid = new GridLayoutManager(this, 1);
        mGrid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return mAdapter.isHeading(position) ? mGrid.getSpanCount() : 1;
            }
        });
        mList.setLayoutManager(mGrid);
        mList.addItemDecoration(new FileDialogAdapter.Lines());
        mList.setAdapter(mAdapter);
        mList.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(this::layList);
        });
        mFilters.attachScrolling(mList);
        area.addView(mList, new FrameLayout.LayoutParams(-1, -1));
        area.addView(new FileDialogAdapter.Grip(this, mList), new FrameLayout.LayoutParams(dp(20), -1, Gravity.RIGHT));
        mSays = text("", 15, FileDialogStyle.INFO, false);
        mSays.setPadding(dp(16), dp(16), dp(16), dp(16));
        area.addView(mSays, new FrameLayout.LayoutParams(-1, -2));
        box.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        column.addView(mListBox = box, sides(14, 10, 4, 1));
    }

    private void buildFoot(@NonNull LinearLayout column) {
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        if (mMode == FileDialog.MODE_SAVE) {
            LinearLayout label = row();
            label.setPaddingRelative(dp(4), 0, 0, dp(4));
            label.addView(image(R.drawable.ic_edit, FileDialogStyle.NAME), new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView word = text(getString(R.string.fd_file_name), 14, FileDialogStyle.ENTRY, true);
            word.setPaddingRelative(dp(6), 0, 0, 0);
            label.addView(word);
            foot.addView(mNameLabel = label);
            LinearLayout field = row();
            field.setPadding(dp(12), dp(2), dp(12), dp(2));
            int frame = FileDialogStyle.color(FileDialogStyle.FIELD_FRAME);
            field.setBackground(box(Color.TRANSPARENT, 1.25f, frame, 14));
            mNameIcon = image(R.drawable.ic_file, FileDialogStyle.NAME);
            field.addView(mNameIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
            mName = field(17);
            mName.setContentDescription(getString(R.string.fd_file_name));
            mName.setPadding(0, dp(11), 0, dp(11));
            mName.setSingleLine(false);
            mName.setHorizontallyScrolling(false);
            mName.setMaxLines(3);
            mName.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            mName.setOnFocusChangeListener((v, on) -> field.setBackground(box(Color.TRANSPARENT, on ? 2 : 1.25f, frame, 14)));
            mName.addTextChangedListener(new After(() -> {
                mNameIcon.setImageResource(FileEntry.kindOf(mName.getText().toString()).icon);
                if (mMain != null) showChoice();
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMarginStart(dp(10));
            field.addView(mName, lp);
            foot.addView(field);
        }
        PillRow pills = new PillRow(this);
        TextView cancel = bigPill(getString(R.string.cancel), 16, false);
        icon(cancel, R.drawable.ic_close_24dp, 20, FileDialogStyle.TOOL);
        cancel.setOnClickListener(v -> finish());
        pills.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        mMain = bigPill(getString(mMode == FileDialog.MODE_SAVE ? R.string.fd_save
                : mMode == FileDialog.MODE_DIRECTORY ? R.string.fd_use_directory : R.string.fd_open), 16, true);
        icon(mMain, modeIcon(), 20, modeRole());
        mMain.setOnClickListener(v -> onMain());
        pills.addView(mMain, new LinearLayout.LayoutParams(-2, -2));
        foot.addView(pills, under(dp(12)));
        column.addView(foot, sides(14, 6, 14, 0));
    }

    // ---------------------------------------------------------------- small parts

    private int dp(int v) {
        return Math.round(v * mDensity);
    }

    @NonNull
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    @NonNull
    private FlowLayout flow() {
        FlowLayout f = new FlowLayout(this);
        f.setChildSpacing(dp(6));
        f.setRowSpacing(dp(6));
        return f;
    }

    @NonNull
    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(FileDialogStyle.color(FileDialogStyle.DIVIDER));
        return v;
    }

    private static void style(@NonNull TextView t, int size, @NonNull String role, boolean bold) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(FileDialogStyle.color(role));
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    @NonNull
    private TextView text(@NonNull CharSequence text, int size, @NonNull String role, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        style(t, size, role, bold);
        return t;
    }

    @NonNull
    private EditText field(int size) {
        EditText e = new EditText(this);
        e.setBackground(null);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        style(e, size, FileDialogStyle.FIELD_TEXT, false);
        return e;
    }

    @NonNull
    private ImageView image(@DrawableRes int icon, @NonNull String role) {
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setImageTintList(ColorStateList.valueOf(FileDialogStyle.color(role)));
        return i;
    }

    /** An icon without a frame, {@code touch} dp to touch. */
    @NonNull
    private ImageView round(@DrawableRes int icon, @StringRes int label, int touch, int size, @NonNull View.OnClickListener onTap) {
        ImageView i = image(icon, FileDialogStyle.TOOL);
        int p = dp((touch - size) / 2);
        i.setPadding(p, p, p, p);
        i.setContentDescription(getString(label));
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            i.setBackgroundResource(tv.resourceId);
        }
        i.setOnClickListener(onTap);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(touch), dp(touch)));
        return i;
    }

    @NonNull
    private GradientDrawable box(int ground, float stroke, int frame, int corners) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ground);
        g.setCornerRadius(corners * mDensity);
        if (stroke > 0) g.setStroke(Math.max(1, Math.round(stroke * mDensity)), frame);
        return g;
    }

    private void round(@NonNull View v, int corners) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corners * mDensity);
            }
        });
    }

    private void ripple(@NonNull View v, int corners) {
        v.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(
                FileDialogStyle.color(FileDialogStyle.TOOL), 77)), null, box(Color.WHITE, 0, 0, corners)));
    }

    /** A pill of the foot and of the list's head line. */
    @NonNull
    private TextView bigPill(@NonNull String label, int size, boolean main) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Pills.plain(t, main);
        // Dimmed as a whole while it cannot be used, not by its letters.
        t.setTextColor(ForkPalette.get(this, ForkPalette.BUTTON_TEXT));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        return t;
    }

    /** A small pill of the search; {@code frame} and {@code ink} are colour roles. */
    @NonNull
    private TextView small(@NonNull CharSequence label, int size, boolean on, @NonNull String frame, @NonNull String ink) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(34));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        pill(t, on, frame, ink);
        return t;
    }

    private void pill(@NonNull TextView t, boolean on, @NonNull String frame, @NonNull String ink) {
        t.setBackground(Pills.frame(this, on, FileDialogStyle.color(frame)));
        t.setPadding(dp(11), dp(5), dp(11), dp(5));
        t.setTextColor(FileDialogStyle.color(ink));
        t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setSelected(on);
    }

    @Nullable
    private Drawable sized(@DrawableRes int icon, int size, int color) {
        Drawable d = ContextCompat.getDrawable(this, icon);
        if (d == null) return null;
        d = d.mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(size), dp(size));
        return d;
    }

    private void icon(@NonNull TextView t, @DrawableRes int icon, int size, @NonNull String role) {
        t.setCompoundDrawablesRelative(sized(icon, size, FileDialogStyle.color(role)), null, null, null);
        t.setCompoundDrawablePadding(dp(6));
    }

    private void endIcon(@NonNull TextView t, @DrawableRes int icon, int size, int color) {
        t.setCompoundDrawablesRelative(null, null, sized(icon, size, color), null);
    }

    private static final class After implements TextWatcher {
        private final Runnable mThen;

        After(@NonNull Runnable then) {
            mThen = then;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            mThen.run();
        }
    }

    /** A scrolling view that is at most so high. */
    @SuppressLint("ViewConstructor")
    private static final class MostHigh extends ScrollView {
        private int mMost = Integer.MAX_VALUE >> 2;

        MostHigh(@NonNull Context context) {
            super(context);
        }

        void setMost(int most) {
            if (mMost == most) return;
            mMost = most;
            requestLayout();
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(mMost, MeasureSpec.AT_MOST));
        }
    }

    /**
     * The two pills of the foot, at the right, 12 dp apart; where both do not fit on one line, under
     * each other and 8 dp apart. Neither is squeezed.
     */
    @SuppressLint("ViewConstructor")
    private static final class PillRow extends LinearLayout {
        PillRow(@NonNull Context context) {
            super(context);
            setGravity(Gravity.END);
        }

        @Override
        protected void onMeasure(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            int wide = Math.round(12 * d), free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(free, free);
                wide += getChildAt(i).getMeasuredWidth();
            }
            boolean stacked = wide > MeasureSpec.getSize(w);
            setOrientation(stacked ? VERTICAL : HORIZONTAL);
            LayoutParams lp = (LayoutParams) getChildAt(1).getLayoutParams();
            lp.topMargin = stacked ? Math.round(8 * d) : 0;
            lp.setMarginStart(stacked ? 0 : Math.round(12 * d));
            // A start margin set while measuring counts only once it is resolved to left or right;
            // without this the two pills can touch.
            lp.resolveLayoutDirection(getLayoutDirection());
            super.onMeasure(w, h);
        }
    }
}
