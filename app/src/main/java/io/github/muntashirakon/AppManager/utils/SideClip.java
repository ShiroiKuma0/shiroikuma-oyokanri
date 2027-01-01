// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * Fork (白い熊, 2026-12-31): a line that scrolls sideways is clipped at its own edge, so that nothing of it
 * runs over what stands beside it, whatever the parents clip.
 */
public final class SideClip {
    private SideClip() {
    }

    @NonNull
    public static <T extends View> T of(@NonNull T line) {
        line.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.setClipBounds(new Rect(0, 0, r - l, b - t)));
        return line;
    }
}
