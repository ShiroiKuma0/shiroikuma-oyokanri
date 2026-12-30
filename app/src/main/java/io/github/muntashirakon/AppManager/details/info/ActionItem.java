// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.LinearLayoutCompat;

import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.Pills;

class ActionItem {
    @StringRes
    private final int mTitleRes;
    @DrawableRes
    private final int mIconRes;
    private View.OnClickListener mOnClickListener;
    private View.OnLongClickListener mOnLongClickListener;
    // Fork (白い熊, +141): a pill that shows a state — drawn in the dim gold while that state is off.
    private boolean mDim;

    public ActionItem setDim(boolean dim) {
        mDim = dim;
        return this;
    }

    public ActionItem(@StringRes int titleRes, @DrawableRes int iconRes) {
        mTitleRes = titleRes;
        mIconRes = iconRes;
    }

    public ActionItem setOnClickListener(View.OnClickListener clickListener) {
        mOnClickListener = clickListener;
        return this;
    }

    public ActionItem setOnLongClickListener(View.OnLongClickListener longClickListener) {
        mOnLongClickListener = longClickListener;
        return this;
    }

    /**
     * Fork (白い熊, 2026-12-30): one line, the icon beside the label and coloured by what the action
     * does; a deleting action is red all over. It was a tall button with the icon above the label.
     */
    @NonNull
    public TextView toPill(@NonNull Context context) {
        TextView pill = new AppCompatTextView(context);
        CharSequence title = context.getText(mTitleRes);
        int frame;
        int ink;
        int icon;
        if (mDim) {
            frame = ink = icon = AppInfoLook.dim(context);
        } else if (Pills.isDestructiveLabel(context, title)) {
            frame = ink = icon = ForkPalette.get(context, ForkPalette.DELETE);
        } else {
            frame = ForkPalette.get(context, ForkPalette.BUTTON_FRAME);
            ink = ForkPalette.get(context, ForkPalette.BUTTON_TEXT);
            icon = ForkPalette.get(context, AppInfoLook.roleOf(context, mTitleRes));
        }
        AppInfoLook.pill(pill, title, AppInfoLook.LABEL_SP, false, frame, ink);
        AppInfoLook.icon(pill, mIconRes, icon);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(AppInfoLook.px(context, 8));
        pill.setLayoutParams(lp);
        if (mOnClickListener != null) {
            pill.setOnClickListener(mOnClickListener);
        }
        if (mOnLongClickListener != null) {
            pill.setOnLongClickListener(mOnLongClickListener);
        }
        return pill;
    }
}
