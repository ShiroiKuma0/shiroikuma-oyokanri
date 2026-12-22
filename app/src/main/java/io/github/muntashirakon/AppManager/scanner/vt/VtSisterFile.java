// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner.vt;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import io.github.muntashirakon.AppManager.appdata.AppDataContract;
import io.github.muntashirakon.AppManager.utils.PackageUtils;
import io.github.muntashirakon.io.Path;

/**
 * Fork (白い熊, 2026-12-22): is the file being vetted one of the sister apps? Those are built on
 * this PC, VirusTotal has never seen them and has nothing to say about them, so by default they
 * are neither looked up nor uploaded ({@code Prefs.VirusTotal.sisterLookupEnabled/sisterUploadEnabled}).
 *
 * <p>The answer is the list's own ({@link AppDataContract#everSisterPackages}: declared, or proven
 * by a backup), widened by the one case the list cannot see — an APK that is not installed yet but
 * declares the contract in its own manifest.
 *
 * <p><b>The exemption must not be a way round the check.</b> A package name and a meta-data entry
 * can be claimed by anybody, so when the package is installed the file must carry the installed
 * app's signing certificate; a file that claims to be a sister app and is signed by somebody else
 * is treated as a stranger and checked. Everything unreadable reads as "not a sister app" — the
 * failure goes towards checking, never away from it.
 */
final class VtSisterFile {
    private VtSisterFile() {
    }

    @WorkerThread
    static boolean isSister(@NonNull Context context, @NonNull Path path) {
        try {
            Uri uri = path.getUri();
            if (!"file".equals(uri.getScheme()) || uri.getPath() == null) return false;
            String apk = uri.getPath();
            PackageManager pm = context.getPackageManager();
            PackageInfo archive = pm.getPackageArchiveInfo(apk, PackageManager.GET_META_DATA
                    | PackageManager.GET_SIGNATURES | PackageManager.GET_SIGNING_CERTIFICATES);
            if (archive == null || archive.packageName == null || archive.applicationInfo == null) {
                return false;
            }
            boolean claims = AppDataContract.fromMetaData(archive.applicationInfo.metaData) != null
                    || AppDataContract.everSisterPackages(context).contains(archive.packageName);
            if (!claims) return false;
            PackageInfo installed;
            try {
                installed = pm.getPackageInfo(archive.packageName, PackageManager.GET_SIGNATURES
                        | PackageManager.GET_SIGNING_CERTIFICATES
                        | PackageManager.MATCH_UNINSTALLED_PACKAGES
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
            } catch (PackageManager.NameNotFoundException e) {
                // Not installed: there is nothing to hold the claim against.
                return true;
            }
            // The signer fallback of PackageUtils reads the file named here.
            archive.applicationInfo.sourceDir = apk;
            archive.applicationInfo.publicSourceDir = apk;
            return !PackageUtils.isSignatureDifferent(archive, installed);
        } catch (Throwable t) {
            return false;
        }
    }
}
