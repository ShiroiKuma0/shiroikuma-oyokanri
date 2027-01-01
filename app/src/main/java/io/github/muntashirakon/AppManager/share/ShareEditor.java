// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.materialswitch.MaterialSwitch;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.fonts.ColorPickerDialog;
import io.github.muntashirakon.AppManager.fonts.ColorPrefs;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.ForkSwitch;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.SideClip;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.widget.FlowLayout;

/**
 * Fork (白い熊, 2026-12-31): the editor of a pill of the share dialog, “Edit…” in the menu of a long press.
 * The form is the black-yellow skill’s, “The editor of a share pill”; a port of 書類管理’s
 * {@code SkShareEditor}. Everything is open, nothing behind a further tap. Nothing is written before
 * Save; “Reset” puts the form back to how the pill is by itself. For a protected destination it opens by
 * itself, on a target that is not saved yet, and Cancel keeps nothing of it.
 */
final class ShareEditor {
    interface Done {
        void onDone(boolean saved);
    }

    private final ShareActivity mActivity;
    private final boolean mIsNew;
    private final String mOldKey;
    private final float mDensity;
    private ShareTargets.Target mTarget;

    @Nullable
    private String mIcon;
    /** An app’s icon or a picture in the place of {@link #mIcon}, see {@link SharePicture}. */
    @Nullable
    private String mPicture;
    private boolean mAppIcon;
    @Nullable
    private Integer mColor;
    private boolean mSaved;

    private final TextView mNote;
    private final FrameLayout mPreview;
    private final FrameLayout mSendTo;
    private final EditText mName;
    private final FlowLayout mIcons;
    private final FlowLayout mOtherIcons;
    private final LinearLayout mColors;
    private final MaterialSwitch mFrame;
    private final MaterialSwitch mText;
    private final View mFrameRow;
    private final View mTextRow;
    private final TextView mReset;
    private final AlertDialog mDialog;

    ShareEditor(@NonNull ShareActivity activity, @NonNull ShareTargets.Target target, @Nullable ShareTargets.Edit edit,
                boolean isNew, boolean guarded, @NonNull Done done) {
        mActivity = activity;
        mTarget = target;
        mIsNew = isNew;
        mOldKey = target.key;
        mDensity = activity.getResources().getDisplayMetrics().density;
        if (isNew) edit = null;
        mIcon = edit == null ? null : edit.icon;
        mColor = edit == null ? null : edit.color;
        mPicture = edit == null ? null : edit.picture;
        mAppIcon = edit != null && edit.appIcon;

        int warn = ShareStyle.color(ShareStyle.PROTECTED);
        mNote = text(activity.getString(R.string.share_protected), 14, warn);
        mNote.setPadding(dp(12), dp(8), dp(12), dp(8));
        mNote.setBackground(box(14, 1.25f, warn));
        Drawable lock = SharePill.tinted(activity, R.drawable.ic_lock, warn);
        lock.setBounds(0, 0, dp(18), dp(18));
        mNote.setCompoundDrawablesRelative(lock, null, null, null);
        mNote.setCompoundDrawablePadding(dp(10));
        mNote.setVisibility(guarded ? View.VISIBLE : View.GONE);
        mPreview = new FrameLayout(activity);
        mSendTo = new FrameLayout(activity);

        mName = new EditText(activity);
        mName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        mName.setSingleLine(true);
        mName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        int frame = ForkPalette.get(activity, ForkPalette.BUTTON_FRAME);
        mName.setBackground(box(14, 1.25f, frame));
        mName.setPadding(dp(12), dp(9), dp(12), dp(9));
        mName.setOnFocusChangeListener((v, has) -> {
            v.setBackground(box(14, has ? 2 : 1.25f, frame));
            v.setPadding(dp(12), dp(9), dp(12), dp(9));
        });
        mName.setText(SharePill.name(target, edit));
        mIcons = new FlowLayout(activity);
        mIcons.setChildSpacing(dp(6));
        mIcons.setRowSpacing(dp(6));
        mOtherIcons = new FlowLayout(activity);
        mOtherIcons.setChildSpacing(dp(6));
        mOtherIcons.setRowSpacing(dp(6));
        mColors = new LinearLayout(activity);
        mColors.setGravity(Gravity.CENTER_VERTICAL);
        mFrame = new MaterialSwitch(activity);
        mText = new MaterialSwitch(activity);
        mFrame.setChecked(edit != null && edit.frame);
        mText.setChecked(edit != null && edit.text);
        mFrameRow = switchRow(mFrame, R.string.share_color_frame);
        mTextRow = switchRow(mText, R.string.share_color_text);
        mReset = button(R.string.share_editor_reset, false, v -> reset());

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(4), dp(20), dp(8));
        // The field is not to open the keyboard by itself.
        form.setFocusableInTouchMode(true);
        form.addView(mNote, wide());
        form.addView(mPreview, wide());
        if (target.link != null) {
            form.addView(caption(R.string.share_send_to));
            form.addView(mSendTo, wide());
        }
        form.addView(caption(R.string.share_editor_name));
        form.addView(mName, wide());
        form.addView(caption(R.string.share_editor_icon));
        form.addView(mIcons, wide());
        LinearLayout.LayoutParams under = wide();
        under.topMargin = dp(6);
        form.addView(mOtherIcons, under);
        form.addView(caption(R.string.share_editor_color));
        HorizontalScrollView colors = SideClip.of(new HorizontalScrollView(activity));
        colors.setHorizontalScrollBarEnabled(false);
        colors.addView(mColors);
        form.addView(colors, wide());
        form.addView(mFrameRow, wide());
        form.addView(mTextRow, wide());
        // What does not fit scrolls, the foot stays.
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        content.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        content.addView(new Foot(mReset, button(R.string.cancel, false, v -> cancel()),
                button(isNew ? R.string.add : R.string.save, true, v -> save())), wide());

        layDestination();
        layIcons();
        layColors();
        refresh();
        mName.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refresh();
            }
        });
        mFrame.setOnCheckedChangeListener((v, on) -> refresh());
        mText.setOnCheckedChangeListener((v, on) -> refresh());
        mDialog = ForkDialog.present(ForkDialog.builder(activity)
                .setTitle(R.string.share_editor_title)
                .setIcon(SharePill.tinted(activity, R.drawable.ic_edit, ForkPalette.get(activity, ForkPalette.DIALOG_TEXT)))
                .setView(content));
        mDialog.setOnDismissListener(d -> done.onDone(mSaved));
    }

    // ---- parts ----

    private int dp(float v) {
        return Math.round(v * mDensity);
    }

    @NonNull
    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    @NonNull
    private GradientDrawable box(float radius, float width, @ColorInt int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.TRANSPARENT);
        d.setCornerRadius(radius * mDensity);
        d.setStroke(Math.max(1, dp(width)), color);
        return d;
    }

    @NonNull
    private TextView text(@NonNull CharSequence says, int size, @ColorInt int color) {
        TextView t = new TextView(mActivity);
        t.setText(says);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        return t;
    }

    @NonNull
    private TextView caption(@StringRes int says) {
        TextView t = text(mActivity.getString(says), 13, ColorPrefs.getColor(mActivity, ColorPrefs.SETTINGS_DESCRIPTION));
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    @NonNull
    private TextView button(@StringRes int says, boolean main, @NonNull View.OnClickListener onClick) {
        TextView t = text(mActivity.getString(says), 14, ForkPalette.get(mActivity, ForkPalette.BUTTON_TEXT));
        t.setMaxLines(1);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(36));
        t.setPadding(dp(16), 0, dp(16), 0);
        if (main) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(Pills.frame(mActivity, main, ForkPalette.get(mActivity, ForkPalette.BUTTON_FRAME)));
        t.setOnClickListener(onClick);
        return t;
    }

    @NonNull
    private View switchRow(@NonNull MaterialSwitch sw, @StringRes int says) {
        ForkSwitch.outline(sw);
        LinearLayout row = new LinearLayout(mActivity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        row.addView(sw);
        TextView t = text(mActivity.getString(says), 16, ForkPalette.get(mActivity, ForkPalette.DIALOG_TEXT));
        t.setPaddingRelative(dp(12), 0, 0, 0);
        row.addView(t);
        row.setOnClickListener(v -> {
            if (sw.isEnabled()) sw.toggle();
        });
        return row;
    }

    private void layDestination() {
        ShareTargets.Link link = mTarget.link;
        if (link == null) return;
        int ink = ForkPalette.get(mActivity, ForkPalette.BUTTON_TEXT);
        LinearLayout pill = new LinearLayout(mActivity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPaddingRelative(dp(12), dp(7), dp(14), dp(7));
        pill.setBackground(Pills.frame(mActivity, false, ForkPalette.get(mActivity, ForkPalette.BUTTON_FRAME)));
        ImageView icon = new ImageView(mActivity);
        icon.setImageDrawable(mTarget.icon != null ? SharePill.fresh(mActivity, mTarget.icon) : SharePill.glyph(mActivity, "send", null));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        iconLp.setMarginEnd(dp(8));
        pill.addView(icon, iconLp);
        TextView name = text(link.name, 15, ink);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        pill.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView opens = new ImageView(mActivity);
        opens.setImageDrawable(SharePill.tinted(mActivity, R.drawable.fork_menu_chevron, ink));
        pill.addView(opens, new LinearLayout.LayoutParams(dp(20), dp(20)));
        pill.setOnClickListener(v -> mActivity.pick(link.app, link.destination));
        mSendTo.removeAllViews();
        mSendTo.addView(pill);
    }

    private void layIcons() {
        mIcons.removeAllViews();
        addIcon(null);
        for (Object[] g : SharePill.GLYPHS) addIcon((String) g[0]);
        mOtherIcons.removeAllViews();
        addOther(R.string.share_app_icon, R.drawable.ic_share_apps, mAppIcon,
                v -> new AppIconPicker(mActivity, icon -> setPicture(SharePicture.ofIcon(mActivity, icon), true)));
        addOther(R.string.share_picture, R.drawable.ic_share_g_image, !mAppIcon, v -> mActivity.pickPicture());
    }

    /** “App icon…” or “Picture…”; the one in use wears what was chosen. */
    private void addOther(@StringRes int says, @DrawableRes int icon, boolean ofItsKind, @NonNull View.OnClickListener onClick) {
        Drawable chosen = ofItsKind ? SharePicture.decode(mActivity, mPicture) : null;
        int ink = ForkPalette.get(mActivity, ForkPalette.BUTTON_TEXT);
        LinearLayout pill = new LinearLayout(mActivity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPaddingRelative(dp(12), dp(7), dp(14), dp(7));
        pill.setBackground(Pills.frame(mActivity, chosen != null, ForkPalette.get(mActivity, ForkPalette.BUTTON_FRAME)));
        ImageView image = new ImageView(mActivity);
        image.setImageDrawable(chosen != null ? chosen : SharePill.tinted(mActivity, icon, ink));
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        imageLp.setMarginEnd(dp(8));
        pill.addView(image, imageLp);
        TextView label = text(mActivity.getString(says), 15, ink);
        if (chosen != null) label.setTypeface(Typeface.DEFAULT_BOLD);
        pill.addView(label);
        ImageView opens = new ImageView(mActivity);
        opens.setImageDrawable(SharePill.tinted(mActivity, R.drawable.fork_menu_chevron, ink));
        pill.addView(opens, new LinearLayout.LayoutParams(dp(20), dp(20)));
        pill.setSelected(chosen != null);
        pill.setOnClickListener(onClick);
        mOtherIcons.addView(pill, new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** What “App icon…” or “Picture…” brought. */
    void setPicture(@NonNull String picture, boolean appIcon) {
        mPicture = picture;
        mAppIcon = appIcon;
        mIcon = null;
        layIcons();
        layColors();
        refresh();
    }

    private void addIcon(@Nullable String key) {
        boolean chosen = mPicture == null && TextUtils.equals(key, mIcon);
        ImageView v = new ImageView(mActivity);
        v.setImageDrawable(key == null ? SharePill.ownIcon(mActivity, mTarget) : SharePill.glyph(mActivity, key, mColor));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setBackground(box(10, chosen ? 3 : 1, ForkPalette.get(mActivity, chosen ? ForkPalette.BUTTON_FRAME : ForkPalette.DIVIDER)));
        v.setPadding(dp(9), dp(9), dp(9), dp(9));
        v.setSelected(chosen);
        v.setOnClickListener(x -> {
            mIcon = key;
            mPicture = null;
            layIcons();
            layColors();
            refresh();
        });
        mIcons.addView(v, new ViewGroup.MarginLayoutParams(dp(44), dp(44)));
    }

    @NonNull
    private GradientDrawable dot(@ColorInt int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke(Math.max(1, dp(1)), ForkPalette.get(mActivity, ForkPalette.DIVIDER));
        return d;
    }

    /** The chosen one has a ring around it with the ground between, so that yellow shows it too. */
    @NonNull
    private Drawable swatch(@ColorInt int color, boolean chosen) {
        if (!chosen) return dot(color);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(dp(3), ForkPalette.get(mActivity, ForkPalette.BUTTON_FRAME));
        return new LayerDrawable(new Drawable[]{ring, new InsetDrawable(dot(color), dp(5))});
    }

    private void layColors() {
        mColors.removeAllViews();
        int ink = ForkPalette.get(mActivity, ForkPalette.DIALOG_TEXT);
        // First: the colours the icon has by itself.
        LinearLayout own = new LinearLayout(mActivity);
        own.setGravity(Gravity.CENTER_VERTICAL);
        own.setPaddingRelative(dp(4), dp(4), dp(12), dp(4));
        own.setBackground(Pills.frame(mActivity, mColor == null, ForkPalette.get(mActivity, ForkPalette.BUTTON_FRAME)));
        GradientDrawable fill = dot(SharePill.glyphColor(mActivity));
        if (mIcon == null) {
            fill.setOrientation(GradientDrawable.Orientation.TL_BR);
            fill.setColors(new int[]{0xFFFF3D7F, 0xFFFF8000, 0xFF00B0FF, 0xFF0066FF});
        }
        View dot = new View(mActivity);
        dot.setBackground(fill);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        dotLp.setMarginEnd(dp(6));
        own.addView(dot, dotLp);
        TextView label = text(mActivity.getString(R.string.share_own_colors), 14, ink);
        if (mColor == null) label.setTypeface(Typeface.DEFAULT_BOLD);
        own.addView(label);
        own.setOnClickListener(v -> setColor(null));
        LinearLayout.LayoutParams ownLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ownLp.setMarginEnd(dp(8));
        mColors.addView(own, ownLp);
        boolean known = false;
        for (int color : SharePill.COLORS) {
            boolean chosen = mColor != null && mColor == color;
            known |= chosen;
            View v = new View(mActivity);
            v.setBackground(swatch(color, chosen));
            v.setOnClickListener(x -> setColor(color));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.setMarginEnd(dp(6));
            mColors.addView(v, lp);
        }
        // Last: any other colour. It shows the one in use when that is none of the swatches.
        boolean other = mColor != null && !known;
        TextView more = text("…", 16, ink);
        more.setGravity(Gravity.CENTER);
        more.setBackground(swatch(other ? mColor : Color.TRANSPARENT, other));
        more.setOnClickListener(v -> ColorPickerDialog.show(mActivity, mActivity.getString(R.string.share_editor_color),
                mColor != null ? mColor : SharePill.glyphColor(mActivity), color -> pill(edit(color)), this::setColor, null));
        mColors.addView(more, new LinearLayout.LayoutParams(dp(34), dp(34)));
    }

    private void setColor(@Nullable Integer color) {
        mColor = color;
        layColors();
        layIcons();
        refresh();
    }

    // ---- state ----

    /** What differs from the pill as it is by itself; null for nothing. */
    @Nullable
    private ShareTargets.Edit edit() {
        return edit(mColor);
    }

    @Nullable
    private ShareTargets.Edit edit(@Nullable Integer color) {
        String name = mName.getText().toString().trim();
        ShareTargets.Edit edit = new ShareTargets.Edit(name.isEmpty() || name.equals(mTarget.label) ? null : name,
                mIcon, color, mFrame.isChecked(), mText.isChecked(), mPicture, mAppIcon);
        return edit.isChanged() ? edit : null;
    }

    private void refresh() {
        ShareTargets.Edit edit = edit();
        mName.setHint(mTarget.label);
        mReset.setVisibility(edit != null ? View.VISIBLE : View.GONE);
        // With “Own colours” the switches have nothing to do.
        mFrame.setEnabled(mColor != null);
        mText.setEnabled(mColor != null);
        mFrameRow.setAlpha(mColor != null ? 1 : 0.38f);
        mTextRow.setAlpha(mColor != null ? 1 : 0.38f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        mPreview.removeAllViews();
        mPreview.addView(pill(edit), lp);
    }

    /** The pill as it will look, for the preview here and in the colour picker. */
    @NonNull
    private View pill(@Nullable ShareTargets.Edit edit) {
        LinearLayout pill = new LinearLayout(mActivity);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(7), dp(14), dp(7));
        pill.setBackground(Pills.frame(mActivity, true, SharePill.frameColor(mActivity, edit)));
        ImageView icon = new ImageView(mActivity);
        icon.setImageDrawable(SharePill.icon(mActivity, mTarget, edit));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.setMarginEnd(dp(10));
        pill.addView(icon, iconLp);
        TextView name = text(SharePill.name(mTarget, edit), 16, SharePill.textColor(mActivity, edit));
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        pill.addView(name);
        return pill;
    }

    private void reset() {
        mIcon = null;
        mPicture = null;
        mColor = null;
        mFrame.setChecked(false);
        mText.setChecked(false);
        mName.setText(mTarget.label);
        mName.setSelection(mName.length());
        layIcons();
        layColors();
        refresh();
    }

    /** The answer of the other app’s chooser, asked for by “Send to”. */
    void setDestination(@NonNull ShareTargets.Link link, boolean guarded) {
        if (!link.key().equals(mOldKey) && ShareTargets.hasLink(mActivity, link.key())) {
            UIUtils.displayLongToast(R.string.share_link_exists);
            return;
        }
        // A name of one’s own stays, the name of the old destination does not.
        ShareTargets.Edit edit = edit();
        boolean ownName = edit != null && edit.name != null;
        mTarget = new ShareTargets.Target(link, mTarget.icon);
        if (!ownName) mName.setText(link.name);
        mNote.setVisibility(guarded ? View.VISIBLE : View.GONE);
        layDestination();
        layIcons();
        refresh();
    }

    private void cancel() {
        mDialog.dismiss();
    }

    private void save() {
        if (mTarget.link == null) {
            ShareTargets.setEdit(mActivity, mTarget.key, edit());
        } else if (!ShareTargets.saveLink(mActivity, mIsNew ? null : mOldKey, mTarget.link, edit())) {
            UIUtils.displayLongToast(R.string.share_link_exists);
            return;
        }
        mSaved = true;
        mDialog.dismiss();
    }

    /** Reset at the left, the others at the right; Reset on a line of its own when too narrow. */
    @SuppressLint("ViewConstructor")
    private final class Foot extends ViewGroup {
        private final View mLeft;
        private final View mMiddle;
        private final View mRight;
        private boolean mStacked;

        Foot(@NonNull View left, @NonNull View middle, @NonNull View right) {
            super(mActivity);
            mLeft = left;
            mMiddle = middle;
            mRight = right;
            addView(left);
            addView(middle);
            addView(right);
            setPadding(dp(20), dp(8), dp(20), dp(16));
        }

        @Override
        protected void onMeasure(int wide, int tall) {
            int width = MeasureSpec.getSize(wide), inner = width - getPaddingLeft() - getPaddingRight();
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
            int right = mMiddle.getMeasuredWidth() + dp(8) + mRight.getMeasuredWidth();
            mStacked = mLeft.getVisibility() == VISIBLE && mLeft.getMeasuredWidth() + dp(8) + right > inner;
            setMeasuredDimension(width, getPaddingTop() + (mStacked ? mLeft.getMeasuredHeight() + dp(8) : 0)
                    + Math.max(mMiddle.getMeasuredHeight(), mRight.getMeasuredHeight()) + getPaddingBottom());
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int y = getPaddingTop() + (mStacked ? mLeft.getMeasuredHeight() + dp(8) : 0);
            if (mLeft.getVisibility() == VISIBLE) place(mLeft, getPaddingLeft(), getPaddingTop());
            int x = getWidth() - getPaddingRight() - mRight.getMeasuredWidth();
            place(mRight, x, y);
            place(mMiddle, x - dp(8) - mMiddle.getMeasuredWidth(), y);
        }

        private void place(@NonNull View v, int x, int y) {
            int left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - x - v.getMeasuredWidth() : x;
            v.layout(left, y, left + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }
    }
}
