// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.share;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.exifinterface.media.ExifInterface;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Fork (白い熊, 2026-12-31): the small pictures a share pill can wear, the icon of any app or the middle
 * square of a picture. Drawn once into a PNG of 96 × 96 px and kept with the pill as Base64 text, so that
 * they stay when the app or the picture is gone, and travel in the export. A port of 書類管理’s
 * {@code SkSharePicture}.
 */
final class SharePicture {
    private static final int SIZE = 96;

    private SharePicture() {
    }

    @NonNull
    static String encode(@NonNull Bitmap bitmap) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    @Nullable
    static Drawable decode(@NonNull Context c, @Nullable String picture) {
        if (picture == null) return null;
        try {
            byte[] bytes = Base64.decode(picture, Base64.DEFAULT);
            Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            return b == null ? null : new BitmapDrawable(c.getResources(), b);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @NonNull
    static String ofIcon(@NonNull Context c, @NonNull Drawable icon) {
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Drawable d = SharePill.fresh(c, icon);
        d.setBounds(0, 0, SIZE, SIZE);
        d.draw(new Canvas(b));
        return encode(b);
    }

    /** Null when it is no picture we can read. */
    @WorkerThread
    @Nullable
    static String ofFile(@NonNull Context c, @NonNull Uri uri) {
        try {
            // The size first: a photo is never decoded whole for a small square.
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            read(c, uri, o);
            int shorter = Math.min(o.outWidth, o.outHeight);
            if (shorter <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (shorter / (o.inSampleSize * 2) >= SIZE) o.inSampleSize *= 2;
            Bitmap b = read(c, uri, o);
            return b == null ? null : encode(middle(c, uri, b));
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    @Nullable
    private static Bitmap read(@NonNull Context c, @NonNull Uri uri, @NonNull BitmapFactory.Options o) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, o);
        }
    }

    /** A camera says in the EXIF data which way up the picture is; the middle square is the same however it is turned. */
    @NonNull
    private static Bitmap middle(@NonNull Context c, @NonNull Uri uri, @NonNull Bitmap source) {
        int turned = 0;
        boolean flipped = false;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                ExifInterface exif = new ExifInterface(in);
                turned = exif.getRotationDegrees();
                flipped = exif.isFlipped();
            }
        } catch (IOException | RuntimeException e) {
            // Without the data it stays as it lies.
        }
        float scale = SIZE / (float) Math.min(source.getWidth(), source.getHeight());
        Matrix m = new Matrix();
        m.postTranslate(-source.getWidth() / 2f, -source.getHeight() / 2f);
        m.postScale(scale, scale);
        if (flipped) m.postScale(-1, 1);
        m.postRotate(turned);
        m.postTranslate(SIZE / 2f, SIZE / 2f);
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawBitmap(source, m, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        return b;
    }
}
