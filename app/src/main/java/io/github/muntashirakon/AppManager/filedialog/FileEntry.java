// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filedialog;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.io.File;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import io.github.muntashirakon.AppManager.R;

/** Fork (白い熊, 2026-12-31): one file or directory of the file dialog. Reads the disk when it is made. */
final class FileEntry {
    /** The groups the search can be narrowed to; the names are filter ids. */
    enum Group {
        DIRECTORIES(R.string.fd_kind_directories, R.drawable.ic_fd_directory, FileDialogStyle.KIND_DIRECTORIES),
        PICTURES(R.string.fd_kind_pictures, R.drawable.ic_image, FileDialogStyle.KIND_PICTURES),
        VIDEOS(R.string.fd_kind_videos, R.drawable.ic_video_file, FileDialogStyle.KIND_VIDEOS),
        AUDIO(R.string.fd_kind_audio, R.drawable.ic_audio_file, FileDialogStyle.KIND_AUDIO),
        DOCUMENTS(R.string.fd_kind_documents, R.drawable.ic_file_document, FileDialogStyle.KIND_DOCUMENTS),
        ARCHIVES(R.string.fd_kind_archives, R.drawable.ic_archive, FileDialogStyle.KIND_ARCHIVES),
        APPS(R.string.fd_kind_apps, R.drawable.ic_android, FileDialogStyle.KIND_APPS),
        OTHER(R.string.fd_kind_other, R.drawable.ic_file, FileDialogStyle.KIND_OTHER);

        @StringRes
        final int label;
        @DrawableRes
        final int icon;
        final String role;

        Group(@StringRes int label, @DrawableRes int icon, @NonNull String role) {
            this.label = label;
            this.icon = icon;
            this.role = role;
        }
    }

    enum Kind {
        DIRECTORY(R.drawable.ic_fd_directory, Group.DIRECTORIES, ""),
        PICTURE(R.drawable.ic_image, Group.PICTURES, "jpg jpeg png gif webp bmp heic heif avif svg tif tiff ico dng"),
        VIDEO(R.drawable.ic_video_file, Group.VIDEOS, "mp4 mkv webm avi mov m4v 3gp ts mpg mpeg wmv flv ogv"),
        SOUND(R.drawable.ic_audio_file, Group.AUDIO, "mp3 flac ogg oga opus m4a aac wav wma mid midi amr aiff ape m4b"),
        PACKAGE(R.drawable.ic_android, Group.APPS, "apk apks apkm xapk apkx aab"),
        ARCHIVE(R.drawable.ic_archive, Group.ARCHIVES, "zip 7z rar tar gz tgz bz2 xz zst lz4 lzma jar br iso cpio"),
        PDF(R.drawable.ic_pdf_file, Group.DOCUMENTS, "pdf"),
        FONT(R.drawable.ic_font_download, Group.OTHER, "ttf otf ttc otc woff woff2"),
        TEXT(R.drawable.ic_file_document, Group.DOCUMENTS, "txt md org log csv tsv json jsonl xml html htm css js java kt"
                + " py sh el c h cpp gradle properties toml yaml yml ini conf tex srt vtt epub mobi azw3 fb2 djvu doc docx"
                + " odt rtf xls xlsx ods ppt pptx odp"),
        OTHER(R.drawable.ic_file, Group.OTHER, "");

        @DrawableRes
        final int icon;
        final Group group;
        private final String mEndings;

        Kind(@DrawableRes int icon, @NonNull Group group, @NonNull String endings) {
            this.icon = icon;
            this.group = group;
            mEndings = endings;
        }
    }

    private static final Map<String, Kind> KINDS = new HashMap<>();

    static {
        for (Kind k : Kind.values()) for (String e : k.mEndings.split(" ")) if (!e.isEmpty()) KINDS.put(e, k);
    }

    @NonNull
    final File file;
    @NonNull
    final String name;
    final boolean directory;
    final long modified;
    final long size;
    @NonNull
    final Kind kind;

    FileEntry(@NonNull File file) {
        this.file = file;
        name = file.getName();
        directory = file.isDirectory();
        modified = file.lastModified();
        size = directory ? 0 : file.length();
        kind = directory ? Kind.DIRECTORY : kindOf(name);
    }

    @NonNull
    static Kind kindOf(@NonNull String name) {
        Kind k = KINDS.get(ending(name));
        return k != null ? k : Kind.OTHER;
    }

    /** What a name ends in, in small letters: “jpg”; empty where it ends in nothing. */
    @NonNull
    static String ending(@NonNull String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** A size in the unit that keeps it short: “58.60 GB”. */
    @NonNull
    static String size(long bytes) {
        if (bytes < 1024) return Math.max(0, bytes) + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes / 1024.0;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.ROOT, "%.2f %s", value, units[unit]);
    }

    /** Directories first, then in {@code order}; what is equal stands in the order of the names. */
    @NonNull
    static Comparator<FileEntry> comparator(@NonNull FileDialogPrefs.Order order) {
        return (a, b) -> {
            if (a.directory != b.directory) return a.directory ? -1 : 1;
            int c = 0;
            switch (order) {
                case NEWEST:
                    c = Long.compare(b.modified, a.modified);
                    break;
                case LARGEST:
                    c = Long.compare(b.size, a.size);
                    break;
                case KIND:
                    if (!a.directory) c = ending(a.name).compareTo(ending(b.name));
                    break;
                case NAME:
            }
            if (c == 0) c = String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name);
            return c != 0 ? c : a.name.compareTo(b.name);
        };
    }
}
