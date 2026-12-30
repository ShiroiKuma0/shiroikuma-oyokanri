// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.muntashirakon.AppManager.utils.ForkPalette;

class ListItem {
    @IntDef(value = {
            LIST_ITEM_GROUP_BEGIN,
            LIST_ITEM_REGULAR,
            LIST_ITEM_REGULAR_ACTION,
            LIST_ITEM_INLINE
    })
    @interface ListItemType {
    }

    static final int LIST_ITEM_GROUP_BEGIN = 0;  // Group header
    static final int LIST_ITEM_REGULAR = 1;
    static final int LIST_ITEM_REGULAR_ACTION = 2;
    static final int LIST_ITEM_INLINE = 3;

    @ListItemType
    public final int type;

    @Nullable
    private CharSequence mTitle;
    @Nullable
    private CharSequence mSubtitle;
    // Fork (白い熊, 2026-12-30): every row has an icon, coloured by a role of the palette.
    @DrawableRes
    private int mIconRes;
    @NonNull
    private String mIconRole = ForkPalette.ICON_VIEW;
    @Nullable
    private View.OnClickListener mOnActionClickListener;
    private boolean mIsSelectable;
    private boolean mIsMonospace;

    @NonNull
    public static ListItem newGroupStart(@Nullable CharSequence header) {
        ListItem listItem = new ListItem(LIST_ITEM_GROUP_BEGIN);
        listItem.mTitle = header;
        return listItem;
    }

    @NonNull
    public static ListItem newInlineItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem listItem = new ListItem(LIST_ITEM_INLINE);
        listItem.mIsSelectable = true;
        listItem.mTitle = title;
        listItem.mSubtitle = subtitle;
        return listItem;
    }

    @NonNull
    public static ListItem newRegularItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem listItem = new ListItem(LIST_ITEM_REGULAR);
        listItem.mTitle = title;
        listItem.mSubtitle = subtitle;
        return listItem;
    }

    @NonNull
    public static ListItem newSelectableRegularItem(@Nullable CharSequence title, @Nullable CharSequence subtitle) {
        ListItem listItem = new ListItem(LIST_ITEM_REGULAR);
        listItem.mIsSelectable = true;
        listItem.mTitle = title;
        listItem.mSubtitle = subtitle;
        return listItem;
    }

    @NonNull
    public static ListItem newSelectableRegularItem(@Nullable CharSequence title,
                                                    @Nullable CharSequence subtitle,
                                                    @Nullable View.OnClickListener actionListener) {
        ListItem listItem = new ListItem(LIST_ITEM_REGULAR_ACTION);
        listItem.mIsSelectable = true;
        listItem.mTitle = title;
        listItem.mSubtitle = subtitle;
        listItem.mOnActionClickListener = actionListener;
        return listItem;
    }

    public ListItem(int listType) {
        this.type = listType;
    }

    @Nullable
    public CharSequence getTitle() {
        return mTitle;
    }

    public void setTitle(@Nullable CharSequence title) {
        this.mTitle = title;
    }

    @Nullable
    public CharSequence getSubtitle() {
        return mSubtitle;
    }

    public void setSubtitle(@Nullable CharSequence subtitle) {
        this.mSubtitle = subtitle;
    }

    @NonNull
    public ListItem icon(@DrawableRes int iconRes, @NonNull String role) {
        mIconRes = iconRes;
        mIconRole = role;
        return this;
    }

    @DrawableRes
    public int getIconRes() {
        return mIconRes;
    }

    @NonNull
    public String getIconRole() {
        return mIconRole;
    }

    @Nullable
    public View.OnClickListener getOnActionClickListener() {
        return mOnActionClickListener;
    }

    public void setOnActionClickListener(@Nullable View.OnClickListener onActionClickListener) {
        this.mOnActionClickListener = onActionClickListener;
    }

    public boolean isMonospace() {
        return mIsMonospace;
    }

    public void setMonospace(boolean monospace) {
        mIsMonospace = monospace;
    }

    public boolean isSelectable() {
        return mIsSelectable;
    }

    public void setSelectable(boolean selectable) {
        mIsSelectable = selectable;
    }

    @NonNull
    @Override
    public String toString() {
        return "ListItem{" +
                "type=" + type +
                ", title='" + mTitle + '\'' +
                ", subtitle='" + mSubtitle + '\'' +
                '}';
    }
}