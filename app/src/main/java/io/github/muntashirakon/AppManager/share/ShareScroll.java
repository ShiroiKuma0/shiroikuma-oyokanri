// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Collections;

import io.github.muntashirakon.AppManager.utils.ForkPalette;

/**
 * Fork (白い熊, 2026-12-31): what lies over the list of the share dialog — the fade at both ends, the
 * scroll grip on its thin line, and the floating count beside Cancel: bare digits, the ground coming up
 * softly around them, without a frame, for a framed one looks like a pill to be tapped. The measures are
 * those of the black-yellow skill, section “Share dialog”.
 */
@SuppressLint("ViewConstructor")
final class ShareScroll extends View {
    private static final int HALO_STEPS = 12;

    private final RecyclerView mList;
    private final View mCancel;
    private final float mD = getResources().getDisplayMetrics().density;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFade = new Paint();
    private final Paint mLetters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBox = new RectF();
    private float mGrip, mGripTop, mDownY, mHeldAt, mHeldPart;
    private boolean mShown, mDown, mHeld;

    ShareScroll(@NonNull Context c, @NonNull RecyclerView list, @NonNull View cancel) {
        super(c);
        mList = list;
        mCancel = cancel;
        mLetters.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 17, getResources().getDisplayMetrics()));
        mLetters.setTypeface(Typeface.DEFAULT_BOLD);
        mLetters.setTextAlign(Paint.Align.RIGHT);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                invalidate();
            }
        });
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> invalidate());
    }

    /** Pixels of the list above what is shown of it, or below. All its rows are equally tall. */
    private float beyond(boolean above) {
        View first = mList.getChildCount() == 0 ? null : mList.getChildAt(0);
        int at = first == null ? -1 : mList.getChildAdapterPosition(first);
        GridLayoutManager grid = (GridLayoutManager) mList.getLayoutManager();
        if (at < 0 || grid == null || mList.getAdapter() == null) return 0;
        int columns = grid.getSpanCount();
        float line = first.getHeight() + 6 * mD;
        float gone = at / columns * line - (first.getTop() - 3 * mD - mList.getPaddingTop());
        if (above) return mList.canScrollVertically(-1) ? Math.max(0, gone) : 0;
        float all = (mList.getAdapter().getItemCount() + columns - 1) / columns * line
                + mList.getPaddingTop() + mList.getPaddingBottom();
        return mList.canScrollVertically(1) ? Math.max(0, all - mList.getHeight() - gone) : 0;
    }

    private void measureGrip() {
        float above = beyond(true), room = above + beyond(false);
        mShown = mHeld || room > 0;
        mGrip = Math.min(72 * mD, getHeight() / 3f);
        mGripTop = (mHeld ? mHeldPart : room <= 0 ? 0 : above / room) * (getHeight() - mGrip);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int ground = ForkPalette.get(getContext(), ForkPalette.DIALOG_BG);
        float above = beyond(true), below = beyond(false), top = 48 * mD, bottom = 80 * mD;
        if (above > 0) band(canvas, 0, top, alpha(ground, Math.min(1, above / top)), alpha(ground, 0));
        if (below > 0) band(canvas, getHeight() - bottom, getHeight(), alpha(ground, 0), alpha(ground, Math.min(1, below / bottom)));
        measureGrip();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setSystemGestureExclusionRects(!mShown ? Collections.emptyList() : Collections.singletonList(
                    new Rect(Math.round(getWidth() - 23 * mD), Math.round(mGripTop - 10 * mD), getWidth(),
                            Math.round(mGripTop + mGrip + 10 * mD))));
        }
        if (!mShown) return;
        // In the gap between the pills and the frame.
        float right = getWidth() - 3 * mD, middle = right - 3 * mD, wide = (mHeld ? 8 : 6) * mD;
        mPaint.setColor(ShareStyle.color(ShareStyle.SCROLL_LINE));
        canvas.drawRect(middle - 0.625f * mD, 0, middle + 0.625f * mD, getHeight(), mPaint);
        mPaint.setColor(ShareStyle.color(ShareStyle.SCROLL_GRIP));
        mBox.set(right - wide, mGripTop, right, mGripTop + mGrip);
        canvas.drawRoundRect(mBox, wide / 2, wide / 2, mPaint);
        drawCount(canvas);
    }

    private void band(@NonNull Canvas canvas, float from, float to, @ColorInt int first, @ColorInt int last) {
        mFade.setShader(new LinearGradient(0, from, 0, to, first, last, Shader.TileMode.CLAMP));
        canvas.drawRect(0, from, getWidth(), to, mFade);
    }

    @ColorInt
    private static int alpha(@ColorInt int color, float part) {
        return ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, Math.round(255 * part))));
    }

    private void drawCount(@NonNull Canvas canvas) {
        GridLayoutManager grid = (GridLayoutManager) mList.getLayoutManager();
        if (grid == null || mList.getAdapter() == null || mCancel.getWidth() == 0) return;
        int last = grid.findLastVisibleItemPosition(), all = mList.getAdapter().getItemCount() - 1; // “Add…” is not counted
        if (last < 0) return;
        String text = Math.min(last + 1, all) + "/" + all;
        // Left of Cancel, level with its top edge.
        float right = mCancel.getLeft() - 12 * mD, middle = mCancel.getTop(), left = right - mLetters.measureText(text);
        int ground = ShareStyle.color(ShareStyle.COUNT_GROUND);
        // The ground is whole beneath the digits and gone 14 dp out. Laid down in layers from the
        // outside in, because a blur is not drawn by every version of the system.
        float covered = 0;
        for (int i = 1; i <= HALO_STEPS; i++) {
            float t = i / (float) HALO_STEPS, cover = t * t * (3 - 2 * t) * 0.97f, out = (3 + 11 * (1 - t)) * mD;
            mPaint.setColor(alpha(ground, (cover - covered) / (1 - covered)));
            covered = cover;
            float round = 10 * mD + out;
            mBox.set(left - out, middle - round, right + out, middle + round);
            canvas.drawRoundRect(mBox, round, round, mPaint);
        }
        mLetters.setColor(ShareStyle.color(ShareStyle.COUNT_TEXT));
        canvas.drawText(text, right, middle - (mLetters.ascent() + mLetters.descent()) / 2, mLetters);
    }

    /** Only the grip is dragged; every other touch goes through to the list. */
    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                measureGrip();
                if (!mShown || e.getX() < getWidth() - 23 * mD || e.getY() < mGripTop - 10 * mD
                        || e.getY() > mGripTop + mGrip + 10 * mD) return false;
                mDown = true;
                mDownY = e.getY();
                getParent().requestDisallowInterceptTouchEvent(true);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!mDown) return false;
                if (!mHeld) {
                    if (Math.abs(e.getY() - mDownY) < 4 * mD) return true;
                    measureGrip();
                    mHeldAt = e.getY() - mGripTop; // from here on, so that the grip does not jump
                    mHeld = true;
                }
                mHeldPart = Math.max(0, Math.min(1, (e.getY() - mHeldAt) / Math.max(1, getHeight() - mGrip)));
                float above = beyond(true), room = above + beyond(false);
                mList.scrollBy(0, Math.round(mHeldPart * room - above));
                invalidate();
                return true;
            default:
                boolean was = mDown;
                mDown = mHeld = false;
                invalidate();
                return was;
        }
    }
}
