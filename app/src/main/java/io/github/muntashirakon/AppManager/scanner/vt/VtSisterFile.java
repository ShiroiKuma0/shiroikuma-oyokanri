// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner.vt;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;

import io.github.muntashirakon.AppManager.appdata.AppDataContract;
import io.github.muntashirakon.AppManager.db.entity.Backup;
import io.github.muntashirakon.AppManager.db.utils.AppDb;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.io.Path;

/**
 * Fork (白い熊, 2026-12-22): is the file being vetted one of the sister apps? Those are built on
 * this PC, VirusTotal has never seen them and has nothing to say about them, so by default they
 * are neither looked up nor uploaded ({@code Prefs.VirusTotal.sisterLookupEnabled/sisterUploadEnabled}).
 *
 * <p>The rule is the list's own ({@link AppDataContract#everSisterPackages}: declared, or proven
 * by a backup) — asked here for the one package, never through that method, which waits for
 * {@code AppDb.sLock} — widened by the one case the list cannot see — an APK that is not installed yet but
 * declares the contract in its own manifest.
 *
 * <p>The contract is about data backup, though, and a sister app may well not implement it
 * (白い熊 文字 0.1.1+000 was looked up for that reason). So a package named {@code shiroikuma.*}
 * counts as well — but only as an update of the installed app: the bare name proves nothing.
 *
 * <p><b>The exemption must not be a way round the check.</b> A package name and a meta-data entry
 * can be claimed by anybody, so when the package is installed the file must carry the installed
 * app's signing certificate; a file that claims to be a sister app and is signed by somebody else
 * is treated as a stranger and checked. Everything unreadable reads as "not a sister app" — the
 * failure goes towards checking, never away from it.
 */
final class VtSisterFile {
    /** Every sister app's applicationId starts with this. */
    private static final String SISTER_PREFIX = "shiroikuma.";

    private VtSisterFile() {
    }

    // Fork (白い熊, +164): the last archive parsed, so that the sister check, the report dialog's
    // app card and the scan service read one file once. Reading the signing certificates makes
    // the platform verify the signature, which is a pass over the whole file — on a 210 MB APK
    // that was done once for the check and the archive parsed again for the card.
    @Nullable
    private static String sParsedApk;
    private static long sParsedLength;
    private static long sParsedModified;
    private static boolean sParsedSigners;
    @Nullable
    private static PackageInfo sParsed;

    /**
     * The archive's {@link PackageInfo} with its meta-data, and with its signing certificates
     * when {@code withSigners} — from the last parse when that was this very file (path, length
     * and modification time) and holds what is asked for. {@code null} when it cannot be parsed;
     * a failure is not remembered.
     */
    @WorkerThread
    @Nullable
    static synchronized PackageInfo archiveOf(@NonNull Context context, @NonNull String apk,
                                              boolean withSigners) {
        File file = new File(apk);
        long length = file.length();
        long modified = file.lastModified();
        if (sParsed != null && apk.equals(sParsedApk) && length == sParsedLength
                && modified == sParsedModified && (sParsedSigners || !withSigners)) {
            return sParsed;
        }
        PackageInfo info = context.getPackageManager().getPackageArchiveInfo(apk,
                PackageManager.GET_META_DATA | (withSigners ? PackageManager.GET_SIGNATURES
                        | PackageManager.GET_SIGNING_CERTIFICATES : 0));
        if (info == null) return null;
        sParsedApk = apk;
        sParsedLength = length;
        sParsedModified = modified;
        sParsedSigners = withSigners;
        sParsed = info;
        return info;
    }

    @WorkerThread
    static boolean isSister(@NonNull Context context, @NonNull Path path) {
        try {
            Uri uri = path.getUri();
            if (!"file".equals(uri.getScheme()) || uri.getPath() == null) return false;
            String apk = uri.getPath();
            PackageManager pm = context.getPackageManager();
            PackageInfo archive = archiveOf(context, apk, true);
            if (archive == null || archive.packageName == null || archive.applicationInfo == null) {
                return false;
            }
            boolean claims = AppDataContract.fromMetaData(archive.applicationInfo.metaData) != null;
            PackageInfo installed;
            try {
                installed = pm.getPackageInfo(archive.packageName, PackageManager.GET_META_DATA
                        | PackageManager.GET_SIGNATURES
                        | PackageManager.GET_SIGNING_CERTIFICATES
                        | PackageManager.MATCH_UNINSTALLED_PACKAGES
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
            } catch (PackageManager.NameNotFoundException e) {
                // Not installed: there is nothing to hold the claim against. The contract is
                // believed, and so is a backup holding app-supplied data; a name alone is not.
                return claims || hasAppDataBackup(archive.packageName);
            }
            if (!claims && !archive.packageName.startsWith(SISTER_PREFIX)
                    && (installed.applicationInfo == null
                    || AppDataContract.fromMetaData(installed.applicationInfo.metaData) == null)) {
                return false;
            }
            // The signer fallback of PackageUtils reads the file named here.
            archive.applicationInfo.sourceDir = apk;
            archive.applicationInfo.publicSourceDir = apk;
            return !PackageUtils.isSignatureDifferent(archive, installed);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The backup witness of {@link AppDataContract#everSisterPackages}, for one package and
     * WITHOUT {@code AppDb.sLock}: the first-load scan holds that lock for a long time after every
     * start of the app, and the report dialog stood empty behind it (白い熊, +162).
     */
    @WorkerThread
    private static boolean hasAppDataBackup(@NonNull String packageName) {
        for (Backup backup : new AppDb().getAllBackupsNoLock(packageName)) {
            if (backup == null || !backup.getFlags().backupAppData()) continue;
            try {
                // The flag says what was asked for; only the file proves what was backed up.
                backup.getItem().getAppDataFile();
                return true;
            } catch (Throwable ignore) {
                // No app-supplied data in this archive after all.
            }
        }
        return false;
    }
}
