// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.PerProcessActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.filedialog.FileDialog;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.MenuPills;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.AppManager.utils.UIUtils;

/**
 * Fork (白い熊, 2026-12-31): the share dialog in place of the system’s sheet, with the look and measures of
 * the black-yellow skill, section “Share dialog”: every app that takes what is shared is an outlined pill
 * with its own icon, in two columns where the screen is wide. A pill is held and moved to its place, and
 * the order is kept; held and let go, it shows its menu.
 * <p>
 * A see-through activity and not a plain dialog, because a share is also asked for by a notification and
 * from places that have no activity at hand; a fold of the phone lays the list anew.
 */
public final class ShareActivity extends PerProcessActivity {
    private static final String EXTRA_SEND = "send";
    private static final int FRAME = 2; // dp, the frame of a dialog

    private Intent mSend;
    private List<ShareTargets.Target> mTargets = new ArrayList<>();
    private Map<String, ShareTargets.Edit> mEdits = Collections.emptyMap();
    private int mColumns;
    private RecyclerView mList;
    private Adapter mAdapter;
    @Nullable
    private AlertDialog mDialog;
    /** The app that is asked for a destination, and the editor that asks; null: “Add…” does. */
    @Nullable
    private String mPicking;
    @Nullable
    private ShareEditor mEditor;
    private boolean mStale;

    private final ActivityResultLauncher<Intent> mPick = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                Intent data = result.getData();
                String destination = data == null ? null : data.getStringExtra(ShareTargets.EXTRA_DESTINATION);
                if (mPicking == null || result.getResultCode() != Activity.RESULT_OK || TextUtils.isEmpty(destination)) return;
                String label = data.getStringExtra(ShareTargets.EXTRA_LABEL);
                ShareTargets.Link link = new ShareTargets.Link(mPicking, destination,
                        label == null || label.trim().isEmpty() ? getString(R.string.share_unnamed) : label,
                        ShareTargets.readPicture(data.getByteArrayExtra(ShareTargets.EXTRA_ICON)));
                boolean guarded = data.getBooleanExtra(ShareTargets.EXTRA_PROTECTED, false);
                if (mEditor != null) {
                    mEditor.setDestination(link, guarded);
                } else if (ShareTargets.hasLink(this, link.key())) {
                    UIUtils.displayLongToast(R.string.share_link_exists);
                } else if (guarded) {
                    // Nothing of it is kept before “Add”.
                    edit(new ShareTargets.Target(link, appIcon(link.app)), true, true);
                } else {
                    ShareTargets.saveLink(this, null, link, null);
                    load();
                }
            });

    private final ActivityResultLauncher<String> mPicture = registerForActivityResult(
            new FileDialog.Open(R.string.fd_for_share_icon, "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif"), uri -> {
                ShareEditor editor = mEditor;
                if (uri == null || editor == null) return;
                Context app = getApplicationContext();
                ThreadUtils.postOnBackgroundThread(() -> {
                    String picture = SharePicture.ofFile(app, uri);
                    ThreadUtils.postOnMainThread(() -> {
                        if (mEditor != editor) return;
                        if (picture != null) editor.setPicture(picture, false);
                        else UIUtils.displayLongToast(R.string.share_picture_unreadable);
                    });
                });
            });

    /** @param send an ACTION_SEND or ACTION_SEND_MULTIPLE, not wrapped into a chooser */
    @NonNull
    public static Intent intent(@NonNull Context context, @NonNull Intent send) {
        return new Intent(context, ShareActivity.class).putExtra(EXTRA_SEND, send);
    }

    public static void show(@NonNull Context context, @NonNull Intent send) {
        Intent intent = intent(context, send);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    @Override
    public boolean getTransparentBackground() {
        return true;
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        mSend = IntentCompat.getParcelableExtra(getIntent(), EXTRA_SEND, Intent.class);
        if (mSend == null) {
            finish();
            return;
        }
        if (state != null) mPicking = state.getString("picking");
        load();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("picking", mPicking);
    }

    @Override
    protected void onDestroy() {
        close();
        super.onDestroy();
    }

    /** Takes the dialog away without ending the activity. */
    private void close() {
        if (mDialog == null) return;
        mDialog.setOnDismissListener(null);
        mDialog.dismiss();
        mDialog = null;
    }

    /** A fold or a turn: the dialog is laid anew, but never over an open editor. */
    @Override
    public void onConfigurationChanged(@NonNull Configuration config) {
        super.onConfigurationChanged(config);
        if (mSend == null) return;
        if (mEditor != null) mStale = true;
        else load();
    }

    private void load() {
        mStale = false;
        mColumns = getResources().getConfiguration().screenWidthDp >= 600 ? 2 : 1;
        Context app = getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            List<ShareTargets.Target> targets = ShareTargets.all(app, mSend);
            ThreadUtils.postOnMainThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                close();
                mTargets = targets;
                mEdits = ShareTargets.edits(this);
                open();
            });
        });
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Nullable
    private Drawable tinted(@DrawableRes int res, @NonNull String role) {
        Drawable d = AppCompatResources.getDrawable(this, res);
        if (d == null) return null;
        d = d.mutate();
        d.setTintList(ColorStateList.valueOf(ForkPalette.get(this, role)));
        return d;
    }

    // ---- the dialog ----

    private void open() {
        mAdapter = new Adapter();
        mList = new RecyclerView(this);
        mList.setLayoutManager(new GridLayoutManager(this, mColumns));
        mList.setAdapter(mAdapter);
        // Below the last line there is room for the button that floats over the list.
        mList.setPadding(dp(13 - FRAME), dp(4), dp(13 - FRAME), dp(46));
        mList.setClipToPadding(false);
        new ItemTouchHelper(new Drag()).attachToRecyclerView(mList);

        TextView cancel = new TextView(this);
        cancel.setText(R.string.cancel);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        cancel.setTextColor(ForkPalette.get(this, ForkPalette.BUTTON_TEXT));
        cancel.setGravity(Gravity.CENTER);
        cancel.setMinHeight(dp(36));
        cancel.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(ForkPalette.get(this, ForkPalette.DIALOG_BG));
        ground.setCornerRadius(dp(100));
        cancel.setBackground(new LayerDrawable(new Drawable[]{ground,
                Pills.frame(this, false, ForkPalette.get(this, ForkPalette.BUTTON_FRAME))}));
        cancel.setOnClickListener(v -> finish());

        FrameLayout.LayoutParams cancelAt = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT);
        cancelAt.rightMargin = dp(16 - FRAME);
        cancelAt.bottomMargin = dp(8 - FRAME);
        Pane pane = new Pane(this);
        // The frame of the window is drawn behind its contents.
        pane.setPadding(dp(FRAME), 0, dp(FRAME), dp(FRAME));
        pane.addView(mList, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pane.addView(new ShareScroll(this, mList, cancel),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pane.addView(cancel, cancelAt);

        mDialog = ForkDialog.present(ForkDialog.builder(this)
                .setTitle(R.string.share)
                .setIcon(tinted(R.drawable.ic_share, ForkPalette.ICON_SHARE))
                .setView(pane));
        mDialog.setOnDismissListener(d -> finish());
        fit(mDialog);
    }

    /** As tall as the list; what lies over it takes its size from it. */
    private final class Pane extends FrameLayout {
        Pane(@NonNull Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int wide, int tall) {
            int height = MeasureSpec.getSize(tall);
            if (MeasureSpec.getMode(tall) != MeasureSpec.EXACTLY) {
                measureChildWithMargins(mList, wide, 0, tall, 0);
                height = mList.getMeasuredHeight() + getPaddingTop() + getPaddingBottom();
            }
            super.onMeasure(wide, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    /**
     * The window is centred on the whole screen, the status bar included: one that is as tall as the
     * screen lets it be has its top frame beneath that bar. So it stays clear of the higher bar at both
     * ends, and the list scrolls inside. The frame stands 16 dp inside the window.
     */
    private void fit(@NonNull AlertDialog dialog) {
        View screen = getWindow().getDecorView();
        screen.post(() -> {
            Window window = dialog.getWindow();
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(screen);
            if (window == null || insets == null || screen.getHeight() == 0 || !dialog.isShowing()) return;
            Insets bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars());
            int bar = Math.max(bars.top, bars.bottom);
            int width = Math.min(screen.getWidth(), dp((mColumns == 2 ? 620 : 420) + 32));
            View panel = window.getDecorView();
            panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(screen.getHeight() - 2 * Math.max(0, bar + dp(8) - dp(16)),
                            View.MeasureSpec.AT_MOST));
            window.setLayout(width, panel.getMeasuredHeight());
        });
    }

    // ---- sending ----

    private void send(@NonNull ShareTargets.Target t) {
        if (t.link != null) {
            sendTo(t.link);
            return;
        }
        // A task of its own for the other app, as the system’s sheet gives it.
        Intent intent = new Intent(mSend).setComponent(t.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        if (intent.hasExtra(Intent.EXTRA_STREAM)) intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        start(intent);
    }

    private void start(@NonNull Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayLongToast(R.string.share_app_gone);
        }
        finish();
    }

    private void sendTo(@NonNull ShareTargets.Link link) {
        ArrayList<Uri> files = new ArrayList<>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(mSend.getAction())) {
            ArrayList<Uri> all = IntentCompat.getParcelableArrayListExtra(mSend, Intent.EXTRA_STREAM, Uri.class);
            if (all != null) files.addAll(all);
        } else {
            Uri one = IntentCompat.getParcelableExtra(mSend, Intent.EXTRA_STREAM, Uri.class);
            if (one != null) files.add(one);
        }
        String type = mSend.getType();
        if (files.isEmpty()) {
            CharSequence text = mSend.getCharSequenceExtra(Intent.EXTRA_TEXT);
            Intent plain = text == null ? null
                    : ShareTargets.sendingText(this, link, mSend.getStringExtra(Intent.EXTRA_SUBJECT), text);
            if (plain != null) {
                start(plain);
                return;
            }
            try {
                files.add(ShareTargets.textFile(this, mSend.getStringExtra(Intent.EXTRA_SUBJECT),
                        text == null ? "" : text.toString()));
                type = "text/plain";
            } catch (IOException e) {
                UIUtils.displayLongToast(R.string.share_failed);
                return;
            }
        }
        Intent intent = ShareTargets.sending(this, link, files, type == null ? "*/*" : type);
        if (intent == null) {
            UIUtils.displayLongToast(R.string.share_app_gone);
            return;
        }
        // The transfer may outlive the window it began in, and with it the right to read.
        for (Uri file : files) {
            try {
                grantUriPermission(link.app, file, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) {
                // Not ours to give; the intent’s own grant is tried.
            }
        }
        start(intent);
    }

    // ---- menus ----

    /** A menu over the dialog: rows of pills, closed by a tap on any of them. */
    private final class Menu {
        private final LinearLayout mRows = new LinearLayout(ShareActivity.this);
        private AlertDialog mMenu;

        Menu() {
            mRows.setOrientation(LinearLayout.VERTICAL);
            mRows.setPadding(dp(16), 0, dp(16), dp(16));
        }

        void row(@DrawableRes int icon, @NonNull CharSequence label, boolean opens, @NonNull String role, @NonNull Runnable action) {
            boolean red = ForkPalette.DELETE.equals(role);
            mRows.addView(MenuPills.pillRow(ShareActivity.this, icon, label, opens,
                    ForkPalette.get(ShareActivity.this, red ? role : ForkPalette.MENU_FRAME),
                    ForkPalette.get(ShareActivity.this, role), v -> {
                        mMenu.dismiss();
                        action.run();
                    }));
        }

        boolean isEmpty() {
            return mRows.getChildCount() == 0;
        }

        void show(@NonNull CharSequence title) {
            ScrollView scroll = new ScrollView(ShareActivity.this);
            scroll.addView(mRows);
            mMenu = ForkDialog.present(ForkDialog.builder(ShareActivity.this).setTitle(title).setView(scroll));
        }
    }

    /** The menu of “Add…”: the apps that offer places of their own, and the hidden apps. */
    private void add() {
        Menu menu = new Menu();
        for (Map.Entry<String, String> app : ShareTargets.offering(this).entrySet()) {
            menu.row(R.drawable.ic_share_add, getString(R.string.share_target_in, app.getValue()), true, ForkPalette.ICON_SHARE,
                    () -> pick(app.getKey(), null));
        }
        int hidden = ShareTargets.hidden(this).size();
        if (hidden > 0) {
            menu.row(R.drawable.ic_eye, getString(R.string.share_hidden, hidden), true, ForkPalette.ICON_VIEW, this::showHidden);
        }
        if (menu.isEmpty()) UIUtils.displayLongToast(R.string.share_nothing_to_add);
        else menu.show(getString(R.string.share_add_title));
    }

    /** Opens the app’s own chooser; {@code current} is marked in it. */
    void pick(@NonNull String app, @Nullable String current) {
        mPicking = app;
        Intent intent = new Intent(ShareTargets.ACTION_PICK).setPackage(app);
        if (current != null) intent.putExtra(ShareTargets.EXTRA_DESTINATION, current);
        try {
            mPick.launch(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            UIUtils.displayLongToast(R.string.share_app_gone);
        }
    }

    /** “Picture…” of the editor. */
    void pickPicture() {
        mPicture.launch(null);
    }

    @Nullable
    private Drawable appIcon(@NonNull String app) {
        try {
            return getPackageManager().getApplicationIcon(app);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void edit(@NonNull ShareTargets.Target t, boolean isNew, boolean guarded) {
        mEditor = new ShareEditor(this, t, mEdits.get(t.key), isNew, guarded, saved -> {
            mEditor = null;
            if (saved || mStale) load();
        });
    }

    private void showHidden() {
        Menu menu = new Menu();
        for (String key : ShareTargets.hidden(this)) {
            menu.row(R.drawable.ic_eye, ShareTargets.labelOf(this, key), false, ForkPalette.ICON_VIEW, () -> {
                ShareTargets.setHidden(this, key, false);
                load();
            });
        }
        menu.show(getString(R.string.share_hidden_title));
    }

    private void menu(@NonNull ShareTargets.Target t) {
        int at = mTargets.indexOf(t), end = mTargets.size() - 1;
        Menu menu = new Menu();
        menu.row(R.drawable.ic_edit, getString(R.string.share_edit), true, ForkPalette.ICON_VIEW, () -> edit(t, false, false));
        if (at > 0) {
            menu.row(R.drawable.ic_share_to_top, getString(R.string.share_to_top), false, ForkPalette.ICON_VIEW, () -> moveAndKeep(at, 0));
        }
        if (at < end) {
            menu.row(R.drawable.ic_share_to_bottom, getString(R.string.share_to_bottom), false, ForkPalette.ICON_VIEW, () -> moveAndKeep(at, end));
        }
        if (ShareTargets.hasOrder(this)) {
            menu.row(R.drawable.ic_drag, getString(R.string.share_reset_order), false, ForkPalette.ICON_CONNECT, () -> {
                ShareTargets.resetOrder(this);
                load();
            });
        }
        if (t.link != null) {
            menu.row(R.drawable.ic_trash_can, getString(R.string.share_remove), false, ForkPalette.DELETE, () -> {
                ShareTargets.remove(this, t.link);
                load();
            });
        } else {
            menu.row(R.drawable.ic_fd_eye_off, getString(R.string.share_hide), false, ForkPalette.ICON_BLOCK, () -> {
                ShareTargets.setHidden(this, t.key, true);
                load();
            });
        }
        menu.show(SharePill.name(t, mEdits.get(t.key)));
    }

    private void move(int from, int to) {
        mTargets.add(to, mTargets.remove(from));
        mAdapter.notifyItemMoved(from, to);
    }

    private void moveAndKeep(int from, int to) {
        move(from, to);
        mList.scrollToPosition(to);
        ShareTargets.keepOrder(this, mTargets);
    }

    // ---- the pills ----

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView label;

        Holder(@NonNull View row, @NonNull ImageView icon, @NonNull TextView label) {
            super(row);
            this.icon = icon;
            this.label = label;
        }
    }

    @NonNull
    private Drawable pill(@Nullable ShareTargets.Target t, boolean held) {
        return Pills.frame(this, held, SharePill.frameColor(this, t == null ? null : mEdits.get(t.key)));
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @Override
        public int getItemCount() {
            return mTargets.size() + 1; // the last one is “Add…”
        }

        @Override
        public int getItemViewType(int position) {
            return position < mTargets.size() ? 0 : 1;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = ShareActivity.this;
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(7), dp(14), dp(7));
            row.setBackground(pill(null, false));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.setLayoutParams(lp);
            ImageView icon = new ImageView(c);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
            iconLp.setMarginEnd(dp(10));
            row.addView(icon, iconLp);
            TextView label = new TextView(c);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            label.setTextColor(ForkPalette.get(c, ForkPalette.MENU_TEXT));
            label.setSingleLine();
            label.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (type == 1) {
                icon.setImageDrawable(tinted(R.drawable.ic_share_add, ForkPalette.ICON_SHARE));
                label.setText(R.string.share_add);
                ImageView opens = new ImageView(c);
                opens.setImageDrawable(tinted(R.drawable.fork_menu_chevron, ForkPalette.MENU_TEXT));
                row.addView(opens, new LinearLayout.LayoutParams(dp(20), dp(20)));
                row.setOnClickListener(v -> add());
            }
            return new Holder(row, icon, label);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            if (position >= mTargets.size()) return;
            ShareTargets.Target t = mTargets.get(position);
            ShareTargets.Edit edit = mEdits.get(t.key);
            h.icon.setImageDrawable(SharePill.icon(ShareActivity.this, t, edit));
            h.label.setText(SharePill.name(t, edit));
            h.label.setTextColor(SharePill.textColor(ShareActivity.this, edit));
            h.itemView.setBackground(pill(t, false));
            h.itemView.setOnClickListener(v -> send(t));
        }
    }

    private final class Drag extends ItemTouchHelper.Callback {
        private boolean mMoved;
        @Nullable
        private ShareTargets.Target mHeld;

        @Override
        public int getMovementFlags(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder h) {
            return h.getItemViewType() == 1 ? 0 : makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN
                    | (mColumns > 1 ? ItemTouchHelper.START | ItemTouchHelper.END : 0), 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder h, @NonNull RecyclerView.ViewHolder over) {
            int from = h.getBindingAdapterPosition(), to = over.getBindingAdapterPosition();
            if (from < 0 || to < 0 || to >= mTargets.size()) return false;
            move(from, to);
            mMoved = true;
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder h, int direction) {
        }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder h, int state) {
            super.onSelectedChanged(h, state);
            if (state != ItemTouchHelper.ACTION_STATE_DRAG || h == null || h.getBindingAdapterPosition() < 0) return;
            mMoved = false;
            mHeld = mTargets.get(h.getBindingAdapterPosition());
            h.itemView.setBackground(pill(mHeld, true));
        }

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder h) {
            super.clearView(list, h);
            ShareTargets.Target held = mHeld;
            if (held != null) h.itemView.setBackground(pill(held, false));
            mHeld = null;
            if (held == null || mDialog == null || !mDialog.isShowing()) return;
            if (mMoved) ShareTargets.keepOrder(ShareActivity.this, mTargets);
            else menu(held);
        }
    }
}
