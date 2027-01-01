// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;

/**
 * Fork (白い熊, 2026-12-31): the list of the file dialog — its entries in five looks, the thin lines
 * between them ({@link Lines}) and the scroll grip ({@link Grip}). The measures are 白い熊’s (“make it
 * tight”) and the same in every sister app: black-yellow skill, “The list, its tools and the places”.
 * <b>None is made larger without asking.</b>
 */
final class FileDialogAdapter extends RecyclerView.Adapter<FileDialogAdapter.Holder> {
    /** An entry, or the heading of what a search found in one directory. */
    static final class Row {
        @Nullable
        final FileEntry entry;
        @Nullable
        final File heading;
        final String label;
        final int count;

        Row(@NonNull FileEntry entry) {
            this.entry = entry;
            heading = null;
            label = entry.name;
            count = 0;
        }

        Row(@NonNull File heading, @NonNull String label, int count) {
            entry = null;
            this.heading = heading;
            this.label = label;
            this.count = count;
        }
    }

    interface Listener {
        void onOpenDirectory(@NonNull File directory);

        void onTapFile(@NonNull FileEntry file);
    }

    private static final int ROW = 0, COMPACT = 1, TILE = 2, LARGE_TILE = 3, HEADING = 4;
    private static final Object MARK_CHANGED = new Object();

    private final int mMode;
    private final Set<String> mEndings;
    private final Listener mListener;
    private List<Row> mRows = Collections.emptyList();
    private FileDialogPrefs.Look mLook = FileDialogPrefs.Look.COLUMNS;
    private boolean mWide;
    /** The marked files, in the order they were marked. */
    final Set<String> marked = new LinkedHashSet<>();

    FileDialogAdapter(int mode, @NonNull String[] endings, @NonNull Listener listener) {
        mMode = mode;
        mEndings = new HashSet<>(java.util.Arrays.asList(endings));
        mListener = listener;
    }

    @SuppressLint("NotifyDataSetChanged")
    void submit(@NonNull List<Row> rows) {
        mRows = rows;
        notifyDataSetChanged();
    }

    /** {@code wide}: a panel of 560 dp and more, where the compact look has room for the date too. */
    @SuppressLint("NotifyDataSetChanged")
    void setLook(@NonNull FileDialogPrefs.Look look, boolean wide) {
        if (mLook == look && mWide == wide) return;
        mLook = look;
        mWide = wide;
        notifyDataSetChanged();
    }

    @NonNull
    FileDialogPrefs.Look look() {
        return mLook;
    }

    void marksChanged() {
        notifyItemRangeChanged(0, mRows.size(), MARK_CHANGED);
    }

    boolean isTakable(@NonNull FileEntry e) {
        return !e.directory && (mMode == FileDialog.MODE_OPEN || mMode == FileDialog.MODE_OPEN_SEVERAL)
                && (mEndings.isEmpty() || mEndings.contains(FileEntry.ending(e.name)));
    }

    /** The files of the list that can be opened. */
    @NonNull
    List<String> takable() {
        List<String> out = new ArrayList<>();
        for (Row r : mRows) if (r.entry != null && isTakable(r.entry)) out.add(r.entry.file.getPath());
        return out;
    }

    boolean isHeading(int position) {
        return position >= 0 && position < mRows.size() && mRows.get(position).entry == null;
    }

    @Override
    public int getItemCount() {
        return mRows.size();
    }

    @Override
    public int getItemViewType(int position) {
        if (isHeading(position)) return HEADING;
        switch (mLook) {
            case COMPACT:
                return COMPACT;
            case TILES:
                return TILE;
            case LARGE_TILES:
                return LARGE_TILE;
            default:
                return ROW;
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        Context c = parent.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout inner = new LinearLayout(c);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        Holder h = new Holder(new FrameLayout(c), inner);
        h.icon = new ImageView(c);
        int side = px(d, 4), above = 0;
        if (type == TILE || type == LARGE_TILE) {
            side = above = px(d, 1);
            boolean large = type == LARGE_TILE;
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.TOP);
            inner.setPadding(px(d, 4), px(d, 4), px(d, 4), px(d, 2));
            h.picture = new ImageView(c);
            FrameLayout box = new RatioBox(c, large ? 4f / 3f : 5f / 4f);
            box.setClipToOutline(true);
            box.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * d);
                }
            });
            box.addView(h.icon, new FrameLayout.LayoutParams(-1, -1));
            box.addView(h.picture, new FrameLayout.LayoutParams(-1, -1));
            inner.addView(box, new LinearLayout.LayoutParams(-1, -2));
            h.name = text(c, 13, 15, 2);
            h.name.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(d, 1);
            inner.addView(h.name, lp);
            if (large) {
                h.note = text(c, 12, 14, 1);
                h.note.setGravity(Gravity.CENTER_HORIZONTAL);
                inner.addView(h.note, new LinearLayout.LayoutParams(-1, -2));
            }
        } else if (type == ROW) {
            inner.setMinimumHeight(px(d, 40));
            inner.setPadding(px(d, 10), px(d, 3), px(d, 10), px(d, 3));
            inner.addView(h.icon, new LinearLayout.LayoutParams(px(d, 24), px(d, 24)));
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(LinearLayout.VERTICAL);
            h.name = text(c, 16, 19, 2);
            h.note = text(c, 13, 15, 1);
            texts.addView(h.name);
            texts.addView(h.note);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMarginStart(px(d, 12));
            inner.addView(texts, lp);
        } else {
            // One line; also the heading of a group, which is a little higher and bold.
            boolean heading = type == HEADING;
            h.markDp = 2;
            inner.setMinimumHeight(px(d, heading ? 32 : 19));
            int s = px(d, heading ? 10 : 8), v = px(d, heading ? 4 : 1), i = px(d, heading ? 20 : 16);
            inner.setPadding(s, v, s, v);
            inner.addView(h.icon, new LinearLayout.LayoutParams(i, i));
            h.name = heading ? text(c, 15, 19, 2) : text(c, 14, 17, 1);
            if (!heading) {
                h.name.setSingleLine(true);
                h.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMarginStart(px(d, 8));
            inner.addView(h.name, lp);
            h.note = text(c, 12, 16, 1);
            lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(px(d, 10));
            inner.addView(h.note, lp);
        }
        // The place of an entry, with the entry in it: as high as the highest of its line, which the
        // grid sees to. The mark and the touch cover the entry, the line below the whole place.
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.setMargins(side, above, side, above);
        ((ViewGroup) h.itemView).addView(inner, lp);
        h.itemView.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        return h;
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }

    @NonNull
    private static TextView text(@NonNull Context c, float size, float line, int lines) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setIncludeFontPadding(false);
        // Another script in the name does not make the line higher.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) t.setFallbackLineSpacing(false);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        TextViewCompat.setLineHeight(t, Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, line,
                c.getResources().getDisplayMetrics())));
        return t;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
        Row row = mRows.get(position);
        FileEntry e = row.entry;
        boolean isMarked = e != null && marked.contains(e.file.getPath());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) h.inner.setForeground(touch(h, isMarked));
        else h.inner.setBackground(touch(h, isMarked));
        h.inner.setSelected(isMarked);
        if (!payloads.isEmpty()) return;
        onBindViewHolder(h, position);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = mRows.get(position);
        FileEntry e = row.entry;
        if (e == null) {
            bindHeading(h, row);
            return;
        }
        boolean bright = e.directory || isTakable(e);
        int ink = FileDialogStyle.color(bright ? FileDialogStyle.ENTRY : FileDialogStyle.BACK);
        h.name.setText(e.name);
        h.name.setTextColor(ink);
        h.icon.setImageResource(e.kind.icon);
        h.icon.setImageTintList(ColorStateList.valueOf(e.directory
                ? FileDialogStyle.color(FileDialogStyle.DIRECTORY) : ink));
        if (h.note != null) {
            String note = describe(e, h.getItemViewType());
            h.note.setText(note);
            h.note.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
            h.note.setTextColor(FileDialogStyle.color(FileDialogStyle.INFO));
        }
        if (h.picture != null) {
            // An icon is drawn with a margin inside its square; it is enlarged by just that margin.
            float scale = e.directory ? 1.5f : 1.2f;
            h.icon.setScaleX(scale);
            h.icon.setScaleY(scale);
            h.icon.setVisibility(View.VISIBLE);
            FilePictures.drop(h.picture);
            h.picture.setAlpha(bright ? 1f : 0.45f);
            h.picture.setScaleType(e.kind == FileEntry.Kind.PACKAGE ? ImageView.ScaleType.FIT_CENTER
                    : ImageView.ScaleType.CENTER_CROP);
            if (FilePictures.has(e)) {
                FilePictures.load(h.picture, e, () -> h.icon.setVisibility(View.INVISIBLE));
            }
        }
        // When saving, a file that is there stands back and yet answers: a tap takes its name.
        boolean answers = bright || mMode == FileDialog.MODE_SAVE;
        h.inner.setEnabled(answers);
        h.inner.setOnClickListener(!answers ? null : v -> {
            if (e.directory) mListener.onOpenDirectory(e.file);
            else mListener.onTapFile(e);
        });
        h.inner.setClickable(answers);
    }

    private void bindHeading(@NonNull Holder h, @NonNull Row row) {
        h.icon.setImageResource(R.drawable.ic_fd_directory);
        h.icon.setImageTintList(ColorStateList.valueOf(FileDialogStyle.color(FileDialogStyle.DIRECTORY)));
        SpannableStringBuilder sb = new SpannableStringBuilder(row.label);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int from = sb.length();
        sb.append("  ").append(String.valueOf(row.count));
        sb.setSpan(new ForegroundColorSpan(FileDialogStyle.color(FileDialogStyle.INFO)), from, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        h.name.setText(sb);
        h.name.setTextColor(FileDialogStyle.color(FileDialogStyle.ENTRY));
        if (h.note != null) h.note.setVisibility(View.GONE);
        h.inner.setEnabled(true);
        h.inner.setOnClickListener(v -> mListener.onOpenDirectory(row.heading));
    }

    @NonNull
    private String describe(@NonNull FileEntry e, int type) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date(e.modified));
        String size = e.directory ? "" : FileEntry.size(e.size);
        if (type == LARGE_TILE) return e.directory ? stamp : size;
        if (type == COMPACT && !mWide) return size;
        return e.directory ? stamp : stamp + " · " + size;
    }

    /** The touch feedback, and over it the frame of a marked file. */
    @NonNull
    private static Drawable touch(@NonNull Holder h, boolean marked) {
        float d = h.itemView.getResources().getDisplayMetrics().density;
        int mark = FileDialogStyle.color(FileDialogStyle.MARK);
        Drawable ripple = new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(mark, 77)), null,
                shape(d, Color.WHITE));
        if (!marked) return ripple;
        GradientDrawable frame = shape(d, Color.TRANSPARENT);
        frame.setStroke(px(d, h.markDp), mark);
        return new LayerDrawable(new Drawable[]{ripple, frame});
    }

    @NonNull
    private static GradientDrawable shape(float density, int ground) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(12 * density);
        g.setColor(ground);
        return g;
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final LinearLayout inner;
        float markDp = 3;
        TextView name;
        ImageView icon;
        @Nullable
        TextView note;
        @Nullable
        ImageView picture;

        Holder(@NonNull FrameLayout place, @NonNull LinearLayout inner) {
            super(place);
            this.inner = inner;
        }
    }

    /** A box as wide as its place and of a fixed ratio. */
    private static final class RatioBox extends FrameLayout {
        private final float mRatio;

        RatioBox(@NonNull Context context, float ratio) {
            super(context);
            mRatio = ratio;
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(MeasureSpec.getSize(w) / mRatio),
                    MeasureSpec.EXACTLY));
        }
    }

    /**
     * The thin line under every entry, and between the columns. It runs straight, because the grid
     * makes the entries of one row equally high.
     */
    static final class Lines extends RecyclerView.ItemDecoration {
        private final Paint mPaint = new Paint();

        @Override
        public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView list, @NonNull RecyclerView.State state) {
            FileDialogAdapter adapter = (FileDialogAdapter) list.getAdapter();
            GridLayoutManager grid = (GridLayoutManager) list.getLayoutManager();
            if (adapter == null || grid == null) return;
            float thick = Math.max(1, list.getResources().getDisplayMetrics().density);
            mPaint.setColor(FileDialogStyle.color(FileDialogStyle.ROW_LINE));
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                // Tiles have no lines; the headings between them do.
                if (adapter.look().isTiles() && !adapter.isHeading(list.getChildAdapterPosition(child))) continue;
                canvas.drawRect(child.getLeft(), child.getBottom() - thick, child.getRight(), child.getBottom(), mPaint);
                GridLayoutManager.LayoutParams lp = (GridLayoutManager.LayoutParams) child.getLayoutParams();
                if (lp.getSpanIndex() + lp.getSpanSize() < grid.getSpanCount()) {
                    canvas.drawRect(child.getRight() - thick, child.getTop(), child.getRight(), child.getBottom(), mPaint);
                }
            }
        }
    }

    /**
     * The scroll grip over the right edge of the list. Only the grip is dragged, every other touch
     * goes through to the list. Nothing is drawn where everything fits.
     */
    @SuppressLint("ViewConstructor")
    static final class Grip extends View {
        private final RecyclerView mList;
        private final float mDensity;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mBox = new RectF();
        private boolean mShown;
        private boolean mDown;
        private boolean mHeld;
        private float mHeight;
        private float mTop;
        private float mDownY;
        private float mHeldAt;
        private float mHeldPart;

        Grip(@NonNull Context context, @NonNull RecyclerView list) {
            super(context);
            mList = list;
            mDensity = getResources().getDisplayMetrics().density;
            list.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                    invalidate();
                }
            });
            list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> invalidate());
        }

        private float px(float dp) {
            return dp * mDensity;
        }

        private void measureGrip() {
            int more = mList.computeVerticalScrollRange() - mList.computeVerticalScrollExtent();
            mShown = mHeld || (more > 0 && (mList.canScrollVertically(1) || mList.canScrollVertically(-1)));
            mHeight = Math.min(px(72), getHeight() / 3f);
            float part = mHeld ? mHeldPart : more <= 0 ? 0 : !mList.canScrollVertically(1) ? 1
                    : Math.max(0, Math.min(1, mList.computeVerticalScrollOffset() / (float) more));
            mTop = part * (getHeight() - mHeight);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            measureGrip();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setSystemGestureExclusionRects(!mShown ? Collections.emptyList() : Collections.singletonList(
                        new Rect(Math.round(getWidth() - px(20)), Math.round(mTop - px(10)), getWidth(),
                                Math.round(mTop + mHeight + px(10)))));
            }
            if (!mShown) return;
            float right = getWidth() - px(2), middle = right - px(3);
            mPaint.setColor(FileDialogStyle.color(FileDialogStyle.DIVIDER));
            canvas.drawRect(middle - px(0.625f), 0, middle + px(0.625f), getHeight(), mPaint);
            float wide = px(mHeld ? 8 : 6);
            mPaint.setColor(FileDialogStyle.color(FileDialogStyle.GRIP));
            mBox.set(right - wide, mTop, right, mTop + mHeight);
            canvas.drawRoundRect(mBox, wide / 2, wide / 2, mPaint);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(@NonNull MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    measureGrip();
                    if (!mShown || e.getX() < getWidth() - px(20) || e.getY() < mTop - px(10)
                            || e.getY() > mTop + mHeight + px(10)) return false;
                    mDown = true;
                    mDownY = e.getY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!mDown) return false;
                    if (!mHeld) {
                        if (Math.abs(e.getY() - mDownY) < px(4)) return true;
                        measureGrip();
                        // From here on, so that the grip does not jump.
                        mHeldAt = e.getY() - mTop;
                        mHeld = true;
                    }
                    mHeldPart = Math.max(0, Math.min(1, (e.getY() - mHeldAt) / Math.max(1, getHeight() - mHeight)));
                    scrollTo(mHeldPart);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mDown = mHeld = false;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private void scrollTo(float part) {
            GridLayoutManager grid = (GridLayoutManager) mList.getLayoutManager();
            if (grid == null || mList.getAdapter() == null) return;
            int total = mList.getAdapter().getItemCount();
            int more = total - Math.max(0, grid.findLastVisibleItemPosition() - grid.findFirstVisibleItemPosition());
            if (more <= 0) return;
            mList.stopScroll();
            if (part >= 1) mList.scrollToPosition(total - 1);
            else grid.scrollToPositionWithOffset(Math.round(part * more), 0);
        }
    }
}
