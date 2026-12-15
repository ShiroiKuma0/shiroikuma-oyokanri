// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.core.util.Consumer;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import io.github.muntashirakon.AppManager.appdata.AppDataContract;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

/**
 * Fork (白い熊, 2026-12-15): 族 on the screens that list apps but are not the main list — which
 * packages are sister apps. The same answer as the main list's filter ({@code SisterAppOption}):
 * declared, or proven by a backup ({@link AppDataContract#everSisterPackages}). That reads the
 * package manager once, so it is asked on a worker and handed back on the main thread.
 */
public final class SisterApps {
    private SisterApps() {
    }

    public static void load(@NonNull Context context, @NonNull Consumer<Set<String>> onLoaded) {
        Context app = context.getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            Set<String> set;
            try {
                set = new HashSet<>(AppDataContract.everSisterPackages(app));
            } catch (Throwable t) {
                set = Collections.emptySet();
            }
            final Set<String> result = set;
            ThreadUtils.postOnMainThread(() -> onLoaded.accept(result));
        });
    }
}
