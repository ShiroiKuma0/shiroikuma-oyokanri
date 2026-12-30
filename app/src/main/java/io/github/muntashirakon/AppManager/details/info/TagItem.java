// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.AppCompatTextView;

import io.github.muntashirakon.AppManager.utils.ForkPalette;

class TagItem {
    @StringRes
    private int mTextRes;
    @Nullable
    private CharSequence mText;
    /** Fork (白い熊, 2026-12-30): a role of the palette, never a colour. */
    @Nullable
    private String mRole;
    private View.OnClickListener mOnClickListener;

    public TagItem setTextRes(@StringRes int textRes) {
        mTextRes = textRes;
        return this;
    }

    public TagItem setText(@Nullable CharSequence text) {
        mText = text;
        return this;
    }

    public TagItem setRole(@NonNull String role) {
        mRole = role;
        return this;
    }

    public TagItem setOnClickListener(View.OnClickListener clickListener) {
        mOnClickListener = clickListener;
        return this;
    }

    /**
     * Fork (白い熊, 2026-12-30): a tag that opens something is an outlined pill with a ›, a tag that is
     * only a fact is plain text; a role colours either. They were filled or frameless chips that all
     * looked the same whether a tap did anything or not.
     */
    @NonNull
    public TextView toView(@NonNull Context context) {
        TextView view = new AppCompatTextView(context);
        CharSequence text = mTextRes != 0 ? context.getText(mTextRes) : mText != null ? mText : "";
        if (mOnClickListener != null) {
            if (mRole != null) {
                int color = ForkPalette.get(context, mRole);
                AppInfoLook.pill(view, text, AppInfoLook.TAG_SP, true, color, color);
            } else {
                AppInfoLook.pill(view, text, AppInfoLook.TAG_SP, true);
            }
            view.setOnClickListener(mOnClickListener);
        } else {
            int padV = AppInfoLook.px(context, 6);
            view.setIncludeFontPadding(false);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, AppInfoLook.TAG_SP);
            view.setTypeface(Typeface.DEFAULT, mRole != null ? Typeface.BOLD : Typeface.NORMAL);
            view.setTextColor(mRole != null ? ForkPalette.get(context, mRole) : AppInfoLook.dim(context));
            view.setPaddingRelative(0, padV, AppInfoLook.px(context, 6), padV);
            view.setText(text);
        }
        view.setLayoutParams(new ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }
}
