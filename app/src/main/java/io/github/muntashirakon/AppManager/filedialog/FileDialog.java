// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;

import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.self.SelfPermissions;

/**
 * Fork (白い熊, 2026-12-31): the one file dialog — saving a file, opening one or several, choosing a
 * directory (black-yellow skill, “File dialog — one for every disk operation”). Every place of the
 * app asks through one of the contracts below, shaped like the platform's own, so a place changes
 * its contract and nothing else.
 *
 * <p>The dialog ({@link FileDialogActivity}) works on real paths, which takes the access to all
 * files; where that is missing the same contract asks Android's own picker, so the action never
 * fails. The answer is a {@code file:} address from the dialog and a {@code content:} one from the
 * picker: read and write it with the {@code ContentResolver} or {@code Paths.get(uri)}, and put files
 * into a chosen directory with {@link #createIn}, never with {@code DocumentFile.fromTreeUri}.
 */
public final class FileDialog {
    private FileDialog() {
    }

    static final String EXTRA_MODE = "mode";
    static final String EXTRA_WHAT = "what";
    static final String EXTRA_NAME = "name";
    static final String EXTRA_START = "start";
    static final String EXTRA_ENDINGS = "endings";
    static final String EXTRA_PATHS = "paths";

    static final int MODE_SAVE = 0;
    static final int MODE_OPEN = 1;
    static final int MODE_OPEN_SEVERAL = 2;
    static final int MODE_DIRECTORY = 3;

    public static boolean isAvailable() {
        return SelfPermissions.checkSelfStoragePermission();
    }

    @NonNull
    private static Intent intent(@NonNull Context context, int mode, @StringRes int what) {
        // A resource id is not kept across builds, but the dialog never outlives one.
        return new Intent(context, FileDialogActivity.class).putExtra(EXTRA_MODE, mode).putExtra(EXTRA_WHAT, what);
    }

    @NonNull
    private static List<Uri> parse(int resultCode, @Nullable Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) return Collections.emptyList();
        List<Uri> out = new ArrayList<>();
        ArrayList<String> paths = data.getStringArrayListExtra(EXTRA_PATHS);
        if (paths != null) for (String path : paths) out.add(Uri.fromFile(new File(path)));
        return out;
    }

    /** Save a file; launched with the proposed name. A file of that name is empty or replaced by consent. */
    public static final class Save extends ActivityResultContract<String, Uri> {
        private final ActivityResultContracts.CreateDocument mPicker;
        @StringRes
        private final int mWhat;

        public Save(@NonNull String mimeType, @StringRes int what) {
            mPicker = new ActivityResultContracts.CreateDocument(mimeType);
            mWhat = what;
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String name) {
            return isAvailable() ? intent(context, MODE_SAVE, mWhat).putExtra(EXTRA_NAME, name)
                    : mPicker.createIntent(context, name);
        }

        @Override
        public Uri parseResult(int resultCode, @Nullable Intent data) {
            List<Uri> own = parse(resultCode, data);
            return own.isEmpty() ? mPicker.parseResult(resultCode, data) : own.get(0);
        }
    }

    /**
     * Open one file; launched with the directory to begin in, or null for the one used last.
     * {@code endings} (small letters, without the dot) are the kinds that can be taken; none is all.
     */
    public static final class Open extends ActivityResultContract<String, Uri> {
        private final ActivityResultContracts.GetContent mPicker = new ActivityResultContracts.GetContent();
        @StringRes
        private final int mWhat;
        private final String[] mEndings;

        public Open(@StringRes int what, @NonNull String... endings) {
            mWhat = what;
            mEndings = endings;
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String start) {
            return isAvailable() ? intent(context, MODE_OPEN, mWhat).putExtra(EXTRA_START, start)
                    .putExtra(EXTRA_ENDINGS, mEndings) : mPicker.createIntent(context, "*/*");
        }

        @Override
        public Uri parseResult(int resultCode, @Nullable Intent data) {
            List<Uri> own = parse(resultCode, data);
            return own.isEmpty() ? mPicker.parseResult(resultCode, data) : own.get(0);
        }
    }

    /** The same for several files; an empty list when nothing was chosen. */
    public static final class OpenSeveral extends ActivityResultContract<String, List<Uri>> {
        private final ActivityResultContracts.GetMultipleContents mPicker =
                new ActivityResultContracts.GetMultipleContents();
        @StringRes
        private final int mWhat;
        private final String[] mEndings;

        public OpenSeveral(@StringRes int what, @NonNull String... endings) {
            mWhat = what;
            mEndings = endings;
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String start) {
            return isAvailable() ? intent(context, MODE_OPEN_SEVERAL, mWhat).putExtra(EXTRA_START, start)
                    .putExtra(EXTRA_ENDINGS, mEndings) : mPicker.createIntent(context, "*/*");
        }

        @Override
        public List<Uri> parseResult(int resultCode, @Nullable Intent data) {
            List<Uri> own = parse(resultCode, data);
            return own.isEmpty() ? mPicker.parseResult(resultCode, data) : own;
        }
    }

    /** Choose a directory; launched with the path to begin in, or null for the one used last. */
    public static class Directory extends ActivityResultContract<String, Uri> {
        private final ActivityResultContracts.OpenDocumentTree mPicker =
                new ActivityResultContracts.OpenDocumentTree();
        @StringRes
        private final int mWhat;

        public Directory(@StringRes int what) {
            mWhat = what;
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String start) {
            if (isAvailable()) return intent(context, MODE_DIRECTORY, mWhat).putExtra(EXTRA_START, start);
            return mPicker.createIntent(context, documentOf(start))
                    .putExtra("android.provider.extra.SHOW_ADVANCED", true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        }

        @Override
        public Uri parseResult(int resultCode, @Nullable Intent data) {
            List<Uri> own = parse(resultCode, data);
            return own.isEmpty() ? mPicker.parseResult(resultCode, data) : own.get(0);
        }
    }

    /**
     * {@link Directory} for a setting that is kept as a path: null when nothing was chosen, or when
     * the picker answered with a place that has no path.
     */
    public static final class DirectoryPath extends ActivityResultContract<String, String> {
        private final Directory mDirectory;

        public DirectoryPath(@StringRes int what) {
            mDirectory = new Directory(what);
        }

        @NonNull
        @Override
        public Intent createIntent(@NonNull Context context, String start) {
            return mDirectory.createIntent(context, start);
        }

        @Override
        public String parseResult(int resultCode, @Nullable Intent data) {
            Uri uri = mDirectory.parseResult(resultCode, data);
            return uri == null ? null : pathOf(uri);
        }
    }

    @Nullable
    private static Uri documentOf(@Nullable String path) {
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (path == null || !(path.equals(root) || path.startsWith(root + "/"))) return null;
        String below = path.length() > root.length() ? path.substring(root.length() + 1) : "";
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + below);
    }

    @Nullable
    private static String pathOf(@NonNull Uri uri) {
        if (ContentResolver.SCHEME_FILE.equals(uri.getScheme())) return uri.getPath();
        try {
            if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) return null;
            String[] id = DocumentsContract.getTreeDocumentId(uri).split(":", 2);
            String root = "primary".equals(id[0]) ? Environment.getExternalStorageDirectory().getAbsolutePath()
                    : "/storage/" + id[0];
            return id.length < 2 || id[1].isEmpty() ? root : root + "/" + id[1];
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Keep the access to a directory of Android's picker; a real path needs none. */
    public static void persist(@NonNull Context context, @NonNull Uri uri) {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return;
        try {
            context.getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignore) {
        }
    }

    /**
     * The address of a new file {@code name} in a directory {@link Directory} answered with. With
     * {@code replace} one that is there is overwritten, else the new one gets a number: “a (1).png”.
     */
    @NonNull
    public static Uri createIn(@NonNull Context context, @NonNull Uri directory, @NonNull String mimeType,
                               @NonNull String name, boolean replace) throws IOException {
        if (ContentResolver.SCHEME_FILE.equals(directory.getScheme())) {
            File file = new File(directory.getPath(), name);
            int dot = name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name;
            String ending = dot > 0 ? name.substring(dot) : "";
            for (int i = 1; !replace && file.exists(); i++) {
                file = new File(directory.getPath(), stem + " (" + i + ")" + ending);
            }
            return Uri.fromFile(file);
        }
        DocumentFile root = DocumentFile.fromTreeUri(context, directory);
        if (root == null) throw new IOException("Not a directory: " + directory);
        DocumentFile old = replace ? root.findFile(name) : null;
        if (old != null) old.delete();
        DocumentFile file = root.createFile(mimeType, name);
        if (file == null) throw new IOException("Could not create " + name);
        return file.getUri();
    }
}
