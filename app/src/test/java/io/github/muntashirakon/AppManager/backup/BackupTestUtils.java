// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;

import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.io.Path;

// Fork: our v5 backups lie in {packageName}/{date_time or name}, not in upstream's backups/{uuid}.
public final class BackupTestUtils {
    private BackupTestUtils() {
    }

    /** The directory of the one backup {@code packageName} has; fails when there is not exactly one. */
    @NonNull
    public static Path getOnlyBackup(@NonNull String packageName) throws IOException {
        Path[] backups = Prefs.Storage.getAppManagerDirectory().findFile(packageName).listFiles();
        assertEquals(1, backups.length);
        assertTrue(backups[0].isDirectory());
        return backups[0];
    }

    /** {packageName}/{date_time or name}: what {@link BackupItems#findBackupItem(String)} takes. */
    @NonNull
    public static String getRelativeDir(@NonNull Path backup) {
        return backup.requireParent().getName() + File.separator + backup.getName();
    }
}
