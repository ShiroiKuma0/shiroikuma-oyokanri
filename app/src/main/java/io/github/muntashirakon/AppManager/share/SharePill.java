// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import java.util.Objects;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.ForkPalette;

/**
 * Fork (白い熊, 2026-12-31): how a pill of the share dialog looks — what it is by itself and what was changed
 * in its editor, put together. A port of 書類管理’s {@code SkSharePill}. A colour changes the glyph only,
 * unless the frame and the text were switched on too. An app’s own icon and the picture of a destination
 * are never tinted. The small app icon at the lower right says where the item goes.
 */
final class SharePill {
    private SharePill() {
    }

    /** {key, drawable}. The keys are stored and the same in every sister app: never rename one. */
    static final Object[][] GLYPHS = {
            {"folder", R.drawable.ic_share_g_directory},
            {"move", R.drawable.ic_share_g_move},
            {"send", R.drawable.ic_share_g_send},
            {"terminal", R.drawable.ic_share_g_terminal},
            {"movie", R.drawable.ic_share_g_movie},
            {"video", R.drawable.ic_share_g_video},
            {"image", R.drawable.ic_share_g_image},
            {"camera", R.drawable.ic_share_g_camera},
            {"audio", R.drawable.ic_share_g_audio},
            {"book", R.drawable.ic_share_g_book},
            {"document", R.drawable.ic_share_g_document},
            {"archive", R.drawable.ic_share_g_archive},
            {"android", R.drawable.ic_share_g_android},
            {"download", R.drawable.ic_share_g_download},
            {"cloud", R.drawable.ic_share_g_cloud},
            {"computer", R.drawable.ic_share_g_computer},
            {"sd", R.drawable.ic_share_g_sd},
            {"lock", R.drawable.ic_share_g_lock},
            {"home", R.drawable.ic_share_g_home},
            {"work", R.drawable.ic_share_g_work},
            {"star", R.drawable.ic_share_g_star},
            {"heart", R.drawable.ic_share_g_heart},
            {"bookmark", R.drawable.ic_share_g_bookmark},
            {"person", R.drawable.ic_share_g_person},
            {"bolt", R.drawable.ic_share_g_bolt},
    };

    /** The swatches of the editor; behind them stands “…” for any other colour. */
    static final int[] COLORS = {0xFF3399FF, 0xFFFFFF00, 0xFF8C8C00, 0xFFFF2222, 0xFFFF8800, 0xFF33DD33, 0xFF00DDEE,
            0xFFFFFFFF};

    @NonNull
    static String name(@NonNull ShareTargets.Target t, @Nullable ShareTargets.Edit edit) {
        return edit != null && edit.name != null ? edit.name : t.label;
    }

    @ColorInt
    static int frameColor(@NonNull Context c, @Nullable ShareTargets.Edit edit) {
        return edit != null && edit.frame && edit.color != null ? edit.color : ForkPalette.get(c, ForkPalette.MENU_FRAME);
    }

    @ColorInt
    static int textColor(@NonNull Context c, @Nullable ShareTargets.Edit edit) {
        return edit != null && edit.text && edit.color != null ? edit.color : ForkPalette.get(c, ForkPalette.MENU_TEXT);
    }

    /** The colour of a glyph with “Own colours”. */
    @ColorInt
    static int glyphColor(@NonNull Context c) {
        return ForkPalette.get(c, ForkPalette.MENU_TEXT);
    }

    @DrawableRes
    private static int glyphRes(@NonNull String key) {
        for (Object[] g : GLYPHS) if (g[0].equals(key)) return (Integer) g[1];
        return R.drawable.ic_share_g_send;
    }

    @NonNull
    static Drawable tinted(@NonNull Context c, @DrawableRes int res, @ColorInt int color) {
        Drawable d = Objects.requireNonNull(AppCompatResources.getDrawable(c, res)).mutate();
        d.setTint(color);
        return d;
    }

    @NonNull
    static Drawable glyph(@NonNull Context c, @NonNull String key, @Nullable Integer color) {
        return tinted(c, glyphRes(key), color != null ? color : glyphColor(c));
    }

    @NonNull
    static Drawable icon(@NonNull Context c, @NonNull ShareTargets.Target t, @Nullable ShareTargets.Edit edit) {
        String glyph = edit == null ? null : edit.icon;
        Drawable picture = edit == null ? null : SharePicture.decode(c, edit.picture);
        Drawable base = picture != null ? picture : glyph != null ? glyph(c, glyph, edit.color) : ownIcon(c, t);
        // Wherever the pill does not show the app’s own icon, that one stands small at the lower right.
        if (t.icon == null || (picture == null && glyph == null && (t.link == null || t.link.picture == null))) return base;
        return new Badged(base, fresh(c, t.icon), ForkPalette.get(c, ForkPalette.DIALOG_BG));
    }

    /** The first icon the editor offers: the picture the destination came with, or the app’s own. */
    @NonNull
    static Drawable ownIcon(@NonNull Context c, @NonNull ShareTargets.Target t) {
        Drawable picture = t.link == null ? null : SharePicture.decode(c, t.link.picture);
        if (picture != null) return picture;
        return t.icon != null ? fresh(c, t.icon) : glyph(c, "send", null);
    }

    /** One of its own for every place it is drawn in, since each place sets other bounds. */
    @NonNull
    static Drawable fresh(@NonNull Context c, @NonNull Drawable d) {
        Drawable.ConstantState state = d.getConstantState();
        return state == null ? d : state.newDrawable(c.getResources()).mutate();
    }

    /** An icon with the small icon of an app at its lower right, on a disc of the ground. */
    private static final class Badged extends Drawable {
        private final Drawable mBase;
        private final Drawable mApp;
        private final Paint mGround = new Paint(Paint.ANTI_ALIAS_FLAG);

        Badged(@NonNull Drawable base, @NonNull Drawable app, @ColorInt int ground) {
            mBase = base;
            mApp = app;
            mGround.setColor(ground);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            int left = getBounds().left, top = getBounds().top;
            int size = Math.min(getBounds().width(), getBounds().height());
            if (size <= 0) return;
            // A little smaller than the bounds, so that the small one can stand out of it.
            int icon = Math.round(size * 0.86f);
            mBase.setBounds(left, top, left + icon, top + icon);
            mBase.draw(canvas);
            float d = size * 0.54f, x = left + size - d, y = top + size - d, inset = d * 0.08f;
            canvas.drawCircle(x + d / 2, y + d / 2, d / 2, mGround);
            mApp.setBounds(Math.round(x + inset), Math.round(y + inset), Math.round(x + d - inset), Math.round(y + d - inset));
            mApp.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            mBase.setAlpha(alpha);
            mApp.setAlpha(alpha);
            mGround.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
