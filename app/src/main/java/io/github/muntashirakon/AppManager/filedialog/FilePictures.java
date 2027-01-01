// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.ThumbnailUtils;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.AppManager.R;

/**
 * Fork (白い熊, 2026-12-31): the small pictures of the tiles — a picture or a video as it looks, a
 * package by its icon. Made off the main thread, only for tiles on the screen, and kept in memory
 * while the app runs.
 */
final class FilePictures {
    private FilePictures() {
    }

    private static final int SIDE = 384;
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8);
    private static final ExecutorService WORK = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> KEPT = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull Bitmap value) {
            return value.getByteCount();
        }
    };

    static boolean has(@NonNull FileEntry e) {
        return e.kind == FileEntry.Kind.PICTURE || e.kind == FileEntry.Kind.VIDEO
                || (e.kind == FileEntry.Kind.PACKAGE && "apk".equals(FileEntry.ending(e.name)));
    }

    /** Put the picture of {@code e} into {@code view}, unless the view has been given to another entry by then. */
    static void load(@NonNull ImageView view, @NonNull FileEntry e, @NonNull Runnable onShown) {
        String key = e.file.getPath() + "|" + e.modified + "|" + e.size;
        view.setTag(R.id.fd_picture, key);
        Bitmap kept = KEPT.get(key);
        if (kept != null) {
            show(view, kept, onShown);
            return;
        }
        Context app = view.getContext().getApplicationContext();
        WORK.execute(() -> {
            // Scrolled away in the meantime: not made at all.
            if (!key.equals(view.getTag(R.id.fd_picture))) return;
            Bitmap made = null;
            try {
                made = make(app, e);
            } catch (Exception | OutOfMemoryError ignore) {
                // A picture that cannot be read keeps the icon of its kind.
            }
            Bitmap bitmap = made != null ? made : NONE;
            KEPT.put(key, bitmap);
            MAIN.post(() -> {
                if (key.equals(view.getTag(R.id.fd_picture))) show(view, bitmap, onShown);
            });
        });
    }

    static void drop(@NonNull ImageView view) {
        view.setTag(R.id.fd_picture, null);
        view.setImageDrawable(null);
    }

    private static void show(@NonNull ImageView view, @NonNull Bitmap bitmap, @NonNull Runnable onShown) {
        if (bitmap == NONE) return;
        view.setImageBitmap(bitmap);
        onShown.run();
    }

    @WorkerThread
    @Nullable
    private static Bitmap make(@NonNull Context app, @NonNull FileEntry e) throws Exception {
        String path = e.file.getPath();
        if (e.kind == FileEntry.Kind.PACKAGE) {
            PackageManager pm = app.getPackageManager();
            PackageInfo info = pm.getPackageArchiveInfo(path, 0);
            if (info == null || info.applicationInfo == null) return null;
            info.applicationInfo.sourceDir = path;
            info.applicationInfo.publicSourceDir = path;
            Drawable icon = info.applicationInfo.loadIcon(pm);
            Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, 192, 192);
            icon.draw(new Canvas(b));
            return b;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Size size = new Size(SIDE, SIDE);
            return e.kind == FileEntry.Kind.VIDEO ? ThumbnailUtils.createVideoThumbnail(e.file, size, null)
                    : ThumbnailUtils.createImageThumbnail(e.file, size, null);
        }
        if (e.kind == FileEntry.Kind.VIDEO) {
            return ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        o.inSampleSize = 1;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= SIDE) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(path, o);
    }
}
