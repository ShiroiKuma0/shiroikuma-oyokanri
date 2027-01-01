// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.filterlook;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Fork (白い熊, 2026-12-15): what one screen's filters are at this moment — handed to
 * {@link FilterHead#setModel} after every change, which redraws the head from it. The screen owns
 * the state; the head owns only the look, the order and the pins.
 *
 * <p>Parts are used where they have a meaning: no {@link #states} means no share bar and no
 * “State” line; {@link #sisterShown} false means no 族; {@link #total} below zero means the count
 * shows the found number alone.
 */
public final class FilterModel {

    /** One exclusive state: every item is in exactly one. */
    public static final class State {
        @NonNull
        public final String id;
        @NonNull
        public final CharSequence label;
        @DrawableRes
        public final int icon;
        @ColorInt
        public final int color;
        public final int count;

        public State(@NonNull String id, @NonNull CharSequence label, @DrawableRes int icon, @ColorInt int color,
                     int count) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.color = color;
            this.count = count;
        }
    }

    /** One filter chip: a switch, a choice of a sort, a three-way profile filter, or an action. */
    public static final class Chip {
        public static final int OFF = 0;
        public static final int ON = 1;
        /** On, inverted: “not in” — the token says so with its own label. */
        public static final int NEGATED = 2;

        @NonNull
        public final String id;
        @NonNull
        public final CharSequence label;
        @DrawableRes
        public final int icon;
        @ColorInt
        public final int color;
        /** Below zero: no count is shown. */
        public int count = -1;
        public int on = OFF;
        /** The token's label when it differs from the chip's (a negated profile, a reversed sort). */
        @Nullable
        public CharSequence tokenLabel;
        /** The chip's label in the fold-under when it differs (the sort's arrow). */
        @Nullable
        public CharSequence chipLabel;
        /** What it does, for the held-and-let-go dialog. */
        @Nullable
        public CharSequence help;
        /** An action chip (a saved view, “Save this view”): never a token, lit only by {@link #on}. */
        public boolean action;
        /** Whether it may be carried up into the row. */
        public boolean pinnable = true;
        /** Whether it may be carried within its group. */
        public boolean movable = true;

        public Chip(@NonNull String id, @NonNull CharSequence label, @DrawableRes int icon, @ColorInt int color) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.color = color;
        }

        public Chip on(boolean on) {
            this.on = on ? ON : OFF;
            return this;
        }

        public Chip count(int count) {
            this.count = count;
            return this;
        }

        public Chip help(@Nullable CharSequence help) {
            this.help = help;
            return this;
        }
    }

    /** One line of the fold-under. */
    public static final class Group {
        @NonNull
        public final String id;
        @NonNull
        public final CharSequence label;
        @DrawableRes
        public final int icon;
        @ColorInt
        public final int color;
        public final List<Chip> chips = new ArrayList<>();
        /** The “Sort by” group: always last, its chosen chip is a token only when not the default. */
        public boolean sort;
        /** For a sort group: the chip that is the default order (no token while it is chosen). */
        @Nullable
        public String defaultChip;
        /** For a sort group: whether the chosen order runs the other way (then it is a token). */
        public boolean reversed;
        /** A group that is not a filter but a set of actions (saved views): never tokens, never counted. */
        public boolean actions;

        public Group(@NonNull String id, @NonNull CharSequence label, @DrawableRes int icon, @ColorInt int color) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.color = color;
        }

        @NonNull
        public Group add(@NonNull Chip chip) {
            chips.add(chip);
            return this;
        }

        @Nullable
        public Chip chosen() {
            for (Chip c : chips) if (c.on != Chip.OFF) return c;
            return null;
        }

        /** Whether this sort group's choice differs from the default. */
        public boolean sortIsOn() {
            Chip c = chosen();
            if (c == null) return false;
            return reversed || defaultChip == null || !defaultChip.equals(c.id);
        }
    }

    public final List<State> states = new ArrayList<>();
    /** The chosen state, or null for “All”. */
    @Nullable
    public String chosenState;
    /** The colour and icon of the “All” chip. */
    @ColorInt
    public int allColor;
    /** Fork (2026-12-31): what the line of the states is called, and its icon, where it is not “State”. */
    @Nullable
    public CharSequence stateLabel;
    @DrawableRes
    public int stateIcon;
    public boolean sisterShown;
    public boolean sisterOn;
    public final List<Group> groups = new ArrayList<>();
    public int found = -1;
    public int total = -1;
    /** Whether a search text narrows the list — it shows the clear-all ✕ as well. */
    public boolean queryOn;
    /** The pins a screen starts with: {@code FilterLookPrefs.pin(group, chip)}. */
    public final List<String> defaultPins = new ArrayList<>();

    @Nullable
    public State state(@Nullable String id) {
        if (id == null) return null;
        for (State s : states) if (s.id.equals(id)) return s;
        return null;
    }

    @Nullable
    public Group group(@NonNull String id) {
        for (Group g : groups) if (g.id.equals(id)) return g;
        return null;
    }

    public int statesTotal() {
        int t = 0;
        for (State s : states) t += Math.max(0, s.count);
        return t;
    }

    /** How many things are on — the fold button's badge. */
    public int onCount() {
        int n = 0;
        if (chosenState != null) n++;
        if (sisterShown && sisterOn) n++;
        for (Group g : groups) {
            if (g.actions) continue;
            if (g.sort) {
                if (g.sortIsOn()) n++;
                continue;
            }
            for (Chip c : g.chips) if (c.on != Chip.OFF && !c.action) n++;
        }
        return n;
    }
}
