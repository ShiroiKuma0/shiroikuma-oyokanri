// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * Fork (白い熊, 2026-12-15): the share bar of the filter look — one rounded segment per exclusive
 * state, as wide as its share and in its state's colour. A tap on a segment chooses that state, a
 * tap on the chosen one goes back to “All”. The chosen segment is thicker and glows, the others
 * dim; with “All” every segment is bright. Held, a segment shows a bubble with the state's icon,
 * name and count. Every segment has a smallest width, so a state of four items can still be hit.
 */
public final class ShareBarView extends View {
    public interface Listener {
        void onChoose(@Nullable String stateId);
    }

    private final List<FilterModel.State> mStates = new ArrayList<>();
    @Nullable
    private String mChosen;
    @Nullable
    private Listener mListener;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private float[] mLefts = new float[0];
    private float[] mRights = new float[0];
    private final GestureDetector mGestures;
    @Nullable
    private PopupWindow mBubble;

    public ShareBarView(@NonNull Context context) {
        super(context);
        mPaint.setStyle(Paint.Style.FILL);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) setLayerType(LAYER_TYPE_SOFTWARE, null);
        mGestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                int i = indexAt(e.getX());
                if (i < 0 || mListener == null) return false;
                String id = mStates.get(i).id;
                mListener.onChoose(id.equals(mChosen) ? null : id);
                return true;
            }

            @Override
            public void onLongPress(@NonNull MotionEvent e) {
                int i = indexAt(e.getX());
                if (i >= 0) showBubble(i);
            }
        });
        setContentDescription(context.getString(io.github.muntashirakon.AppManager.R.string.fl_share_bar));
    }

    public void setListener(@Nullable Listener listener) {
        mListener = listener;
    }

    public void setStates(@NonNull List<FilterModel.State> states, @Nullable String chosen) {
        mStates.clear();
        mStates.addAll(states);
        mChosen = chosen;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        Context c = getContext();
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        int h = Math.round(FilterStyle.px(c, FilterStyle.BAR_CHOSEN) + 2 * glow);
        // The bar is thin but the finger is not: at least 20 dp to hit.
        h = Math.max(h, FilterStyle.dp(c, 20));
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h);
    }

    private void layoutSegments() {
        int n = mStates.size();
        mLefts = new float[n];
        mRights = new float[n];
        if (n == 0) return;
        Context c = getContext();
        float gap = FilterStyle.dp(c, 3);
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        float start = getPaddingLeft() + glow;
        float avail = getWidth() - getPaddingLeft() - getPaddingRight() - 2 * glow - gap * (n - 1);
        if (avail <= 0) return;
        float min = Math.min(FilterStyle.px(c, FilterStyle.BAR_MIN), avail / n);
        int total = 0;
        for (FilterModel.State s : mStates) total += Math.max(0, s.count);
        float[] w = new float[n];
        float fixed = 0;
        float flexShare = 0;
        boolean[] atMin = new boolean[n];
        // Segments whose share is below the smallest width take the smallest width; the rest
        // share what is left in proportion. Two passes are enough for a handful of states.
        for (int pass = 0; pass < 3; pass++) {
            fixed = 0;
            flexShare = 0;
            for (int i = 0; i < n; i++) {
                if (atMin[i]) fixed += min;
                else flexShare += total > 0 ? Math.max(0, mStates.get(i).count) : 1;
            }
            boolean changed = false;
            for (int i = 0; i < n; i++) {
                if (atMin[i]) continue;
                float share = total > 0 ? Math.max(0, mStates.get(i).count) : 1;
                float width = flexShare > 0 ? (avail - fixed) * share / flexShare : 0;
                if (width < min) {
                    atMin[i] = true;
                    changed = true;
                }
            }
            if (!changed) break;
        }
        for (int i = 0; i < n; i++) {
            float share = total > 0 ? Math.max(0, mStates.get(i).count) : 1;
            w[i] = atMin[i] ? min : (flexShare > 0 ? (avail - fixed) * share / flexShare : min);
        }
        float x = start;
        for (int i = 0; i < n; i++) {
            mLefts[i] = x;
            mRights[i] = x + w[i];
            x += w[i] + gap;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        layoutSegments();
        Context c = getContext();
        float thin = FilterStyle.px(c, FilterStyle.BAR_HEIGHT);
        float thick = FilterStyle.px(c, FilterStyle.BAR_CHOSEN);
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        float cy = getHeight() / 2f;
        for (int i = 0; i < mStates.size(); i++) {
            FilterModel.State s = mStates.get(i);
            boolean chosen = s.id.equals(mChosen);
            float h = chosen ? thick : thin;
            mRect.set(mLefts[i], cy - h / 2f, mRights[i], cy + h / 2f);
            int ink = s.color;
            if (mChosen != null && !chosen) ink = FilterStyle.dimmed(c, ink);
            mPaint.setColor(ink);
            if (chosen && glow > 0) mPaint.setShadowLayer(glow, 0, 0, FilterStyle.glowOf(c, s.color));
            else mPaint.clearShadowLayer();
            canvas.drawRoundRect(mRect, h / 2f, h / 2f, mPaint);
        }
        mPaint.clearShadowLayer();
    }

    private int indexAt(float x) {
        if (mLefts.length != mStates.size()) layoutSegments();
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < mStates.size(); i++) {
            if (x >= mLefts[i] && x <= mRights[i]) return i;
            float d = Math.min(Math.abs(x - mLefts[i]), Math.abs(x - mRights[i]));
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        boolean handled = mGestures.onTouchEvent(event);
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) dismissBubble();
        return handled || super.onTouchEvent(event);
    }

    private void showBubble(int i) {
        dismissBubble();
        Context c = getContext();
        FilterModel.State s = mStates.get(i);
        TextView t = new TextView(c);
        SpannableStringBuilder sb = new SpannableStringBuilder(s.label);
        sb.append("  ");
        int from = sb.length();
        sb.append(String.valueOf(s.count));
        sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), from, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(sb);
        t.setTextColor(s.color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, FilterStyle.px(c, FilterStyle.CHIP_TEXT));
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD_ITALIC);
        t.setGravity(Gravity.CENTER_VERTICAL);
        Drawable icon = s.icon != 0 ? ContextCompat.getDrawable(c, s.icon) : null;
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(s.color);
            int size = Math.round(FilterStyle.px(c, FilterStyle.CHIP_TEXT) * 1.2f);
            icon.setBounds(0, 0, size, size);
            t.setCompoundDrawablesRelative(icon, null, null, null);
            t.setCompoundDrawablePadding(FilterStyle.dp(c, 5));
        }
        float glow = FilterStyle.px(c, FilterStyle.GLOW);
        int pad = Math.round(glow + FilterStyle.px(c, FilterStyle.FRAME_ON));
        t.setPadding(pad + FilterStyle.dp(c, 8), pad + FilterStyle.dp(c, 3), pad + FilterStyle.dp(c, 8),
                pad + FilterStyle.dp(c, 3));
        t.setBackground(new GlowFrame(s.color, FilterStyle.px(c, FilterStyle.FRAME_ON), -1, glow, glow,
                FilterStyle.glowOf(c, s.color), FilterStyle.color(c, FilterStyle.PANEL_GROUND), false));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) t.setLayerType(LAYER_TYPE_SOFTWARE, null);
        t.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        PopupWindow pw = new PopupWindow(t, t.getMeasuredWidth(), t.getMeasuredHeight(), false);
        pw.setBackgroundDrawable(null);
        pw.setClippingEnabled(true);
        int[] loc = new int[2];
        getLocationInWindow(loc);
        float mid = (mLefts[i] + mRights[i]) / 2f;
        int x = Math.round(loc[0] + mid - t.getMeasuredWidth() / 2f);
        x = Math.max(0, Math.min(x, getRootView().getWidth() - t.getMeasuredWidth()));
        int y = loc[1] + getHeight();
        pw.showAtLocation(this, Gravity.TOP | Gravity.START, x, y);
        mBubble = pw;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    private void dismissBubble() {
        if (mBubble != null) {
            mBubble.dismiss();
            mBubble = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        dismissBubble();
        super.onDetachedFromWindow();
    }
}
