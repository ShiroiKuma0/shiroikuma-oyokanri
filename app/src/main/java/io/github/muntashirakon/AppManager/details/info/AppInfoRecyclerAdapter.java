// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details.info;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Objects;

import io.github.muntashirakon.AppManager.utils.ForkPalette;

import static io.github.muntashirakon.AppManager.details.info.ListItem.LIST_ITEM_GROUP_BEGIN;
import static io.github.muntashirakon.AppManager.details.info.ListItem.LIST_ITEM_INLINE;
import static io.github.muntashirakon.AppManager.details.info.ListItem.LIST_ITEM_REGULAR_ACTION;

/**
 * Fork (白い熊, 2026-12-30): the rows are built here in the black-yellow look ({@link AppInfoLook})
 * instead of upstream's Material preference cards. A row with an action is a pill that carries the
 * action, its value beneath; a row without one is a bold label and its value; a short value stands
 * beside its label. The box around a group is drawn by {@link AppInfoGroupDecoration}.
 */
class AppInfoRecyclerAdapter extends ListAdapter<ListItem, AppInfoRecyclerAdapter.ViewHolder> {
    /** From the edge of the page to a row: the group's box and the air inside it. */
    private static final float ROW_MARGIN_DP = 14f;
    private static final float ROW_PAD_V_DP = 3f;
    /** The label column of the short rows, so that their values stand under one another. */
    private static final float INLINE_LABEL_DP = 184f;

    private static final DiffUtil.ItemCallback<ListItem> DIFF_CALLBACK = new DiffUtil.ItemCallback<ListItem>() {
        @Override
        public boolean areItemsTheSame(@NonNull ListItem oldItem, @NonNull ListItem newItem) {
            // Check only type and title
            if (oldItem.type != newItem.type) {
                return false;
            }
            return Objects.equals(oldItem.getTitle(), newItem.getTitle());
        }

        @Override
        public boolean areContentsTheSame(@NonNull ListItem oldItem, @NonNull ListItem newItem) {
            // An action belongs to the values it was made with, so a row that has one is bound again.
            return oldItem.getOnActionClickListener() == null && newItem.getOnActionClickListener() == null
                    && Objects.equals(oldItem.getSubtitle(), newItem.getSubtitle())
                    && oldItem.isSelectable() == newItem.isSelectable()
                    && oldItem.isMonospace() == newItem.isMonospace()
                    && oldItem.getIconRes() == newItem.getIconRes()
                    && Objects.equals(oldItem.getIconRole(), newItem.getIconRole());
        }
    };

    AppInfoRecyclerAdapter() {
        super(DIFF_CALLBACK);
    }

    @Override
    @ListItem.ListItemType
    public int getItemViewType(int position) {
        return getItem(position).type;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, @ListItem.ListItemType int viewType) {
        Context context = parent.getContext();
        LinearLayoutCompat row = new LinearLayoutCompat(context);
        boolean inline = viewType == LIST_ITEM_INLINE;
        row.setOrientation(inline ? LinearLayoutCompat.HORIZONTAL : LinearLayoutCompat.VERTICAL);
        row.setBaselineAligned(false);
        row.setGravity(inline ? Gravity.CENTER_VERTICAL | Gravity.START : Gravity.START);
        int padV = viewType == LIST_ITEM_GROUP_BEGIN ? 0 : AppInfoLook.px(context, ROW_PAD_V_DP);
        row.setPadding(0, padV, 0, padV);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        int margin = AppInfoLook.px(context, ROW_MARGIN_DP);
        lp.setMargins(margin, 0, margin, 0);
        row.setLayoutParams(lp);
        TextView title = new AppCompatTextView(context);
        TextView value = null;
        row.addView(title, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (inline) {
            title.setMinimumWidth(AppInfoLook.px(context, INLINE_LABEL_DP));
        }
        if (viewType != LIST_ITEM_GROUP_BEGIN) {
            value = new AppCompatTextView(context);
            LinearLayoutCompat.LayoutParams vlp;
            if (inline) {
                vlp = new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                vlp.setMarginStart(AppInfoLook.px(context, 12));
            } else {
                vlp = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                vlp.topMargin = AppInfoLook.px(context, 2);
            }
            row.addView(value, vlp);
        }
        return new ViewHolder(row, title, value);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ListItem item = getItem(position);
        CharSequence title = item.getTitle() != null ? item.getTitle() : "";
        int iconColor = ForkPalette.get(holder.title.getContext(), item.getIconRole());
        if (item.type == LIST_ITEM_GROUP_BEGIN) {
            AppInfoLook.heading(holder.title, title);
            AppInfoLook.icon(holder.title, item.getIconRes(), iconColor);
            return;
        }
        if (item.type == LIST_ITEM_REGULAR_ACTION && item.getOnActionClickListener() != null) {
            AppInfoLook.pill(holder.title, title, AppInfoLook.LABEL_SP, true);
            holder.title.setOnClickListener(item.getOnActionClickListener());
        } else {
            AppInfoLook.label(holder.title, title);
            holder.title.setBackground(null);
            holder.title.setOnClickListener(null);
            holder.title.setClickable(false);
            holder.title.setFocusable(false);
        }
        AppInfoLook.icon(holder.title, item.getIconRes(), iconColor);
        AppInfoLook.value(holder.value, item.getSubtitle(), item.isMonospace(), item.isSelectable());
        if (item.type != LIST_ITEM_INLINE) {
            holder.value.setPaddingRelative(AppInfoLook.textStart(holder.title), 0, 0, 0);
        }
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView title;
        /** Null in a group's heading only. */
        final TextView value;

        ViewHolder(@NonNull LinearLayoutCompat row, @NonNull TextView title, TextView value) {
            super(row);
            this.title = title;
            this.value = value;
        }
    }
}
