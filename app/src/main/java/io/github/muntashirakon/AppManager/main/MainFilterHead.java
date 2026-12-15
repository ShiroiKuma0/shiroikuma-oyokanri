// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

import android.content.Intent;
import android.text.TextUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.PopupMenu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.filterlook.FilterHead;
import io.github.muntashirakon.AppManager.filterlook.FilterLookPrefs;
import io.github.muntashirakon.AppManager.filterlook.FilterModel;
import io.github.muntashirakon.AppManager.filterlook.FilterStyle;
import io.github.muntashirakon.AppManager.main.lens.BackupsLens;
import io.github.muntashirakon.AppManager.main.lens.SisterAppsLens;
import io.github.muntashirakon.AppManager.main.lens.SnoopingLens;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.profiles.ProfileManager;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.settings.Ops;
import io.github.muntashirakon.AppManager.users.UserInfo;
import io.github.muntashirakon.AppManager.users.Users;
import io.github.muntashirakon.AppManager.utils.MenuPills;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

/**
 * Fork (白い熊, 2026-12-15): the main list's filters in the filter look of the black-yellow skill
 * ({@link FilterHead}). It replaces the bare icon row of the top bar (filter, clear filters, sort),
 * the filter sheet ({@code MainListOptions}), the sort dropdown and the pill shelf (白い熊's choice
 * 2.1 of 2026-12-15):
 *
 * <ul>
 * <li>the share bar and “State”: User / System (白い熊: 1.1);</li>
 * <li>族: the sister-apps filter;</li>
 * <li>“Condition”, “Has”: the filter flags; “Profiles”: one chip per profile, off → in → not in;</li>
 * <li>“View”: the 保存一覧 and 盗み見 lenses (they used to be shelf pills);</li>
 * <li>“Saved”: the shelf's saved views — a tap applies the whole view, the lit one is the view in
 * force; held, a saved view offers rename / update / remove; “Save this view” adds one;</li>
 * <li>“Users” where the phone has more than one; “Sort by” last.</li>
 * </ul>
 *
 * <p>Monitor, battery history, app usage and the column layout stay as icons at the right of the
 * search field (白い熊: 4.2, “Keep all”); every other action is behind the ⋮.
 *
 * <p>Group and chip ids are the wire format of the stored order and pins: never rename one.
 */
final class MainFilterHead implements FilterHead.Listener {
    static final String SCREEN = "main";
    private static final String G_CONDITION = "condition";
    private static final String G_HAS = "has";
    private static final String G_PROFILES = "profiles";
    private static final String G_VIEW = "view";
    private static final String G_SAVED = "saved";
    private static final String G_USERS = "users";
    private static final String G_SORT = "sort";
    private static final String S_USER = "user";
    private static final String S_SYSTEM = "system";
    private static final String CHIP_SAVE = "+save";

    private static final class Flag {
        final int flag;
        @StringRes
        final int label;
        @DrawableRes
        final int icon;
        final String colorKey;
        final boolean rootOnly;

        Flag(int flag, int label, int icon, String colorKey, boolean rootOnly) {
            this.flag = flag;
            this.label = label;
            this.icon = icon;
            this.colorKey = colorKey;
            this.rootOnly = rootOnly;
        }
    }

    private static final Map<String, Flag> CONDITION = new LinkedHashMap<>();
    private static final Map<String, Flag> HAS = new LinkedHashMap<>();

    static {
        CONDITION.put("frozen", new Flag(MainListOptions.FILTER_FROZEN_APPS, R.string.fl_main_frozen, R.drawable.ic_snowflake, FilterStyle.LIGHT_BLUE, false));
        CONDITION.put("unfrozen", new Flag(MainListOptions.FILTER_UNFROZEN_APPS, R.string.fl_main_unfrozen, R.drawable.ic_snowflake_off, FilterStyle.BLUE, false));
        CONDITION.put("running", new Flag(MainListOptions.FILTER_RUNNING_APPS, R.string.fl_main_running, R.drawable.ic_play_arrow, FilterStyle.GREEN, false));
        CONDITION.put("stopped", new Flag(MainListOptions.FILTER_STOPPED_APPS, R.string.fl_main_stopped, R.drawable.ic_stop, FilterStyle.RED, false));
        CONDITION.put("installed", new Flag(MainListOptions.FILTER_INSTALLED_APPS, R.string.fl_main_installed, R.drawable.ic_get_app, FilterStyle.GREEN, false));
        CONDITION.put("uninstalled", new Flag(MainListOptions.FILTER_UNINSTALLED_APPS, R.string.fl_main_uninstalled, R.drawable.ic_trash_can, FilterStyle.ORANGE, false));
        HAS.put("backups", new Flag(MainListOptions.FILTER_APPS_WITH_BACKUPS, R.string.fl_main_with_backups, R.drawable.ic_backup_restore, FilterStyle.ORANGE, false));
        HAS.put("no_backups", new Flag(MainListOptions.FILTER_APPS_WITHOUT_BACKUPS, R.string.fl_main_without_backups, R.drawable.ic_backup_restore, FilterStyle.RED, false));
        HAS.put("outdated", new Flag(MainListOptions.FILTER_APPS_WITH_OUTDATED_BACKUPS, R.string.fl_main_outdated_backups, R.drawable.ic_history, FilterStyle.ORANGE, false));
        HAS.put("rules", new Flag(MainListOptions.FILTER_APPS_WITH_RULES, R.string.fl_main_with_rules, R.drawable.ic_block, FilterStyle.ROSE, false));
        HAS.put("notes", new Flag(MainListOptions.FILTER_APPS_WITH_NOTES, R.string.fl_main_with_notes, R.drawable.ic_note_24dp, FilterStyle.LIGHT_BLUE, false));
        HAS.put("activities", new Flag(MainListOptions.FILTER_APPS_WITH_ACTIVITIES, R.string.fl_main_with_activities, R.drawable.ic_tab, FilterStyle.BASE, false));
        HAS.put("splits", new Flag(MainListOptions.FILTER_APPS_WITH_SPLITS, R.string.fl_main_with_splits, R.drawable.ic_content_cut, FilterStyle.BASE, false));
        HAS.put("keystore", new Flag(MainListOptions.FILTER_APPS_WITH_KEYSTORE, R.string.fl_main_with_keystore, R.drawable.ic_shield_key, FilterStyle.VIOLET, true));
        HAS.put("saf", new Flag(MainListOptions.FILTER_APPS_WITH_SAF, R.string.fl_main_with_saf, R.drawable.ic_folder, FilterStyle.VIOLET, true));
        HAS.put("ssaid", new Flag(MainListOptions.FILTER_APPS_WITH_SSAID, R.string.fl_main_with_ssaid, R.drawable.ic_phone_android, FilterStyle.VIOLET, true));
    }

    @NonNull
    private final MainActivity mActivity;
    @NonNull
    private final MainViewModel mViewModel;
    @NonNull
    final FilterHead head;
    @NonNull
    private final AdvancedSearchView mSearchView;
    private final List<String> mProfiles = new ArrayList<>();
    private final List<UserInfo> mUsers = new ArrayList<>();
    private boolean mRoot;
    private int mFound = -1;

    MainFilterHead(@NonNull MainActivity activity, @NonNull MainViewModel viewModel,
                   @NonNull AdvancedSearchView searchView) {
        mActivity = activity;
        mViewModel = viewModel;
        mSearchView = searchView;
        head = new FilterHead(activity, SCREEN);
        head.setField(searchView);
        head.setListener(this);
        head.addEndIcon(R.drawable.ic_monitor, activity.getString(R.string.monitor_title), v ->
                activity.startActivity(new Intent(activity,
                        io.github.muntashirakon.AppManager.processreaper.ProcessMonitorActivity.class)));
        head.addEndIcon(R.drawable.ic_battery_history, activity.getString(R.string.battery_title), v ->
                activity.startActivity(new Intent(activity,
                        io.github.muntashirakon.AppManager.battery.BatteryUsageActivity.class)));
        if (FeatureController.isUsageAccessEnabled()) {
            head.addEndIcon(R.drawable.ic_data_usage, activity.getString(R.string.app_usage), v ->
                    activity.startActivity(new Intent(activity,
                            io.github.muntashirakon.AppManager.usage.AppUsageActivity.class)));
        }
        head.addEndIcon(R.drawable.ic_grid_3x3, activity.getString(R.string.list_layout), v ->
                activity.showLayoutPicker());
        View more = head.setOverflow(this::showOverflow);
        // As the top bar's ⋮ did: held, it opens the 白い熊 応用管理 UI page.
        more.setOnLongClickListener(v -> {
            activity.startActivity(io.github.muntashirakon.AppManager.fonts.UiSettingsActivity.getIntent(activity));
            return true;
        });
        reloadLists();
    }

    /** Profiles and users, read on a worker — never in a lifecycle callback (rule 3). */
    void reloadLists() {
        ThreadUtils.postOnBackgroundThread(() -> {
            List<String> names = new ArrayList<>();
            try {
                names.addAll(ProfileManager.getProfileNames());
            } catch (Throwable ignore) {
            }
            Collections.sort(names);
            List<UserInfo> users = new ArrayList<>();
            try {
                users.addAll(Users.getUsers());
            } catch (Throwable ignore) {
            }
            boolean root;
            try {
                root = Ops.isWorkingUidRoot();
            } catch (Throwable t) {
                root = false;
            }
            final boolean fRoot = root;
            ThreadUtils.postOnMainThread(() -> {
                mProfiles.clear();
                mProfiles.addAll(names);
                mUsers.clear();
                mUsers.addAll(users);
                mRoot = fRoot;
                refresh();
            });
        });
    }

    void setFound(int found) {
        mFound = found;
        refresh();
    }

    // ---------------------------------------------------------------- the model

    void refresh() {
        head.setModel(build());
    }

    @NonNull
    private FilterModel build() {
        MainActivity a = mActivity;
        MainViewModel vm = mViewModel;
        FilterModel m = new FilterModel();
        int flags = vm.getFilterFlags();
        m.found = mFound;
        m.total = vm.getApplicationItemCount();
        m.queryOn = !TextUtils.isEmpty(vm.getSearchQuery());
        m.allColor = FilterStyle.color(a, FilterStyle.BASE);
        m.states.add(new FilterModel.State(S_USER, a.getString(R.string.fl_main_user), R.drawable.ic_fl_person,
                FilterStyle.color(a, FilterStyle.GREEN), vm.getUserCount()));
        m.states.add(new FilterModel.State(S_SYSTEM, a.getString(R.string.fl_main_system), R.drawable.ic_android,
                FilterStyle.color(a, FilterStyle.BLUE), vm.getSystemCount()));
        if ((flags & MainListOptions.FILTER_USER_APPS) != 0 && (flags & MainListOptions.FILTER_SYSTEM_APPS) == 0) {
            m.chosenState = S_USER;
        } else if ((flags & MainListOptions.FILTER_SYSTEM_APPS) != 0 && (flags & MainListOptions.FILTER_USER_APPS) == 0) {
            m.chosenState = S_SYSTEM;
        }
        m.sisterShown = true;
        m.sisterOn = (flags & MainListOptions.FILTER_SISTER_APPS) != 0 || vm.isFilterLensOn(SisterAppsLens.ID);

        int gi = 0;
        m.groups.add(flagGroup(G_CONDITION, R.string.fl_main_group_condition, R.drawable.ic_snowflake, gi++,
                CONDITION, flags));
        m.groups.add(flagGroup(G_HAS, R.string.fl_main_group_has, R.drawable.ic_package, gi++, HAS, flags));

        if (!mProfiles.isEmpty()) {
            FilterModel.Group g = new FilterModel.Group(G_PROFILES, a.getString(R.string.profiles),
                    R.drawable.ic_file_document_multiple, FilterHead.groupColor(a, gi++));
            Set<String> inc = vm.getProfileFiltersInclude();
            Set<String> exc = vm.getProfileFiltersExclude();
            int ink = FilterStyle.color(a, FilterStyle.VIOLET);
            for (String name : mProfiles) {
                FilterModel.Chip c = new FilterModel.Chip("p:" + name, name, R.drawable.ic_file_document, ink);
                if (inc.contains(name)) {
                    c.on = FilterModel.Chip.ON;
                    c.tokenLabel = "∈ " + name;
                    c.chipLabel = "∈ " + name;
                } else if (exc.contains(name)) {
                    c.on = FilterModel.Chip.NEGATED;
                    c.tokenLabel = "∉ " + name;
                    c.chipLabel = "∉ " + name;
                }
                c.help = a.getString(R.string.fl_main_profile_help, name);
                g.add(c);
            }
            m.groups.add(g);
        }

        FilterModel.Group view = new FilterModel.Group(G_VIEW, a.getString(R.string.fl_main_group_view),
                R.drawable.ic_eye, FilterHead.groupColor(a, gi++));
        String lens = vm.getLensId();
        view.add(new FilterModel.Chip(BackupsLens.ID, a.getString(R.string.screen_backups), R.drawable.ic_backup_restore,
                FilterStyle.color(a, FilterStyle.ORANGE)).on(BackupsLens.ID.equals(lens))
                .help(a.getString(R.string.fl_main_lens_backups_help)));
        view.add(new FilterModel.Chip(SnoopingLens.ID, a.getString(R.string.screen_snooping), R.drawable.ic_cctv_off,
                FilterStyle.color(a, FilterStyle.ROSE)).on(SnoopingLens.ID.equals(lens))
                .help(a.getString(R.string.fl_main_lens_snooping_help)));
        m.groups.add(view);

        FilterModel.Group saved = new FilterModel.Group(G_SAVED, a.getString(R.string.fl_main_group_saved),
                R.drawable.ic_fl_bookmark, FilterHead.groupColor(a, gi++));
        saved.actions = true;
        ShelfPrefs.ViewState now = currentViewState();
        int savedInk = FilterStyle.color(a, FilterStyle.BASE);
        for (ShelfPrefs.Pill pill : ShelfPrefs.load(a)) {
            if (pill.isScreen()) continue;
            FilterModel.Chip c = new FilterModel.Chip("v:" + pill.id, pill.name, R.drawable.ic_fl_bookmark, savedInk);
            c.action = true;
            c.on = matches(ShelfPrefs.ViewState.fromJson(pill.payload), now) ? FilterModel.Chip.ON
                    : FilterModel.Chip.OFF;
            c.help = a.getString(R.string.fl_main_saved_help, pill.name);
            saved.add(c);
        }
        FilterModel.Chip save = new FilterModel.Chip(CHIP_SAVE, a.getString(R.string.shelf_save_current_view),
                R.drawable.ic_add, savedInk);
        save.action = true;
        save.pinnable = false;
        save.movable = false;
        save.help = a.getString(R.string.fl_main_save_help);
        saved.add(save);
        m.groups.add(saved);

        if (mUsers.size() > 1) {
            FilterModel.Group users = new FilterModel.Group(G_USERS, a.getString(R.string.fl_main_group_users),
                    R.drawable.ic_fl_people, FilterHead.groupColor(a, gi++));
            int[] sel = vm.getSelectedUsers();
            for (UserInfo u : mUsers) {
                FilterModel.Chip c = new FilterModel.Chip("u:" + u.id, u.toLocalizedString(a), R.drawable.ic_fl_person,
                        FilterStyle.color(a, FilterStyle.LIGHT_BLUE));
                boolean on = false;
                if (sel != null) for (int id : sel) if (id == u.id) on = true;
                c.on(on);
                users.add(c);
            }
            m.groups.add(users);
        }

        FilterModel.Group sort = new FilterModel.Group(G_SORT, a.getString(R.string.fl_group_sort), R.drawable.ic_sort,
                FilterStyle.color(a, FilterStyle.BASE));
        sort.sort = true;
        sort.defaultChip = String.valueOf(MainListOptions.SORT_BY_APP_LABEL);
        sort.reversed = vm.isReverseSort();
        int sortBy = vm.getSortBy();
        int base = FilterStyle.color(a, FilterStyle.BASE);
        for (Map.Entry<Integer, Integer> e : MainListOptions.sortIdLocaleMap().entrySet()) {
            String label = a.getString(e.getValue());
            FilterModel.Chip c = new FilterModel.Chip(String.valueOf(e.getKey()), label, 0, base);
            if (e.getKey() == sortBy) {
                c.on = FilterModel.Chip.ON;
                String arrow = a.getString(sort.reversed ? R.string.fl_sort_reversed : R.string.fl_sort_forward, label);
                c.chipLabel = arrow;
                c.tokenLabel = arrow;
            }
            sort.add(c);
        }
        m.groups.add(sort);

        m.defaultPins.add(FilterLookPrefs.pin(G_CONDITION, "frozen"));
        m.defaultPins.add(FilterLookPrefs.pin(G_CONDITION, "running"));
        m.defaultPins.add(FilterLookPrefs.pin(G_HAS, "backups"));
        return m;
    }

    @NonNull
    private FilterModel.Group flagGroup(@NonNull String id, @StringRes int label, @DrawableRes int icon, int index,
                                        @NonNull Map<String, Flag> table, int flags) {
        FilterModel.Group g = new FilterModel.Group(id, mActivity.getString(label), icon,
                FilterHead.groupColor(mActivity, index));
        for (Map.Entry<String, Flag> e : table.entrySet()) {
            Flag f = e.getValue();
            if (f.rootOnly && !mRoot && (flags & f.flag) == 0) continue;
            g.add(new FilterModel.Chip(e.getKey(), mActivity.getString(f.label), f.icon,
                    FilterStyle.color(mActivity, f.colorKey)).on((flags & f.flag) != 0));
        }
        return g;
    }

    @NonNull
    ShelfPrefs.ViewState currentViewState() {
        return new ShelfPrefs.ViewState(
                mViewModel.getFilterFlags(),
                mViewModel.getSortBy(),
                mViewModel.isReverseSort(),
                new LinkedHashSet<>(mViewModel.getProfileFiltersInclude()),
                new LinkedHashSet<>(mViewModel.getProfileFiltersExclude()),
                mViewModel.getSearchQuery(),
                mViewModel.getSearchType());
    }

    /** Whether a saved view is the one in force: its filters, profiles and text — and its sort, if it keeps one. */
    private static boolean matches(@NonNull ShelfPrefs.ViewState saved, @NonNull ShelfPrefs.ViewState now) {
        if (saved.filterFlags != now.filterFlags) return false;
        if (!saved.profilesInclude.equals(now.profilesInclude)) return false;
        if (!saved.profilesExclude.equals(now.profilesExclude)) return false;
        String q1 = saved.query == null ? "" : saved.query.toLowerCase(java.util.Locale.ROOT);
        String q2 = now.query == null ? "" : now.query.toLowerCase(java.util.Locale.ROOT);
        if (!q1.equals(q2)) return false;
        if (saved.savesSort && (saved.sortBy != now.sortBy || saved.reverseSort != now.reverseSort)) return false;
        return saved.isNarrowing() || saved.savesSort;
    }

    // ---------------------------------------------------------------- the listener

    @Override
    public void onClearAll() {
        mViewModel.clearAllFilters();
        mSearchView.setQuery("", false);
        mActivity.showProgressIndicator(true);
        refresh();
    }

    @Override
    public void onState(@Nullable String stateId) {
        int flags = mViewModel.getFilterFlags() & ~(MainListOptions.FILTER_USER_APPS | MainListOptions.FILTER_SYSTEM_APPS);
        if (S_USER.equals(stateId)) flags |= MainListOptions.FILTER_USER_APPS;
        else if (S_SYSTEM.equals(stateId)) flags |= MainListOptions.FILTER_SYSTEM_APPS;
        mViewModel.setFilterFlags(flags);
        refresh();
    }

    @Override
    public void onSister(boolean on) {
        int flags = mViewModel.getFilterFlags();
        flags = on ? flags | MainListOptions.FILTER_SISTER_APPS : flags & ~MainListOptions.FILTER_SISTER_APPS;
        if (!on && mViewModel.isFilterLensOn(SisterAppsLens.ID)) mViewModel.toggleFilterLens(SisterAppsLens.ID);
        mViewModel.setFilterFlags(flags);
        refresh();
    }

    @Override
    public void onChip(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        switch (group.id) {
            case G_CONDITION:
            case G_HAS: {
                Flag f = (G_CONDITION.equals(group.id) ? CONDITION : HAS).get(chip.id);
                if (f == null) return;
                int flags = mViewModel.getFilterFlags();
                if ((flags & f.flag) != 0 && flipToCounterpart(group.id, chip.id)) return;
                mViewModel.setFilterFlags((flags & f.flag) != 0 ? flags & ~f.flag : flags | f.flag);
                break;
            }
            case G_PROFILES: {
                String name = chip.id.substring(2);
                Set<String> inc = new LinkedHashSet<>(mViewModel.getProfileFiltersInclude());
                Set<String> exc = new LinkedHashSet<>(mViewModel.getProfileFiltersExclude());
                if (inc.contains(name)) {
                    inc.remove(name);
                    exc.add(name);
                } else if (exc.contains(name)) {
                    exc.remove(name);
                } else {
                    inc.add(name);
                }
                mViewModel.setProfileFilters(inc, exc);
                break;
            }
            case G_VIEW:
                mActivity.showProgressIndicator(true);
                mViewModel.setLens(chip.id.equals(mViewModel.getLensId()) ? null : chip.id);
                mActivity.invalidateOptionsMenu();
                break;
            case G_SAVED:
                if (CHIP_SAVE.equals(chip.id)) {
                    saveCurrentView();
                    return;
                }
                applySaved(chip);
                break;
            case G_USERS: {
                int id = Integer.parseInt(chip.id.substring(2));
                int[] sel = mViewModel.getSelectedUsers();
                List<Integer> now = new ArrayList<>();
                if (sel != null) for (int u : sel) now.add(u);
                if (now.contains(id)) now.remove(Integer.valueOf(id));
                else now.add(id);
                if (now.isEmpty() || now.size() == mUsers.size()) {
                    mViewModel.setSelectedUsers(null);
                } else {
                    int[] arr = new int[now.size()];
                    for (int i = 0; i < arr.length; i++) arr[i] = now.get(i);
                    mViewModel.setSelectedUsers(arr);
                }
                break;
            }
            case G_SORT: {
                int id = Integer.parseInt(chip.id);
                if (id == mViewModel.getSortBy()) mViewModel.setReverseSort(!mViewModel.isReverseSort());
                else mViewModel.setSortBy(id);
                break;
            }
            default:
                return;
        }
        refresh();
    }

    // Fork (白い熊, 2026-12-15): a lit chip of a pair, tapped (in the fold-under or as a token),
    // turns into its counterpart — Frozen ↔ Unfrozen and the like; only its ✕ switches it off.
    private static final Map<String, String> COUNTERPART = new HashMap<String, String>() {{
        put("frozen", "unfrozen");
        put("unfrozen", "frozen");
        put("running", "stopped");
        put("stopped", "running");
        put("installed", "uninstalled");
        put("uninstalled", "installed");
        put("backups", "no_backups");
        put("no_backups", "backups");
    }};

    /** Switch a lit flag to its counterpart; false when the chip has none. */
    private boolean flipToCounterpart(@NonNull String groupId, @NonNull String chipId) {
        String other = COUNTERPART.get(chipId);
        Map<String, Flag> table = G_CONDITION.equals(groupId) ? CONDITION : HAS;
        Flag f = table.get(chipId);
        Flag o = other != null ? table.get(other) : null;
        if (f == null || o == null) return false;
        mViewModel.setFilterFlags((mViewModel.getFilterFlags() & ~f.flag) | o.flag);
        refresh();
        return true;
    }

    @Override
    public boolean onTokenTapped(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        switch (group.id) {
            case G_CONDITION:
            case G_HAS:
                return flipToCounterpart(group.id, chip.id);
            case G_PROFILES: {
                String name = chip.id.substring(2);
                Set<String> inc = new LinkedHashSet<>(mViewModel.getProfileFiltersInclude());
                Set<String> exc = new LinkedHashSet<>(mViewModel.getProfileFiltersExclude());
                if (inc.remove(name)) exc.add(name);
                else if (exc.remove(name)) inc.add(name);
                else return false;
                mViewModel.setProfileFilters(inc, exc);
                refresh();
                return true;
            }
            default:
                return false;
        }
    }

    @Override
    public void onTokenRemoved(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        switch (group.id) {
            case G_PROFILES: {
                String name = chip.id.substring(2);
                Set<String> inc = new LinkedHashSet<>(mViewModel.getProfileFiltersInclude());
                Set<String> exc = new LinkedHashSet<>(mViewModel.getProfileFiltersExclude());
                inc.remove(name);
                exc.remove(name);
                mViewModel.setProfileFilters(inc, exc);
                break;
            }
            case G_VIEW:
                mViewModel.setLens(null);
                mActivity.invalidateOptionsMenu();
                break;
            case G_USERS:
                mViewModel.setSelectedUsers(null);
                break;
            case G_CONDITION:
            case G_HAS: {
                Flag f = (G_CONDITION.equals(group.id) ? CONDITION : HAS).get(chip.id);
                if (f != null) mViewModel.setFilterFlags(mViewModel.getFilterFlags() & ~f.flag);
                break;
            }
            case G_SORT:
                if (mViewModel.isReverseSort()) mViewModel.setReverseSort(false);
                mViewModel.setSortBy(MainListOptions.SORT_BY_APP_LABEL);
                break;
            default:
                onChip(group, chip);
                return;
        }
        refresh();
    }

    @Override
    public boolean onChipHeld(@NonNull FilterModel.Group group, @NonNull FilterModel.Chip chip) {
        if (!G_SAVED.equals(group.id) || CHIP_SAVE.equals(chip.id)) return false;
        ShelfPrefs.Pill pill = pill(chip.id.substring(2));
        if (pill == null) return false;
        mActivity.showShelfPillMenu(pill);
        return true;
    }

    @Nullable
    private ShelfPrefs.Pill pill(@NonNull String id) {
        for (ShelfPrefs.Pill p : ShelfPrefs.load(mActivity)) if (p.id.equals(id)) return p;
        return null;
    }

    /** A saved view: applied whole; the one in force is taken off again, back to the plain list. */
    private void applySaved(@NonNull FilterModel.Chip chip) {
        ShelfPrefs.Pill pill = pill(chip.id.substring(2));
        if (pill == null) return;
        mViewModel.setLens(null);
        if (chip.on != FilterModel.Chip.OFF) {
            mViewModel.applyView(0, mViewModel.getSortBy(), mViewModel.isReverseSort(),
                    Collections.emptySet(), Collections.emptySet(), null, AdvancedSearchView.SEARCH_TYPE_CONTAINS);
            mSearchView.setQuery("", false);
            return;
        }
        ShelfPrefs.ViewState state = ShelfPrefs.ViewState.fromJson(pill.payload);
        int sortBy = state.savesSort ? state.sortBy : mViewModel.getSortBy();
        boolean reverse = state.savesSort ? state.reverseSort : mViewModel.isReverseSort();
        mViewModel.applyView(state.filterFlags, sortBy, reverse, state.profilesInclude, state.profilesExclude,
                state.query, state.queryType);
        mSearchView.setQuery(state.query == null ? "" : state.query, false);
    }

    private void saveCurrentView() {
        mActivity.promptShelfName(mActivity.getString(R.string.shelf_new_view), name -> {
            ShelfPrefs.add(mActivity, ShelfPrefs.newView(name, currentViewState().withSavesSort(true)));
            refresh();
        });
    }

    // ---------------------------------------------------------------- the ⋮

    private void showOverflow(@NonNull View anchor) {
        PopupMenu popup = new PopupMenu(mActivity, anchor);
        Menu menu = popup.getMenu();
        mActivity.getMenuInflater().inflate(R.menu.activity_main_actions, menu);
        // What stands as an icon beside the field, and what the filter look replaced, is not here.
        for (int id : new int[]{R.id.action_process_monitor, R.id.action_battery_history, R.id.action_app_usage,
                R.id.action_layout_columns, R.id.action_list_options, R.id.action_clear_filters, R.id.action_sort,
                R.id.action_instructions}) {
            MenuItem item = menu.findItem(id);
            if (item != null) item.setVisible(false);
        }
        MenuItem updater = menu.findItem(R.id.action_apk_updater);
        if (updater != null) updater.setVisible(mActivity.isApkUpdaterEnabled());
        MenuItem clean = menu.findItem(R.id.action_clean_backups);
        if (clean != null) clean.setVisible(BackupsLens.ID.equals(mViewModel.getLensId()));
        popup.setOnMenuItemClickListener(mActivity::onOptionsItemSelected);
        MenuPills.show(popup, anchor);
    }

    static boolean same(@Nullable Object a, @Nullable Object b) {
        return Objects.equals(a, b);
    }
}
