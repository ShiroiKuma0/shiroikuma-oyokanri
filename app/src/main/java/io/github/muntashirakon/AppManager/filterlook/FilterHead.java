// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.content.ClipData;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.SideClip;
import io.github.muntashirakon.widget.FlowLayout;

/**
 * Fork (白い熊, 2026-12-15): the filter look of the black-yellow skill, “Filters — one look for every
 * list that is narrowed”, as one view that every screen of the app puts above its list. From the
 * top:
 *
 * <ol>
 * <li>The search field, always visible: the field itself (this view's own, or one the screen hands
 * over, such as the main list's {@code AdvancedSearchView}), the count “<b>187</b> / 412”, a ✕
 * beside it that clears every filter (only while something is on), the screen's kept icons and
 * the ⋮.</li>
 * <li>The share bar, where the items fall into exclusive states ({@link ShareBarView}).</li>
 * <li>The filter row: 族 at the left where the screen lists apps, only what is on as tokens with ✕
 * (the pinned filters as thin chips while nothing is on), and the fold button with the number of
 * things that are on.</li>
 * <li>The fold-under, in place under the row — never a sheet or dialog: one line per group (“State”
 * first, “Sort by” last), two sizes switched by “All” / “Less” in its foot, “Clear”. It stays open
 * until folded, also across restarts ({@link FilterLookPrefs}), and scrolls away with the list and
 * comes back when the list is scrolled up.</li>
 * </ol>
 *
 * <p>Chips are dragged: carried within their group to reorder, up into the row to pin, back down to
 * unpin; group lines by their heading. Held and let go, a chip says what it does. Filtering is
 * live — there is no “Apply”.
 *
 * <p>The screen owns the state and answers {@link Listener}; after each change it hands a fresh
 * {@link FilterModel} to {@link #setModel}.
 */
public final class FilterHead extends LinearLayout {

    public interface Listener {
        /** The own field's text changed (debounced). Not called for a field the screen handed over. */
        default void onQuery(@NonNull String text) {
        }

        /** The ✕ beside the count: every filter off, the search text emptied. */
        void onClearAll();

        /** A state was chosen on the bar or in the fold-under; null is “All”. */
        default void onState(@Nullable String stateId) {
        }

        default void onSister(boolean on) {
        }

        /** A chip in the fold-under (or a pinned chip in the row) was tapped. */
        default void onChip(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        }

        /** A token's ✕: switch that one off (for a sort: back to the default order). */
        default void onTokenRemoved(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        }

        /**
         * A token in the row was tapped (not its ✕). Return true when the screen flipped it to its
         * counterpart (白い熊, 2026-12-15: Frozen ↔ Unfrozen, ∈ ↔ ∉); false opens the fold-under.
         */
        default boolean onTokenTapped(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
            return false;
        }

        /** A chip was held and let go. Return true to show something of the screen's own instead. */
        default boolean onChipHeld(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
            return false;
        }
    }

    /** The id of the synthesized “State” group, as pins and the group order name it. */
    public static final String GROUP_STATE = "state";
    /** The id of the “All” chip of the State group. */
    public static final String CHIP_ALL = "all";

    @NonNull
    private final String mScreen;
    @Nullable
    private Listener mListener;
    @Nullable
    private FilterModel mModel;

    private final LinearLayout mSearchRow;
    private final LinearLayout mFieldSlot;
    private final TextView mCount;
    private final ImageView mClearAll;
    private final LinearLayout mEndIcons;
    private final ImageView mMore;
    @Nullable
    private EditText mOwnField;
    @Nullable
    private ImageView mOwnFieldClear;
    private final ShareBarView mBar;
    private final LinearLayout mRow;
    private final TextView mSister;
    private final HorizontalScrollView mTokenScroll;
    private final LinearLayout mTokens;
    private final FrameLayout mFold;
    private final ImageView mFoldChevron;
    private final TextView mBadge;
    private final LinearLayout mPanel;
    private final LinearLayout mLines;
    private final LinearLayout mFoot;
    private final TextView mSizePill;
    private final TextView mHelp;
    private final TextView mClearPill;

    private boolean mBarShown = true;
    private boolean mFoldShown = true;
    private boolean mOpen;
    private boolean mWide;
    /** The open fold-under is out of sight because the list was scrolled down. */
    private boolean mScrolledAway;
    private final Map<String, HorizontalScrollView> mLineScrollers = new HashMap<>();
    private final Map<String, ViewGroup> mLineChips = new HashMap<>();
    private boolean mScrollToChosen;
    private final Runnable mQueryRunnable = () -> {
        if (mListener != null && mOwnField != null) mListener.onQuery(mOwnField.getText().toString());
    };

    public FilterHead(@NonNull Context context, @NonNull String screenKey) {
        super(context);
        mScreen = screenKey;
        setOrientation(VERTICAL);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null);
        int side = dp(10);
        setPadding(side, dp(4), side, dp(2));
        mOpen = FilterLookPrefs.isOpen(context, screenKey);
        mWide = FilterLookPrefs.isWide(context, screenKey);

        // 1. The search field.
        mSearchRow = new LinearLayout(context);
        mSearchRow.setOrientation(HORIZONTAL);
        mSearchRow.setGravity(Gravity.CENTER_VERTICAL);
        mFieldSlot = new LinearLayout(context);
        mFieldSlot.setOrientation(HORIZONTAL);
        mFieldSlot.setGravity(Gravity.CENTER_VERTICAL);
        mSearchRow.addView(mFieldSlot, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        mCount = new TextView(context);
        mCount.setSingleLine(true);
        mCount.setPadding(dp(6), 0, dp(2), 0);
        mSearchRow.addView(mCount, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        mClearAll = iconButton(R.drawable.ic_close_24dp, R.string.fl_clear_every_filter, 26);
        mClearAll.setOnClickListener(v -> {
            if (mListener != null) mListener.onClearAll();
        });
        mSearchRow.addView(mClearAll);
        mEndIcons = new LinearLayout(context);
        mEndIcons.setOrientation(HORIZONTAL);
        mEndIcons.setGravity(Gravity.CENTER_VERTICAL);
        mSearchRow.addView(mEndIcons, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        mMore = iconButton(R.drawable.ic_fl_more_vert, R.string.fl_more_actions, 34);
        mMore.setVisibility(GONE);
        mSearchRow.addView(mMore);
        addView(mSearchRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. The share bar.
        mBar = new ShareBarView(context);
        mBar.setListener(id -> {
            if (mListener != null) mListener.onState(id);
        });
        LayoutParams barLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(2);
        addView(mBar, barLp);

        // 3. The filter row.
        mRow = new LinearLayout(context);
        mRow.setOrientation(HORIZONTAL);
        mRow.setGravity(Gravity.CENTER_VERTICAL);
        mSister = new TextView(context);
        mSister.setText("族");
        mSister.setGravity(Gravity.CENTER);
        mSister.setContentDescription(context.getString(R.string.fl_sister_apps));
        mSister.setOnClickListener(v -> {
            if (mListener != null && mModel != null) mListener.onSister(!mModel.sisterOn);
        });
        mSister.setOnLongClickListener(v -> {
            explain(context.getString(R.string.fl_sister_apps), context.getString(R.string.fl_sister_help));
            return true;
        });
        mRow.addView(mSister);
        mTokenScroll = SideClip.of(new HorizontalScrollView(context));
        mTokenScroll.setHorizontalScrollBarEnabled(false);
        mTokenScroll.setFillViewport(false);
        mTokens = new LinearLayout(context);
        mTokens.setOrientation(HORIZONTAL);
        mTokens.setGravity(Gravity.CENTER_VERTICAL);
        mTokenScroll.addView(mTokens, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutParams tsLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tsLp.leftMargin = dp(2);
        tsLp.rightMargin = dp(2);
        mRow.addView(mTokenScroll, tsLp);
        mFold = new FrameLayout(context);
        mFoldChevron = new ImageView(context);
        mFoldChevron.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mFold.addView(mFoldChevron);
        mBadge = new TextView(context);
        mBadge.setGravity(Gravity.CENTER);
        mBadge.setTypeface(Typeface.DEFAULT_BOLD);
        mFold.addView(mBadge);
        mFold.setOnClickListener(v -> setOpen(!mOpen));
        mFold.setContentDescription(context.getString(R.string.fl_fold_button));
        mFold.setOnLongClickListener(v -> {
            explain(context.getString(R.string.fl_fold_button), context.getString(R.string.fl_fold_help));
            return true;
        });
        mRow.addView(mFold);
        LayoutParams rowLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addView(mRow, rowLp);

        // 4. The fold-under.
        mPanel = new LinearLayout(context);
        mPanel.setOrientation(VERTICAL);
        mLines = new LinearLayout(context);
        mLines.setOrientation(VERTICAL);
        mPanel.addView(mLines, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mFoot = new LinearLayout(context);
        mFoot.setOrientation(HORIZONTAL);
        mFoot.setGravity(Gravity.CENTER_VERTICAL);
        mSizePill = new TextView(context);
        mSizePill.setOnClickListener(v -> {
            mWide = !mWide;
            FilterLookPrefs.setWide(getContext(), mScreen, mWide);
            render();
        });
        mFoot.addView(mSizePill);
        mHelp = new TextView(context);
        mHelp.setText(R.string.fl_help_line);
        mHelp.setPadding(dp(8), 0, dp(8), 0);
        mFoot.addView(mHelp, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mClearPill = new TextView(context);
        mClearPill.setText(R.string.fl_clear);
        mClearPill.setOnClickListener(v -> {
            if (mListener != null) mListener.onClearAll();
        });
        mFoot.addView(mClearPill);
        LayoutParams footLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(4);
        mPanel.addView(mFoot, footLp);
        LayoutParams panelLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.topMargin = dp(2);
        panelLp.bottomMargin = dp(2);
        addView(mPanel, panelLp);

        setOnDragListener(this::onDrag);
        render();
    }

    // ---------------------------------------------------------------- set-up by the screen

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    /**
     * Fork (2026-12-31): no field — the file dialog has one of its own elsewhere. The count and its ✕
     * stand at the left of the filter row.
     */
    public void setCountInRow() {
        mSearchRow.removeView(mCount);
        mSearchRow.removeView(mClearAll);
        mSearchRow.setVisibility(GONE);
        mRow.addView(mCount, 0);
        mRow.addView(mClearAll, 1);
    }

    /** Fork (2026-12-31): a screen with a search and 族 only has nothing to fold. */
    public void setFoldShown(boolean shown) {
        mFoldShown = shown;
        render();
    }

    /** Fork (2026-12-31): the share bar steps aside where there is little room. */
    public void setBarShown(boolean shown) {
        if (mBarShown == shown) return;
        mBarShown = shown;
        mBar.setVisibility(mModel == null || mModel.states.isEmpty() || !shown ? GONE : VISIBLE);
    }

    /**
     * Put the screen's own search view into the field (the main list's {@code AdvancedSearchView},
     * with its search-type button). Its own ✕ stays: that empties the text only.
     */
    public void setField(@NonNull View field) {
        mFieldSlot.removeAllViews();
        mOwnField = null;
        if (field.getParent() instanceof ViewGroup) ((ViewGroup) field.getParent()).removeView(field);
        mFieldSlot.addView(field, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    /** A field of this view's own: magnifier, text, and the ✕ that empties the text. */
    @NonNull
    public EditText useOwnField(@StringRes int hint) {
        Context c = getContext();
        mFieldSlot.removeAllViews();
        ImageView mag = new ImageView(c);
        mag.setImageResource(R.drawable.ic_fl_search);
        mag.setImageTintList(android.content.res.ColorStateList.valueOf(FilterStyle.color(c, FilterStyle.FIELD_HINT)));
        mFieldSlot.addView(mag, new LayoutParams(dp(20), dp(20)));
        EditText et = new EditText(c);
        et.setBackground(null);
        et.setSingleLine(true);
        et.setHint(hint);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setPadding(dp(8), 0, dp(4), 0);
        et.setTextColor(FilterStyle.color(c, FilterStyle.FIELD_TEXT));
        et.setHintTextColor(FilterStyle.color(c, FilterStyle.FIELD_HINT));
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (mOwnFieldClear != null) mOwnFieldClear.setVisibility(s.length() > 0 ? VISIBLE : GONE);
                removeCallbacks(mQueryRunnable);
                postDelayed(mQueryRunnable, 250);
            }
        });
        mFieldSlot.addView(et, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView clear = iconButton(R.drawable.ic_close_24dp, R.string.fl_clear_text, 26);
        clear.setColorFilter(FilterStyle.color(c, FilterStyle.FIELD_TEXT));
        clear.setVisibility(GONE);
        clear.setOnClickListener(v -> et.setText(""));
        mFieldSlot.addView(clear);
        mOwnField = et;
        mOwnFieldClear = clear;
        mFieldSlot.setPadding(dp(10), 0, 0, 0);
        return et;
    }

    /** The own field's text, set from the screen (a restored query); does not call back at once. */
    public void setQueryText(@Nullable String text) {
        if (mOwnField == null) return;
        String now = mOwnField.getText().toString();
        String next = text == null ? "" : text;
        if (!now.equals(next)) {
            mOwnField.setText(next);
            mOwnField.setSelection(next.length());
        }
    }

    @Nullable
    public EditText getOwnField() {
        return mOwnField;
    }

    /** One of the screen's kept icons, at the right of the field before the ⋮. */
    @NonNull
    public ImageView addEndIcon(@DrawableRes int icon, @NonNull CharSequence description,
                                @NonNull View.OnClickListener onClick) {
        ImageView b = iconButton(icon, 0, 34);
        b.setContentDescription(description);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) b.setTooltipText(description);
        b.setColorFilter(FilterStyle.color(getContext(), FilterStyle.FIELD_TEXT));
        b.setOnClickListener(onClick);
        mEndIcons.addView(b);
        return b;
    }

    /** A view of the screen's own at the right of the field (the monitor's gauge). */
    public void addEndView(@NonNull View view) {
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        mEndIcons.addView(view);
    }

    /** The ⋮ for the screen's other actions; null hides it. */
    @NonNull
    public View setOverflow(@Nullable View.OnClickListener onClick) {
        mMore.setVisibility(onClick != null ? VISIBLE : GONE);
        mMore.setOnClickListener(onClick);
        return mMore;
    }

    @NonNull
    public View getOverflowButton() {
        return mMore;
    }

    /**
     * Let the open fold-under scroll away with the list and come back when it is scrolled up.
     */
    public void attachScrolling(@NonNull RecyclerView list) {
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private int mAcc;

            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0) {
                    mAcc = Math.max(0, mAcc) + dy;
                    if (mAcc > dp(24)) setScrolledAway(true);
                } else if (dy < 0) {
                    mAcc = Math.min(0, mAcc) + dy;
                    if (mAcc < -dp(12) || !rv.canScrollVertically(-1)) setScrolledAway(false);
                }
            }
        });
    }

    /** The same for a {@code ListView} / {@code GridView}. */
    public void attachScrolling(@NonNull AbsListView list) {
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            private int mLastFirst = -1;

            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (mLastFirst >= 0) {
                    if (first > mLastFirst) setScrolledAway(true);
                    else if (first < mLastFirst || first == 0) setScrolledAway(false);
                }
                mLastFirst = first;
            }
        });
    }

    /** The same for any other scrolling view (a {@code NestedScrollView}, a {@code ScrollView}). */
    public void attachScrolling(@NonNull View scroller) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        scroller.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (y > oy + dp(4) && y > dp(24)) setScrolledAway(true);
            else if (y < oy - dp(4) || y == 0) setScrolledAway(false);
        });
    }

    private void setScrolledAway(boolean away) {
        if (mScrolledAway == away) return;
        mScrolledAway = away;
        mPanel.setVisibility(mOpen && !mScrolledAway ? VISIBLE : GONE);
    }

    public void setModel(@NonNull FilterModel model) {
        mModel = model;
        render();
    }

    public boolean isOpen() {
        return mOpen;
    }

    public void setOpen(boolean open) {
        mOpen = open;
        mScrolledAway = false;
        FilterLookPrefs.setOpen(getContext(), mScreen, open);
        if (open) mScrollToChosen = true;
        render();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        // A colour or measure changed on the UI page shows when the screen comes back.
        if (visibility == VISIBLE) render();
    }

    // ---------------------------------------------------------------- drawing

    private int dp(float v) {
        return FilterStyle.dp(getContext(), v);
    }

    @NonNull
    private ImageView iconButton(@DrawableRes int icon, @StringRes int desc, int sizeDp) {
        Context c = getContext();
        ImageView b = new ImageView(c);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int p = dp(sizeDp >= 30 ? 6 : 4);
        b.setPadding(p, p, p, p);
        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        }
        if (desc != 0) {
            b.setContentDescription(c.getString(desc));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) b.setTooltipText(c.getString(desc));
        }
        b.setLayoutParams(new LayoutParams(dp(sizeDp), dp(sizeDp)));
        return b;
    }

    private void render() {
        Context c = getContext();
        FilterModel m = mModel != null ? mModel : new FilterModel();
        float frameOff = FilterStyle.px(c, FilterStyle.FRAME_OFF);
        float glow = FilterStyle.px(c, FilterStyle.GLOW);

        // 1. The field.
        float fieldH = FilterStyle.px(c, FilterStyle.FIELD_HEIGHT);
        ViewGroup.LayoutParams srLp = mSearchRow.getLayoutParams();
        srLp.height = Math.round(fieldH);
        mSearchRow.setLayoutParams(srLp);
        mSearchRow.setBackground(new GlowFrame(FilterStyle.color(c, FilterStyle.FIELD_FRAME),
                FilterStyle.px(c, FilterStyle.FIELD_FRAME_W), -1, 0, 0, 0, null, false));
        mSearchRow.setPadding(dp(4), 0, dp(4), 0);
        if (mOwnField != null) {
            mOwnField.setTextColor(FilterStyle.color(c, FilterStyle.FIELD_TEXT));
            mOwnField.setHintTextColor(FilterStyle.color(c, FilterStyle.FIELD_HINT));
        }
        if (m.found >= 0) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            sb.append(String.valueOf(m.found));
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(FilterStyle.color(c, FilterStyle.COUNT_FOUND)), 0, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (m.total >= 0) {
                int from = sb.length();
                sb.append(" / ").append(String.valueOf(m.total));
                sb.setSpan(new ForegroundColorSpan(FilterStyle.color(c, FilterStyle.COUNT_TOTAL)), from, sb.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            mCount.setText(sb);
            mCount.setVisibility(VISIBLE);
        } else {
            mCount.setVisibility(GONE);
        }
        mCount.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT) * 1.05f);
        int on = m.onCount();
        mClearAll.setVisibility(on > 0 || m.queryOn ? VISIBLE : GONE);
        mClearAll.setColorFilter(FilterStyle.color(c, FilterStyle.CLEAR_ALL));
        mMore.setColorFilter(FilterStyle.color(c, FilterStyle.FIELD_TEXT));

        // 2. The share bar.
        mBar.setVisibility(m.states.isEmpty() || !mBarShown ? GONE : VISIBLE);
        mBar.setStates(m.states, m.chosenState);

        // 3. The row.
        int round = Math.round(FilterStyle.px(c, FilterStyle.ROUND_BUTTON) + 2 * glow);
        int base = FilterStyle.color(c, FilterStyle.BASE);
        mSister.setVisibility(m.sisterShown ? VISIBLE : GONE);
        mSister.setLayoutParams(new LayoutParams(round, round));
        mSister.setTextColor(base);
        mSister.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT) * 1.15f);
        mSister.setTypeface(Typeface.DEFAULT, m.sisterOn ? Typeface.BOLD : Typeface.NORMAL);
        mSister.setBackground(frame(base, m.sisterOn, -1));
        mSister.setSelected(m.sisterOn);
        renderTokens(m);
        mFold.setLayoutParams(new LayoutParams(round, round));
        mFoldChevron.setImageResource(mOpen ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        mFoldChevron.setColorFilter(base);
        mFoldChevron.setLayoutParams(new FrameLayout.LayoutParams(round, round));
        mFoldChevron.setBackground(frame(base, mOpen, -1));
        int badge = Math.round(FilterStyle.px(c, FilterStyle.BADGE));
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(Math.max(badge, ViewGroup.LayoutParams.WRAP_CONTENT),
                badge, Gravity.TOP | Gravity.END);
        bLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        mBadge.setMinWidth(badge);
        mBadge.setLayoutParams(bLp);
        mBadge.setPadding(dp(3), 0, dp(3), 0);
        mBadge.setText(String.valueOf(on));
        mBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, badge * 0.62f);
        mBadge.setTextColor(FilterStyle.color(c, FilterStyle.BADGE_TEXT));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(badge / 2f);
        bg.setColor(FilterStyle.color(c, FilterStyle.BADGE_GROUND));
        mBadge.setBackground(bg);
        mBadge.setVisibility(on > 0 ? VISIBLE : GONE);

        // 4. The fold-under.
        mFold.setVisibility(mFoldShown ? VISIBLE : GONE);
        mPanel.setVisibility(mFoldShown && mOpen && !mScrolledAway ? VISIBLE : GONE);
        float panelW = FilterStyle.px(c, FilterStyle.PANEL_FRAME_W);
        mPanel.setBackground(new GlowFrame(FilterStyle.color(c, FilterStyle.PANEL_FRAME), panelW,
                FilterStyle.px(c, FilterStyle.PANEL_RADIUS), 0, 0, 0,
                FilterStyle.color(c, FilterStyle.PANEL_GROUND), false));
        int pp = dp(8);
        mPanel.setPadding(pp, pp, pp, dp(6));
        if (mOpen) renderLines(m);
        mSizePill.setText(mWide ? c.getString(R.string.fl_less) : c.getString(R.string.fl_all_size));
        Pills.plain(mSizePill, false);
        Drawable chev = ContextCompat.getDrawable(c, mWide ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        if (chev != null) {
            chev = chev.mutate();
            chev.setTint(Pills.textFor(c, base));
            int s = dp(16);
            chev.setBounds(0, 0, s, s);
            mSizePill.setCompoundDrawablesRelative(chev, null, null, null);
        }
        mHelp.setTextColor(FilterStyle.color(c, FilterStyle.HELP));
        mHelp.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT) * 0.85f);
        Pills.plain(mClearPill, false);
        Drawable x = ContextCompat.getDrawable(c, R.drawable.ic_close_24dp);
        if (x != null) {
            x = x.mutate();
            x.setTint(Pills.textFor(c, base));
            int s = dp(14);
            x.setBounds(0, 0, s, s);
            mClearPill.setCompoundDrawablesRelative(x, null, null, null);
            mClearPill.setCompoundDrawablePadding(dp(4));
        }
    }

    /** A chip's frame: thin when off; thick, in its colour, glowing when on. */
    @NonNull
    private GlowFrame frame(@ColorInt int ink, boolean on, float radius) {
        Context c = getContext();
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        float width = FilterStyle.px(c, on ? FilterStyle.FRAME_ON : FilterStyle.FRAME_OFF);
        return new GlowFrame(ink, width, radius, glow + (FilterStyle.px(c, FilterStyle.FRAME_ON) - width) / 2f,
                on ? glow : 0, FilterStyle.glowOf(c, ink), null, false);
    }

    /**
     * A chip: an icon, the label, a count where there is one. The background is the frame; the
     * padding leaves the glow its room, so lighting a chip never moves its neighbours.
     */
    @NonNull
    private TextView chip(@NonNull CharSequence label, @DrawableRes int icon, @ColorInt int ink, int count,
                          boolean on) {
        Context c = getContext();
        TextView t = new TextView(c);
        SpannableStringBuilder sb = new SpannableStringBuilder(label);
        if (count >= 0) {
            int from = sb.length();
            sb.append("  │ ").append(String.valueOf(count));
            sb.setSpan(new ForegroundColorSpan(ink), from, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), from + 4, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(sb);
        t.setSingleLine(true);
        t.setTextColor(ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT));
        t.setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        setIcon(t, icon, ink);
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        int pad = Math.round(glow + FilterStyle.px(c, FilterStyle.FRAME_ON));
        t.setPadding(pad + dp(8), 0, pad + dp(10), 0);
        t.setBackground(frame(ink, on, -1));
        t.setHeight(Math.round(FilterStyle.px(c, FilterStyle.CHIP_HEIGHT) + 2 * glow));
        t.setSelected(on);
        return t;
    }

    private void setIcon(@NonNull TextView t, @DrawableRes int icon, @ColorInt int ink) {
        if (icon == 0) return;
        Drawable d = ContextCompat.getDrawable(getContext(), icon);
        if (d == null) return;
        d = d.mutate();
        d.setTint(ink);
        int s = Math.round(t.getTextSize() * 1.15f);
        d.setBounds(0, 0, s, s);
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(dp(5));
    }

    /** One token of the row: icon and label, bold, in a thick frame of its colour, and a ✕. */
    @NonNull
    private View token(@NonNull CharSequence label, @DrawableRes int icon, @ColorInt int ink,
                       @NonNull Runnable onRemove, @NonNull Runnable onHeld) {
        return token(label, icon, ink, onRemove, onHeld, null);
    }

    @NonNull
    private View token(@NonNull CharSequence label, @DrawableRes int icon, @ColorInt int ink,
                       @NonNull Runnable onRemove, @NonNull Runnable onHeld, @Nullable Runnable onTap) {
        Context c = getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        int pad = Math.round(glow + FilterStyle.px(c, FilterStyle.FRAME_ON));
        box.setPadding(pad + dp(8), 0, pad + dp(2), 0);
        box.setBackground(frame(ink, true, -1));
        box.setMinimumHeight(Math.round(FilterStyle.px(c, FilterStyle.CHIP_HEIGHT) + 2 * glow));
        TextView t = new TextView(c);
        t.setText(label);
        t.setSingleLine(true);
        t.setTextColor(ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        setIcon(t, icon, ink);
        box.addView(t);
        ImageView x = new ImageView(c);
        x.setImageResource(R.drawable.ic_close_24dp);
        x.setColorFilter(ink);
        int xs = Math.round(t.getTextSize() * 1.6f);
        x.setPadding(dp(4), dp(4), dp(4), dp(4));
        x.setContentDescription(c.getString(R.string.fl_switch_off, label));
        x.setOnClickListener(v -> onRemove.run());
        box.addView(x, new LayoutParams(xs, xs));
        box.setOnClickListener(v -> {
            if (onTap != null) onTap.run();
            else setOpen(true);
        });
        box.setOnLongClickListener(v -> {
            onHeld.run();
            return true;
        });
        box.setLayoutParams(rowItemLp());
        return box;
    }

    @NonNull
    private LayoutParams rowItemLp() {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(1);
        return lp;
    }

    @NonNull
    private List<String> pins(@NonNull FilterModel m) {
        List<String> p = FilterLookPrefs.pins(getContext(), mScreen);
        return p != null ? p : new ArrayList<>(m.defaultPins);
    }

    private void renderTokens(@NonNull FilterModel m) {
        Context c = getContext();
        mTokens.removeAllViews();
        // The chosen state first (never “All”), then the switches that are on, then a sort order
        // that is not the default.
        FilterModel.State st = m.state(m.chosenState);
        if (st != null) {
            mTokens.addView(token(st.label, st.icon, st.color, () -> {
                if (mListener != null) mListener.onState(null);
            }, () -> explain(st.label, c.getString(R.string.fl_state_help, st.label))));
        }
        FilterModel.Group sortGroup = null;
        for (FilterModel.Group g : orderedGroups(m)) {
            if (g.sort) {
                sortGroup = g;
                continue;
            }
            if (g.actions) continue;
            for (FilterModel.Chip ch : orderedChips(g)) {
                if (ch.on == FilterModel.Chip.OFF || ch.action) continue;
                mTokens.addView(token(ch.tokenLabel != null ? ch.tokenLabel : ch.label, ch.icon, ch.color, () -> {
                    if (mListener != null) mListener.onTokenRemoved(g, ch);
                }, () -> held(g, ch), () -> {
                    if (mListener == null || !mListener.onTokenTapped(g, ch)) setOpen(true);
                }));
            }
        }
        if (sortGroup != null && sortGroup.sortIsOn()) {
            FilterModel.Chip ch = sortGroup.chosen();
            final FilterModel.Group sg = sortGroup;
            if (ch != null) {
                mTokens.addView(token(ch.tokenLabel != null ? ch.tokenLabel : ch.label, ch.icon, ch.color, () -> {
                    if (mListener != null) mListener.onTokenRemoved(sg, ch);
                }, () -> held(sg, ch)));
            }
        }
        if (mTokens.getChildCount() > 0) return;
        // Nothing is on: the pinned filters, as thin chips; a tap switches one on.
        for (String pin : pins(m)) {
            int cut = pin.indexOf(FilterLookPrefs.PIN_SEP);
            if (cut <= 0) continue;
            String gid = pin.substring(0, cut);
            String cid = pin.substring(cut + 1);
            View v = null;
            if (GROUP_STATE.equals(gid)) {
                FilterModel.State s = m.state(cid);
                if (s == null) continue;
                TextView t = chip(s.label, s.icon, s.color, -1, false);
                t.setOnClickListener(x -> {
                    if (mListener != null) mListener.onState(s.id);
                });
                v = t;
            } else {
                FilterModel.Group g = m.group(gid);
                if (g == null) continue;
                FilterModel.Chip ch = null;
                for (FilterModel.Chip k : g.chips) if (k.id.equals(cid)) ch = k;
                if (ch == null) continue;
                final FilterModel.Chip fch = ch;
                TextView t = chip(ch.chipLabel != null ? ch.chipLabel : ch.label, ch.icon, ch.color, -1,
                        ch.on != FilterModel.Chip.OFF);
                t.setOnClickListener(x -> {
                    if (mListener != null) mListener.onChip(g, fch);
                });
                v = t;
            }
            v.setTag(R.id.fl_tag_pin, pin);
            v.setOnLongClickListener(this::startPinDrag);
            v.setLayoutParams(rowItemLp());
            mTokens.addView(v);
        }
        if (mTokens.getChildCount() == 0) {
            TextView none = new TextView(c);
            none.setText(R.string.fl_nothing_on);
            none.setTextColor(FilterStyle.color(c, FilterStyle.HELP));
            none.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT) * 0.9f);
            none.setPadding(dp(8), dp(8), dp(8), dp(8));
            mTokens.addView(none);
        }
    }

    /** The groups in the order 白い熊 dragged them into; “Sort by” always last. */
    @NonNull
    private List<FilterModel.Group> orderedGroups(@NonNull FilterModel m) {
        List<String> order = FilterLookPrefs.groupOrder(getContext(), mScreen);
        List<FilterModel.Group> out = new ArrayList<>();
        List<FilterModel.Group> sorts = new ArrayList<>();
        for (String id : order) {
            FilterModel.Group g = m.group(id);
            if (g != null && !g.sort && !out.contains(g)) out.add(g);
        }
        for (FilterModel.Group g : m.groups) {
            if (g.sort) sorts.add(g);
            else if (!out.contains(g)) out.add(g);
        }
        out.addAll(sorts);
        return out;
    }

    @NonNull
    private List<FilterModel.Chip> orderedChips(@NonNull FilterModel.Group g) {
        List<String> order = FilterLookPrefs.chipOrder(getContext(), mScreen, g.id);
        List<FilterModel.Chip> out = new ArrayList<>();
        for (String id : order) {
            for (FilterModel.Chip ch : g.chips) {
                if (ch.id.equals(id) && ch.movable && !out.contains(ch)) out.add(ch);
            }
        }
        // Fixed chips keep their place in front; new chips join at the end.
        List<FilterModel.Chip> fixed = new ArrayList<>();
        for (FilterModel.Chip ch : g.chips) if (!ch.movable) fixed.add(ch);
        for (FilterModel.Chip ch : g.chips) if (ch.movable && !out.contains(ch)) out.add(ch);
        out.addAll(0, fixed);
        return out;
    }

    private void renderLines(@NonNull FilterModel m) {
        Context c = getContext();
        Map<String, Integer> scrolls = new HashMap<>();
        for (Map.Entry<String, HorizontalScrollView> e : mLineScrollers.entrySet()) {
            scrolls.put(e.getKey(), e.getValue().getScrollX());
        }
        mLines.removeAllViews();
        mLineScrollers.clear();
        mLineChips.clear();
        if (!m.states.isEmpty()) {
            int base = m.allColor != 0 ? m.allColor : FilterStyle.color(c, FilterStyle.BASE);
            List<View> chips = new ArrayList<>();
            TextView all = chip(c.getString(R.string.fl_all), R.drawable.ic_fl_all, base, m.statesTotal(),
                    m.chosenState == null);
            all.setOnClickListener(v -> {
                if (mListener != null) mListener.onState(null);
            });
            all.setOnLongClickListener(v -> {
                explain(c.getString(R.string.fl_all), c.getString(R.string.fl_all_help));
                return true;
            });
            chips.add(all);
            List<String> order = FilterLookPrefs.chipOrder(c, mScreen, GROUP_STATE);
            List<FilterModel.State> states = new ArrayList<>();
            for (String id : order) {
                FilterModel.State s = m.state(id);
                if (s != null && !states.contains(s)) states.add(s);
            }
            for (FilterModel.State s : m.states) if (!states.contains(s)) states.add(s);
            for (FilterModel.State s : states) {
                TextView t = chip(s.label, s.icon, s.color, s.count, s.id.equals(m.chosenState));
                t.setOnClickListener(v -> {
                    if (mListener != null) mListener.onState(s.id.equals(m.chosenState) ? null : s.id);
                });
                t.setTag(R.id.fl_tag_chip, s.id);
                t.setOnLongClickListener(v -> startChipDrag(v, GROUP_STATE, s.id, true));
                chips.add(t);
            }
            addLine(GROUP_STATE, m.stateLabel != null ? m.stateLabel : c.getString(R.string.fl_group_state),
                    m.stateIcon != 0 ? m.stateIcon : R.drawable.ic_fl_layers, base, chips, false,
                    scrolls);
        }
        for (FilterModel.Group g : orderedGroups(m)) {
            List<View> chips = new ArrayList<>();
            for (FilterModel.Chip ch : orderedChips(g)) {
                TextView t = chip(ch.chipLabel != null ? ch.chipLabel : ch.label, ch.icon, ch.color, ch.count,
                        ch.on != FilterModel.Chip.OFF);
                t.setOnClickListener(v -> {
                    if (mListener != null) mListener.onChip(g, ch);
                });
                t.setTag(R.id.fl_tag_chip, ch.id);
                t.setOnLongClickListener(v -> ch.movable || ch.pinnable
                        ? startChipDrag(v, g.id, ch.id, ch.pinnable)
                        : heldAndTrue(g, ch));
                chips.add(t);
            }
            addLine(g.id, g.label, g.icon, g.color, chips, !g.sort, scrolls);
        }
        if (mScrollToChosen) {
            mScrollToChosen = false;
            post(() -> {
                for (Map.Entry<String, ViewGroup> e : mLineChips.entrySet()) {
                    HorizontalScrollView hs = mLineScrollers.get(e.getKey());
                    if (hs == null) continue;
                    ViewGroup row = e.getValue();
                    for (int i = 0; i < row.getChildCount(); i++) {
                        View v = row.getChildAt(i);
                        if (v.isSelected()) {
                            hs.smoothScrollTo(Math.max(0, v.getLeft() - dp(24)), 0);
                            break;
                        }
                    }
                }
            });
        }
    }

    private boolean heldAndTrue(@NonNull FilterModel.Group g, @NonNull FilterModel.Chip ch) {
        held(g, ch);
        return true;
    }

    private void addLine(@NonNull String id, @NonNull CharSequence label, @DrawableRes int icon, @ColorInt int ink,
                         @NonNull List<View> chips, boolean movable, @NonNull Map<String, Integer> scrolls) {
        Context c = getContext();
        TextView head = new TextView(c);
        head.setText(label);
        head.setTextColor(ink);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setTextSize(TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT));
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMaxLines(2);
        setIcon(head, icon, ink);
        head.setTag(R.id.fl_tag_group, id);
        if (movable) {
            head.setOnLongClickListener(v -> startLineDrag(v, id));
        } else {
            head.setOnLongClickListener(v -> {
                explain(label, c.getString(R.string.fl_group_fixed_help, label));
                return true;
            });
        }
        LinearLayout line = new LinearLayout(c);
        line.setTag(R.id.fl_tag_group, id);
        ViewGroup chipBox;
        if (mWide) {
            line.setOrientation(VERTICAL);
            line.addView(head, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            FlowLayout flow = new FlowLayout(c);
            flow.setChildSpacing(dp(2));
            flow.setRowSpacing(0);
            chipBox = flow;
            for (View v : chips) flow.addView(v);
            line.addView(flow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            line.setOrientation(HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(head, new LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));
            HorizontalScrollView hs = SideClip.of(new HorizontalScrollView(c));
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout box = new LinearLayout(c);
            box.setOrientation(HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            for (View v : chips) {
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(1);
                box.addView(v, lp);
            }
            hs.addView(box);
            chipBox = box;
            line.addView(hs, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            mLineScrollers.put(id, hs);
            Integer sx = scrolls.get(id);
            if (sx != null && sx > 0) hs.post(() -> hs.scrollTo(sx, 0));
        }
        mLineChips.put(id, chipBox);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(mWide ? 4 : 0);
        mLines.addView(line, lp);
    }

    // ---------------------------------------------------------------- held: what it does

    private void held(@NonNull FilterModel.Group g, @NonNull FilterModel.Chip ch) {
        if (mListener != null && mListener.onChipHeld(g, ch)) return;
        Context c = getContext();
        CharSequence what = ch.help != null ? ch.help
                : g.sort ? c.getString(R.string.fl_sort_help, ch.label)
                : c.getString(R.string.fl_chip_help, ch.label);
        explain(ch.label, what);
    }

    private void explain(@NonNull CharSequence title, @NonNull CharSequence what) {
        Context c = getContext();
        SpannableStringBuilder sb = new SpannableStringBuilder(what);
        sb.append("\n\n").append(c.getString(R.string.fl_drag_help));
        ForkDialog.present(ForkDialog.builder(c)
                .setTitle(title)
                .setMessage(sb)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.fl_open_ui_page, (d, w) ->
                        c.startActivity(io.github.muntashirakon.AppManager.fonts.UiSettingsActivity.getIntent(c))));
    }

    // ---------------------------------------------------------------- dragging

    private static final int KIND_CHIP = 0, KIND_PIN = 1, KIND_LINE = 2;

    private static final class Drag {
        int kind;
        String group;
        String chip;
        View view;
        boolean pinnable;
        float startX = Float.NaN, startY = Float.NaN;
        boolean moved;
        boolean overRow;
        boolean overPanel;
    }

    @Nullable
    private Drag mDrag;

    private boolean startChipDrag(@NonNull View v, @NonNull String group, @NonNull String chip, boolean pinnable) {
        Drag d = new Drag();
        d.kind = KIND_CHIP;
        d.group = group;
        d.chip = chip;
        d.view = v;
        d.pinnable = pinnable;
        return startDrag(v, d);
    }

    private boolean startPinDrag(@NonNull View v) {
        Object pin = v.getTag(R.id.fl_tag_pin);
        if (!(pin instanceof String)) return false;
        Drag d = new Drag();
        d.kind = KIND_PIN;
        d.chip = (String) pin;
        d.view = v;
        return startDrag(v, d);
    }

    private boolean startLineDrag(@NonNull View head, @NonNull String group) {
        View line = (View) head.getParent();
        Drag d = new Drag();
        d.kind = KIND_LINE;
        d.group = group;
        d.view = line;
        return startDrag(head, d);
    }

    private boolean startDrag(@NonNull View v, @NonNull Drag d) {
        mDrag = d;
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        ClipData data = ClipData.newPlainText("filter", "");
        View.DragShadowBuilder shadow = new View.DragShadowBuilder(v);
        boolean ok;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ok = v.startDragAndDrop(data, shadow, d, 0);
        } else {
            //noinspection deprecation
            ok = v.startDrag(data, shadow, d, 0);
        }
        if (!ok) {
            mDrag = null;
            heldFromDrag(d);
        }
        return true;
    }

    @NonNull
    private Rect rectOf(@NonNull View v) {
        Rect r = new Rect();
        v.getDrawingRect(r);
        offsetDescendantRectToMyCoords(v, r);
        return r;
    }

    private boolean onDrag(View self, DragEvent e) {
        Drag d = mDrag;
        if (d == null || e.getLocalState() != d) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return true;
            case DragEvent.ACTION_DRAG_LOCATION: {
                float x = e.getX(), y = e.getY();
                if (Float.isNaN(d.startX)) {
                    d.startX = x;
                    d.startY = y;
                }
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop() * 2;
                if (!d.moved && Math.hypot(x - d.startX, y - d.startY) > slop) {
                    d.moved = true;
                    d.view.setAlpha(0.35f);
                }
                if (d.moved) track(d, x, y);
                return true;
            }
            case DragEvent.ACTION_DROP:
                if (d.moved) commit(d);
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                d.view.setAlpha(1f);
                mDrag = null;
                if (!d.moved) {
                    heldFromDrag(d);
                } else {
                    render();
                }
                return true;
            default:
                return true;
        }
    }

    private void heldFromDrag(@NonNull Drag d) {
        Context c = getContext();
        FilterModel m = mModel;
        if (m == null) return;
        if (d.kind == KIND_LINE) {
            FilterModel.Group g = m.group(d.group);
            if (g != null) explain(g.label, c.getString(R.string.fl_group_help, g.label));
            return;
        }
        String gid = d.group, cid = d.chip;
        if (d.kind == KIND_PIN) {
            int cut = d.chip.indexOf(FilterLookPrefs.PIN_SEP);
            gid = d.chip.substring(0, cut);
            cid = d.chip.substring(cut + 1);
        }
        if (GROUP_STATE.equals(gid)) {
            FilterModel.State s = m.state(cid);
            if (s != null) explain(s.label, c.getString(R.string.fl_state_help, s.label));
            return;
        }
        FilterModel.Group g = m.group(gid);
        if (g == null) return;
        for (FilterModel.Chip ch : g.chips) {
            if (ch.id.equals(cid)) {
                held(g, ch);
                return;
            }
        }
    }

    private void track(@NonNull Drag d, float x, float y) {
        Rect row = rectOf(mRow);
        Rect panel = mPanel.getVisibility() == VISIBLE ? rectOf(mPanel) : new Rect();
        boolean overRow = row.contains((int) x, (int) y);
        boolean overPanel = panel.contains((int) x, (int) y);
        if (d.kind == KIND_CHIP) {
            setRowDropMark(overRow && d.pinnable);
            d.overRow = overRow && d.pinnable;
            ViewGroup box = mLineChips.get(d.group);
            if (box != null && !overRow) {
                Rect br = rectOf(box);
                // A line one finger high is hard to stay in; take the line's whole height band.
                if (y >= br.top - dp(6) && y <= br.bottom + dp(6)) {
                    moveWithin(box, d.view, x, y, mWide);
                    autoScroll(mLineScrollers.get(d.group), x);
                }
            }
        } else if (d.kind == KIND_PIN) {
            d.overPanel = overPanel || (!overRow && y > row.bottom);
            setPanelDropMark(d.overPanel);
            if (overRow) moveWithin(mTokens, d.view, x, y, false);
            if (overRow) autoScroll(mTokenScroll, x);
        } else if (d.kind == KIND_LINE) {
            for (int i = 0; i < mLines.getChildCount(); i++) {
                View line = mLines.getChildAt(i);
                if (line == d.view) continue;
                Object gid = line.getTag(R.id.fl_tag_group);
                if (GROUP_STATE.equals(gid) || isSortGroup(gid)) continue;
                Rect lr = rectOf(line);
                if (y >= lr.top && y <= lr.bottom) {
                    int from = mLines.indexOfChild(d.view);
                    mLines.removeView(d.view);
                    mLines.addView(d.view, i > from ? i : i);
                    break;
                }
            }
        }
    }

    private boolean isSortGroup(@Nullable Object gid) {
        if (!(gid instanceof String) || mModel == null) return false;
        FilterModel.Group g = mModel.group((String) gid);
        return g != null && g.sort;
    }

    /** Move the carried view to the place under the finger; the others make room. */
    private void moveWithin(@NonNull ViewGroup box, @NonNull View carried, float x, float y, boolean twoD) {
        int from = box.indexOfChild(carried);
        if (from < 0) return;
        for (int i = 0; i < box.getChildCount(); i++) {
            View v = box.getChildAt(i);
            if (v == carried) continue;
            // A fixed chip (“All”) keeps its place.
            if (v.getTag(R.id.fl_tag_chip) == null && v.getTag(R.id.fl_tag_pin) == null) continue;
            Rect r = rectOf(v);
            boolean hit = twoD ? r.contains((int) x, (int) y) : (x >= r.left && x <= r.right);
            if (hit) {
                ViewGroup.LayoutParams lp = carried.getLayoutParams();
                box.removeView(carried);
                box.addView(carried, i, lp);
                return;
            }
        }
    }

    private void autoScroll(@Nullable HorizontalScrollView hs, float x) {
        if (hs == null) return;
        Rect r = rectOf(hs);
        int edge = dp(28);
        if (x < r.left + edge) hs.scrollBy(-dp(10), 0);
        else if (x > r.right - edge) hs.scrollBy(dp(10), 0);
    }

    private void setRowDropMark(boolean on) {
        if (on) {
            Context c = getContext();
            mRow.setBackground(new GlowFrame(FilterStyle.color(c, FilterStyle.DROP_MARK),
                    FilterStyle.px(c, FilterStyle.FRAME_OFF), -1, dp(1), 0, 0, null, true));
        } else {
            mRow.setBackground(null);
        }
    }

    private void setPanelDropMark(boolean on) {
        Context c = getContext();
        if (on) {
            mPanel.setBackground(new GlowFrame(FilterStyle.color(c, FilterStyle.DROP_MARK),
                    FilterStyle.px(c, FilterStyle.FRAME_ON), FilterStyle.px(c, FilterStyle.PANEL_RADIUS), 0, 0, 0,
                    FilterStyle.color(c, FilterStyle.PANEL_GROUND), true));
        } else {
            mPanel.setBackground(new GlowFrame(FilterStyle.color(c, FilterStyle.PANEL_FRAME),
                    FilterStyle.px(c, FilterStyle.PANEL_FRAME_W), FilterStyle.px(c, FilterStyle.PANEL_RADIUS), 0, 0,
                    0, FilterStyle.color(c, FilterStyle.PANEL_GROUND), false));
        }
    }

    private void commit(@NonNull Drag d) {
        Context c = getContext();
        FilterModel m = mModel;
        if (m == null) return;
        setRowDropMark(false);
        setPanelDropMark(false);
        if (d.kind == KIND_CHIP) {
            if (d.overRow) {
                List<String> pins = pins(m);
                String pin = FilterLookPrefs.pin(d.group, d.chip);
                if (!pins.contains(pin)) pins.add(pin);
                FilterLookPrefs.setPins(c, mScreen, pins);
                return;
            }
            ViewGroup box = mLineChips.get(d.group);
            if (box == null) return;
            List<String> order = new ArrayList<>();
            for (int i = 0; i < box.getChildCount(); i++) {
                Object id = box.getChildAt(i).getTag(R.id.fl_tag_chip);
                if (id instanceof String) order.add((String) id);
            }
            FilterLookPrefs.setChipOrder(c, mScreen, d.group, order);
        } else if (d.kind == KIND_PIN) {
            if (d.overPanel) {
                List<String> pins = pins(m);
                pins.remove(d.chip);
                FilterLookPrefs.setPins(c, mScreen, pins);
                return;
            }
            List<String> order = new ArrayList<>();
            for (int i = 0; i < mTokens.getChildCount(); i++) {
                Object id = mTokens.getChildAt(i).getTag(R.id.fl_tag_pin);
                if (id instanceof String) order.add((String) id);
            }
            // Pins that were not on view (their filter missing on this screen now) keep their place at the end.
            for (String p : pins(m)) if (!order.contains(p)) order.add(p);
            FilterLookPrefs.setPins(c, mScreen, order);
        } else if (d.kind == KIND_LINE) {
            List<String> order = new ArrayList<>();
            for (int i = 0; i < mLines.getChildCount(); i++) {
                Object id = mLines.getChildAt(i).getTag(R.id.fl_tag_group);
                if (id instanceof String && !GROUP_STATE.equals(id) && !isSortGroup(id)) order.add((String) id);
            }
            FilterLookPrefs.setGroupOrder(c, mScreen, order);
        }
    }

    /** The section colour of a group, by its place in the seven (cycled). */
    @ColorInt
    public static int groupColor(@NonNull Context context, int index) {
        String[] roles = {ForkPalette.SECTION_CONTROLS, ForkPalette.SECTION_WORDS, ForkPalette.SECTION_REACH,
                ForkPalette.SECTION_FRAME, ForkPalette.SECTION_FLASH, ForkPalette.SECTION_WARNING,
                ForkPalette.SECTION_BASE};
        return ForkPalette.get(context, roles[((index % roles.length) + roles.length) % roles.length]);
    }

    /**
     * Put a head above a screen's list. In a vertical {@code LinearLayout} it goes right before the
     * list (or the list's container); under a {@code CoordinatorLayout} it joins the end of the
     * {@code AppBarLayout}, pinned like the bars there; anywhere else the list is wrapped in a
     * column with the head on top.
     */
    @NonNull
    public static FilterHead install(@NonNull android.app.Activity activity, @NonNull String screenKey,
                                     @NonNull View list) {
        FilterHead head = new FilterHead(activity, screenKey);
        View child = list;
        ViewGroup parent = (ViewGroup) list.getParent();
        while (parent != null) {
            if (parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == VERTICAL) {
                parent.addView(head, parent.indexOfChild(child), new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return head;
            }
            if (parent instanceof androidx.appcompat.widget.LinearLayoutCompat
                    && ((androidx.appcompat.widget.LinearLayoutCompat) parent).getOrientation() == VERTICAL) {
                parent.addView(head, parent.indexOfChild(child), new androidx.appcompat.widget.LinearLayoutCompat.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return head;
            }
            if (parent instanceof androidx.coordinatorlayout.widget.CoordinatorLayout) {
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View c = parent.getChildAt(i);
                    if (c instanceof com.google.android.material.appbar.AppBarLayout) {
                        ((ViewGroup) c).addView(head, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        return head;
                    }
                }
                break;
            }
            if (!(parent.getParent() instanceof ViewGroup)) break;
            child = parent;
            parent = (ViewGroup) parent.getParent();
        }
        // Wrap the list itself.
        ViewGroup p = (ViewGroup) list.getParent();
        int index = p.indexOfChild(list);
        ViewGroup.LayoutParams lp = list.getLayoutParams();
        p.removeView(list);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(VERTICAL);
        column.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        p.addView(column, index, lp);
        return head;
    }

    /** The size of a whole list, before any search. */
    public interface Total {
        int get();
    }

    /**
     * A head that is only the search field with its count — for the screens that narrow a list by
     * text alone. {@code field} is the screen's own search view, moved into the head; the count
     * follows the list's adapter, which must be set already. ✕ calls {@code clear}.
     */
    @NonNull
    public static FilterHead countOnly(@NonNull android.app.Activity activity, @NonNull String screenKey,
                                       @NonNull androidx.recyclerview.widget.RecyclerView list, @NonNull View field,
                                       @NonNull Total total, @NonNull Runnable clear) {
        FilterHead head = install(activity, screenKey, list);
        if (field.getParent() instanceof ViewGroup) ((ViewGroup) field.getParent()).removeView(field);
        field.setBackground(null);
        head.setField(field);
        head.attachScrolling(list);
        final FilterModel[] holder = new FilterModel[1];
        Runnable update = () -> {
            FilterModel m = new FilterModel();
            androidx.recyclerview.widget.RecyclerView.Adapter<?> ad = list.getAdapter();
            int t = total.get();
            m.found = ad != null ? ad.getItemCount() : -1;
            m.total = t;
            m.queryOn = m.found >= 0 && t >= 0 && m.found != t;
            holder[0] = m;
            head.setModel(m);
        };
        head.setListener(new Listener() {
            @Override
            public void onQuery(@NonNull String text) {
            }

            @Override
            public void onClearAll() {
                clear.run();
                update.run();
            }
        });
        androidx.recyclerview.widget.RecyclerView.Adapter<?> ad = list.getAdapter();
        if (ad != null) {
            ad.registerAdapterDataObserver(new androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
                @Override
                public void onChanged() {
                    update.run();
                }

                @Override
                public void onItemRangeInserted(int positionStart, int itemCount) {
                    update.run();
                }

                @Override
                public void onItemRangeRemoved(int positionStart, int itemCount) {
                    update.run();
                }
            });
        }
        update.run();
        return head;
    }

    /** Whether the text is empty — for a screen building its model from the own field. */
    public static boolean isEmpty(@Nullable CharSequence s) {
        return TextUtils.isEmpty(s);
    }
}
