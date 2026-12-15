// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.CallSuper;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.misc.AdvancedSearchView;
import io.github.muntashirakon.AppManager.misc.SearchViewDebouncer;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.AppManager.utils.appearance.ColorCodes;
import io.github.muntashirakon.view.ProgressIndicatorCompat;
import io.github.muntashirakon.widget.MaterialAlertView;
import io.github.muntashirakon.widget.RecyclerView;
import io.github.muntashirakon.widget.SwipeRefreshLayout;

public abstract class AppDetailsFragment extends Fragment implements SwipeRefreshLayout.OnRefreshListener, MenuProvider {
    @IntDef(value = {
            APP_INFO,
            ACTIVITIES,
            SERVICES,
            RECEIVERS,
            PROVIDERS,
            APP_OPS,
            USES_PERMISSIONS,
            PERMISSIONS,
            FEATURES,
            CONFIGURATIONS,
            SIGNATURES,
            SHARED_LIBRARIES,
            OVERLAYS,
            SNOOPING,
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface Property {
    }

    public static final int APP_INFO = 0;
    public static final int ACTIVITIES = 1;
    public static final int SERVICES = 2;
    public static final int RECEIVERS = 3;
    public static final int PROVIDERS = 4;
    public static final int APP_OPS = 5;
    public static final int USES_PERMISSIONS = 6;
    public static final int PERMISSIONS = 7;
    public static final int FEATURES = 8;
    public static final int CONFIGURATIONS = 9;
    public static final int SIGNATURES = 10;
    public static final int SHARED_LIBRARIES = 11;
    public static final int OVERLAYS = 12;
    /**
     * Fork: the anti-snooping tab. Appended at the end rather than inserted at
     * its display position (1, right after App info) on purpose — these constants
     * index the view model's per-property state, so renumbering them would
     * silently repoint every existing switch. Display order is decoupled by
     * {@code AppDetailsActivity.TAB_PROPERTIES}.
     */
    public static final int SNOOPING = 13;

    @IntDef(value = {
            SORT_BY_NAME,
            SORT_BY_BLOCKED,
            SORT_BY_TRACKERS,
            SORT_BY_APP_OP_VALUES,
            SORT_BY_DENIED_APP_OPS,
            SORT_BY_DANGEROUS_PERMS,
            SORT_BY_DENIED_PERMS,
            SORT_BY_PRIORITY,
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface SortOrder {
    }

    public static final int SORT_BY_NAME = 0;
    public static final int SORT_BY_BLOCKED = 1;
    public static final int SORT_BY_TRACKERS = 2;
    public static final int SORT_BY_APP_OP_VALUES = 3;
    public static final int SORT_BY_DENIED_APP_OPS = 4;
    public static final int SORT_BY_DANGEROUS_PERMS = 5;
    public static final int SORT_BY_DENIED_PERMS = 6;
    public static final int SORT_BY_PRIORITY = 7;

    public static final int[] sSortMenuItemIdsMap = {
            R.id.action_sort_by_name, R.id.action_sort_by_blocked_components,
            R.id.action_sort_by_tracker_components, R.id.action_sort_by_app_ops_values,
            R.id.action_sort_by_denied_app_ops, R.id.action_sort_by_dangerous_permissions,
            R.id.action_sort_by_denied_permissions, R.id.action_sort_by_priority};

    public static final String ARG_TYPE = "type";

    protected PackageManager packageManager;
    protected AppDetailsActivity activity;
    protected MaterialAlertView alertView;

    protected SwipeRefreshLayout swipeRefresh;
    protected LinearProgressIndicator progressIndicator;
    protected RecyclerView recyclerView;
    protected TextView emptyView;
    @Nullable
    protected AppDetailsViewModel viewModel;
    private SearchViewDebouncer mSearchDebouncer;

    protected int colorQueryStringHighlight;

    @CallSuper
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activity = (AppDetailsActivity) requireActivity();
        viewModel = new ViewModelProvider(activity).get(AppDetailsViewModel.class);
        packageManager = activity.getPackageManager();
        colorQueryStringHighlight = ColorCodes.getQueryStringHighlightColor(activity);
        mSearchDebouncer = new SearchViewDebouncer(SearchViewDebouncer.DELAY_STANDARD);
    }

    @Nullable
    @Override
    public final View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.pager_app_details, container, false);
    }

    @CallSuper
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        // Swipe refresh
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        swipeRefresh.setOnRefreshListener(this);
        recyclerView = view.findViewById(R.id.scrollView);
        recyclerView.setLayoutManager(UIUtils.getGridLayoutAt450Dp(activity));
        emptyView = view.findViewById(android.R.id.empty);
        recyclerView.setEmptyView(emptyView);
        progressIndicator = view.findViewById(R.id.progress_linear);
        progressIndicator.setVisibilityAfterHide(View.GONE);
        ProgressIndicatorCompat.setVisibility(progressIndicator, true);
        alertView = view.findViewById(R.id.alert_text);
        alertView.setEndIconMode(MaterialAlertView.END_ICON_CUSTOM);
        alertView.setEndIconDrawable(com.google.android.material.R.drawable.mtrl_ic_cancel);
        alertView.setEndIconContentDescription(R.string.close);
        swipeRefresh.setOnChildScrollUpCallback((parent, child) -> recyclerView.canScrollVertically(-1));
        requireActivity().addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        // Fork (白い熊, 2026-12-15): the filter look on the tabs that list components, app ops and
        // permissions — the search field with its count, the share bar of their two states and
        // “Sort by”, in a head over the list. The toolbar's search and sort menu give way to it.
        if (this instanceof AppDetailsComponentsFragment || this instanceof AppDetailsPermissionsFragment) {
            setupFilterHead();
        }
    }

    // ---------------------------------------------------------------- Fork (白い熊, 2026-12-15): filters

    @Nullable
    protected io.github.muntashirakon.AppManager.filterlook.FilterHead filterHead;
    @Nullable
    private AdvancedSearchView mFlSearch;
    /** The chosen state of the share bar, or null for “All”. */
    @Nullable
    protected String flState;
    protected int flFound = -1;
    protected int flTotal = -1;

    private void setupFilterHead() {
        filterHead = io.github.muntashirakon.AppManager.filterlook.FilterHead.install(activity,
                "details:" + flScreenKey(), recyclerView);
        mFlSearch = io.github.muntashirakon.AppManager.filterlook.FilterSearch.create(activity);
        mFlSearch.setQueryHint(getString(R.string.search));
        filterHead.setField(mFlSearch);
        mSearchDebouncer.bindAdvanced(mFlSearch, (query, type) -> {
            search(query, type);
            refreshFilterHead();
        });
        filterHead.attachScrolling(recyclerView);
        filterHead.setListener(new io.github.muntashirakon.AppManager.filterlook.FilterHead.Listener() {
            @Override
            public void onQuery(@NonNull String text) {
            }

            @Override
            public void onClearAll() {
                flState = null;
                if (mFlSearch != null) mFlSearch.setQuery("", false);
                search("", AdvancedSearchView.SEARCH_TYPE_CONTAINS);
                if (viewModel != null && viewModel.getSortOrder(flProperty()) != SORT_BY_NAME) {
                    flSetSort(SORT_BY_NAME);
                } else {
                    flReapply();
                }
                refreshFilterHead();
            }

            @Override
            public void onState(@Nullable String stateId) {
                flState = stateId;
                flReapply();
                refreshFilterHead();
            }

            @Override
            public void onChip(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                               @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                flSetSort(Integer.parseInt(chip.id));
                refreshFilterHead();
            }

            @Override
            public void onTokenRemoved(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                                       @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                flSetSort(SORT_BY_NAME);
                refreshFilterHead();
            }
        });
        refreshFilterHead();
    }

    /** The tab's property — which list this tab shows. */
    protected int flProperty() {
        return 0;
    }

    @NonNull
    private String flScreenKey() {
        return String.valueOf(flProperty());
    }

    /** The tab's two states for the share bar, as {id, label} — empty when the tab has none. */
    @NonNull
    protected String[][] flStates() {
        return new String[0][];
    }

    /** The counts of the states over the whole list, in the order of {@link #flStates()}. */
    @NonNull
    protected int[] flStateCounts() {
        return new int[0];
    }

    /** The orders the tab offers, as {sort id, label resource}. */
    @NonNull
    protected int[][] flSorts() {
        return new int[][]{{SORT_BY_NAME, R.string.sort_by_component_name}};
    }

    /** Re-run the tab's list through the chosen state. */
    protected void flReapply() {
    }

    private void flSetSort(int sort) {
        if (viewModel == null) return;
        ProgressIndicatorCompat.setVisibility(progressIndicator, true);
        viewModel.setSortOrder(sort, flProperty());
    }

    /** Hide the toolbar's sort submenu — “Sort by” lives in the filter head. */
    protected static void flHideSortMenu(@NonNull android.view.Menu menu) {
        for (int i = 0; i < menu.size(); i++) {
            android.view.MenuItem item = menu.getItem(i);
            if (item.hasSubMenu() && item.getSubMenu().findItem(R.id.action_sort_by_name) != null) {
                item.setVisible(false);
            }
        }
    }

    protected void refreshFilterHead() {
        if (filterHead == null || viewModel == null) return;
        io.github.muntashirakon.AppManager.filterlook.FilterModel m =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel();
        m.found = flFound;
        m.total = flTotal;
        m.queryOn = mFlSearch != null && mFlSearch.getQuery() != null && mFlSearch.getQuery().length() > 0;
        String[][] states = flStates();
        int[] counts = flStateCounts();
        String[] colorKeys = {io.github.muntashirakon.AppManager.filterlook.FilterStyle.GREEN,
                io.github.muntashirakon.AppManager.filterlook.FilterStyle.RED};
        for (int i = 0; i < states.length; i++) {
            m.states.add(new io.github.muntashirakon.AppManager.filterlook.FilterModel.State(states[i][0],
                    states[i][1], 0, io.github.muntashirakon.AppManager.filterlook.FilterStyle.color(activity,
                    colorKeys[Math.min(i, colorKeys.length - 1)]), i < counts.length ? counts[i] : 0));
        }
        m.chosenState = flState;
        int base = io.github.muntashirakon.AppManager.filterlook.FilterStyle.color(activity,
                io.github.muntashirakon.AppManager.filterlook.FilterStyle.BASE);
        io.github.muntashirakon.AppManager.filterlook.FilterModel.Group sort =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel.Group("sort",
                        getString(R.string.fl_group_sort), R.drawable.ic_sort, base);
        sort.sort = true;
        sort.defaultChip = String.valueOf(SORT_BY_NAME);
        int cur = viewModel.getSortOrder(flProperty());
        for (int[] s : flSorts()) {
            sort.add(new io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip(String.valueOf(s[0]),
                    getString(s[1]), 0, base).on(cur == s[0]));
        }
        m.groups.add(sort);
        filterHead.setModel(m);
    }

    @CallSuper
    @Override
    public void onResume() {
        super.onResume();
        swipeRefresh.setEnabled(true);
        AdvancedSearchView searchView = activity.searchView;
        if (searchView != null) {
            // Fork (白い熊, 2026-12-15): every tab with a search has it in its own filter head now, so
            // the toolbar's shared field is never shown. The search text is one for all tabs, so
            // the head's field takes it over when the tab comes forward.
            if (searchView.isShown()) {
                searchView.setVisibility(View.GONE);
            }
            if (mFlSearch != null && viewModel != null) {
                String q = viewModel.getSearchQuery();
                CharSequence have = mFlSearch.getQuery();
                if (!java.util.Objects.equals(q == null ? "" : q, have == null ? "" : have.toString())) {
                    mFlSearch.setQuery(q == null ? "" : q, false);
                }
            }
            refreshFilterHead();
        }
    }

    @CallSuper
    @Override
    public void onPause() {
        super.onPause();
        swipeRefresh.setEnabled(false);
    }

    @CallSuper
    @Override
    public void onDestroyView() {
        swipeRefresh.setRefreshing(false);
        swipeRefresh.clearAnimation();
        super.onDestroyView();
    }

    @CallSuper
    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mSearchDebouncer != null) {
            mSearchDebouncer.unbind();
        }
    }

    protected abstract void search(String query, int type);
}
