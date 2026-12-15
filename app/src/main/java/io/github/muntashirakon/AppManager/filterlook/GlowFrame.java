// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Fork (白い熊, 2026-12-15): the frame of a chip, token, round button or panel of the filter look —
 * an outline, never a fill, with the soft glow the skill allows on a chosen filter and nowhere
 * else. The outline is drawn inset by {@code pad} on every side, so a chip that lights up does not
 * change its size: the room for the glow is always there.
 *
 * <p>The glow is a shadow layer on the stroke. Hardware drawing renders that from Android 9; the
 * head puts its views on a software layer below that ({@link FilterHead}).
 */
public final class GlowFrame extends Drawable {
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mPad;
    private final float mWidth;
    /** Below zero: fully round. */
    private final float mRadius;
    private final float mGlow;
    @ColorInt
    private final int mGlowColor;
    private final boolean mDashed;

    /**
     * @param ink      the outline's colour
     * @param width    the outline's width in px
     * @param radius   the corner radius in px, below zero for fully round
     * @param pad      how far the outline sits inside the bounds, in px
     * @param glow     the glow's radius in px, 0 for none
     * @param glowInk  the glow's colour
     * @param fill     a ground inside the outline, or null to let the background show through
     * @param dashed   a dashed outline — the place a carried chip would land
     */
    public GlowFrame(@ColorInt int ink, float width, float radius, float pad, float glow, @ColorInt int glowInk,
                     @Nullable Integer fill, boolean dashed) {
        mWidth = width;
        mRadius = radius;
        mPad = pad;
        mGlow = glow;
        mGlowColor = glowInk;
        mDashed = dashed;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(width);
        mStroke.setColor(ink);
        if (dashed) {
            mStroke.setPathEffect(new android.graphics.DashPathEffect(new float[]{width * 3, width * 2.5f}, 0));
        }
        if (glow > 0) {
            mStroke.setShadowLayer(glow, 0, 0, glowInk);
        }
        mFill.setStyle(Paint.Style.FILL);
        if (fill != null) {
            mFill.setColor(fill);
        } else {
            mFill.setColor(0);
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        float inset = mPad + mWidth / 2f;
        mRect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        if (mRect.width() <= 0 || mRect.height() <= 0) return;
        float r = mRadius < 0 ? mRect.height() / 2f : mRadius;
        if (mFill.getColor() != 0) canvas.drawRoundRect(mRect, r, r, mFill);
        canvas.drawRoundRect(mRect, r, r, mStroke);
    }

    @Override
    public void setAlpha(int alpha) {
        mStroke.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mStroke.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    public boolean hasGlow() {
        return mGlow > 0;
    }
}
