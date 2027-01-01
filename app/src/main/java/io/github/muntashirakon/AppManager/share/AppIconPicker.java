// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.filedialog.TagNames;
import io.github.muntashirakon.AppManager.filterlook.FilterHead;
import io.github.muntashirakon.AppManager.filterlook.FilterModel;
import io.github.muntashirakon.AppManager.filterlook.SisterApps;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

/**
 * Fork (白い熊, 2026-12-31): the list of the installed apps for choosing the icon of one, by name, with the
 * house search field and 族. Names are read in the background, and so is each icon when its row comes
 * into view. A port of 書類管理’s {@code SkAppPicker}.
 */
final class AppIconPicker {
    interface Picked {
        void onPicked(@NonNull Drawable icon);
    }

    private static final class App {
        final ApplicationInfo info;
        final String name;
        final String words;
        @Nullable
        volatile Drawable icon;

        App(@NonNull ApplicationInfo info, @NonNull String name) {
            this.info = info;
            this.name = name;
            this.words = TagNames.fold(name + "\n" + info.packageName);
        }
    }

    private final Activity mActivity;
    private final PackageManager mPm;
    private final Picked mPicked;
    private final float mDensity;
    private final ExecutorService mIcons = Executors.newSingleThreadExecutor();
    private final FilterHead mHead;
    private final RecyclerView mList;
    private final Adapter mAdapter = new Adapter();
    private final AlertDialog mDialog;
    @Nullable
    private List<App> mAll;
    private List<App> mShown = Collections.emptyList();
    @NonNull
    private Set<String> mSisters = Collections.emptySet();
    private boolean mSisterOnly;
    private String mQuery = "";

    AppIconPicker(@NonNull Activity activity, @NonNull Picked picked) {
        mActivity = activity;
        mPm = activity.getPackageManager();
        mPicked = picked;
        mDensity = activity.getResources().getDisplayMetrics().density;
        mHead = new FilterHead(activity, "share_icon");
        mHead.setFoldShown(false);
        mHead.useOwnField(R.string.share_app_picker_hint);
        mHead.setListener(new FilterHead.Listener() {
            @Override
            public void onQuery(@NonNull String text) {
                mQuery = text;
                refresh();
            }

            @Override
            public void onClearAll() {
                mQuery = "";
                mSisterOnly = false;
                mHead.setQueryText("");
                refresh();
            }

            @Override
            public void onSister(boolean on) {
                mSisterOnly = on;
                refresh();
            }
        });
        mList = new RecyclerView(activity);
        // The same threshold as in the share dialog.
        mList.setLayoutManager(new GridLayoutManager(activity,
                activity.getResources().getConfiguration().screenWidthDp >= 600 ? 2 : 1));
        mList.setAdapter(mAdapter);
        LinearLayout content = new Tall(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(4), dp(16), dp(4));
        // The field is not to open the keyboard by itself.
        content.setFocusableInTouchMode(true);
        content.addView(mHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(mList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        mDialog = ForkDialog.present(ForkDialog.builder(activity)
                .setTitle(R.string.share_app_picker_title)
                .setIcon(SharePill.tinted(activity, R.drawable.ic_share_apps, ForkPalette.get(activity, ForkPalette.DIALOG_TEXT)))
                .setView(content)
                .setNegativeButton(R.string.cancel, null));
        mDialog.setOnDismissListener(d -> mIcons.shutdownNow());
        Window window = mDialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        refresh();
        load();
        SisterApps.load(activity, sisters -> {
            mSisters = sisters;
            if (mSisterOnly) refresh();
        });
    }

    private int dp(float v) {
        return Math.round(v * mDensity);
    }

    /** As high as the window lets it be: it does not jump while the list grows shorter. */
    private static final class Tall extends LinearLayout {
        Tall(@NonNull Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int wide, int tall) {
            super.onMeasure(wide, MeasureSpec.getMode(tall) == MeasureSpec.AT_MOST
                    ? MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(tall), MeasureSpec.EXACTLY) : tall);
        }
    }

    private void load() {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<App> all = new ArrayList<>();
            // Frozen apps too; what is gone and left only its data is not installed.
            for (ApplicationInfo i : mPm.getInstalledApplications(PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES
                    | PackageManagerCompat.MATCH_DISABLED_COMPONENTS)) {
                if ((i.flags & ApplicationInfo.FLAG_INSTALLED) != 0) all.add(new App(i, i.loadLabel(mPm).toString()));
            }
            Collator collator = Collator.getInstance();
            Collections.sort(all, (a, b) -> collator.compare(a.name, b.name));
            ThreadUtils.postOnMainThread(() -> {
                if (!mDialog.isShowing()) return;
                mAll = all;
                refresh();
            });
        });
    }

    @SuppressWarnings("NotifyDataSetChanged")
    private void refresh() {
        String[] words = TagNames.fold(mQuery).trim().split("[ \u3000]+");
        List<App> shown = new ArrayList<>();
        if (mAll != null) {
            next:
            for (App a : mAll) {
                if (mSisterOnly && !mSisters.contains(a.info.packageName)) continue;
                for (String w : words) if (!a.words.contains(w)) continue next;
                shown.add(a);
            }
        }
        mShown = shown;
        mAdapter.notifyDataSetChanged();
        mList.scrollToPosition(0);
        FilterModel m = new FilterModel();
        m.found = mAll == null ? -1 : shown.size();
        m.total = mAll == null ? -1 : mAll.size();
        m.queryOn = !mQuery.isEmpty();
        m.sisterShown = true;
        m.sisterOn = mSisterOnly;
        mHead.setModel(m);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        @Nullable
        volatile App app;

        Holder(@NonNull LinearLayout row, @NonNull ImageView icon, @NonNull TextView name) {
            super(row);
            this.icon = icon;
            this.name = name;
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @Override
        public int getItemCount() {
            return mShown.size();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LinearLayout row = new LinearLayout(mActivity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPaddingRelative(dp(12), dp(7), dp(14), dp(7));
            row.setBackground(Pills.frame(mActivity, false, ForkPalette.get(mActivity, ForkPalette.MENU_FRAME)));
            ImageView icon = new ImageView(mActivity);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
            iconLp.setMarginEnd(dp(10));
            row.addView(icon, iconLp);
            TextView name = new TextView(mActivity);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            name.setTextColor(ForkPalette.get(mActivity, ForkPalette.MENU_TEXT));
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.setLayoutParams(lp);
            return new Holder(row, icon, name);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            App app = mShown.get(position);
            h.app = app;
            h.name.setText(app.name);
            h.icon.setImageDrawable(app.icon);
            h.itemView.setOnClickListener(v -> {
                Drawable icon = app.icon != null ? app.icon : app.info.loadIcon(mPm);
                mDialog.dismiss();
                mPicked.onPicked(icon);
            });
            if (app.icon != null || mIcons.isShutdown()) return;
            mIcons.execute(() -> {
                // Scrolled past in the meantime: not worth reading now.
                if (h.app != app) return;
                Drawable icon = app.info.loadIcon(mPm);
                ThreadUtils.postOnMainThread(() -> {
                    app.icon = icon;
                    if (h.app == app) h.icon.setImageDrawable(icon);
                });
            });
        }
    }
}
