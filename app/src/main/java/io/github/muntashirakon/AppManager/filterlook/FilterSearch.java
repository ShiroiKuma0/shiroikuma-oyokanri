// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;

/**
 * Fork (白い熊, 2026-12-15): a bare {@link AdvancedSearchView} for a filter head's field — no plate,
 * no background (the frame is the head's), text and icons in the field roles. Used by the screens
 * whose search keeps the Contains / Regex type button.
 */
public final class FilterSearch {
    private FilterSearch() {
    }

    @NonNull
    public static AdvancedSearchView create(@NonNull Context context) {
        AdvancedSearchView sv = new AdvancedSearchView(context);
        sv.setIconifiedByDefault(false);
        int text = FilterStyle.color(context, FilterStyle.FIELD_TEXT);
        int hint = FilterStyle.color(context, FilterStyle.FIELD_HINT);
        sv.setBackground(null);
        sv.setBackgroundTintList(null);
        ImageView mag = sv.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (mag != null) mag.setColorFilter(hint, PorterDuff.Mode.SRC_IN);
        ImageView close = sv.findViewById(androidx.appcompat.R.id.search_close_btn);
        if (close != null) close.setColorFilter(text, PorterDuff.Mode.SRC_IN);
        View plate = sv.findViewById(androidx.appcompat.R.id.search_plate);
        if (plate != null) plate.setBackground(null);
        TextView src = sv.findViewById(androidx.appcompat.R.id.search_src_text);
        if (src != null) {
            src.setHintTextColor(hint);
            src.setTextColor(text);
        }
        sv.setSearchTypeButtonTint(text);
        return sv;
    }
}
