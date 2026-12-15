// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.usage;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.self.SelfPermissions;
import io.github.muntashirakon.AppManager.settings.FeatureController;
import io.github.muntashirakon.AppManager.utils.BetterActivityResult;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.adapters.SelectedArrayAdapter;
import io.github.muntashirakon.util.AccessibilityUtils;
import io.github.muntashirakon.util.UiUtils;
import io.github.muntashirakon.view.ProgressIndicatorCompat;
import io.github.muntashirakon.widget.MaterialSpinner;
import io.github.muntashirakon.widget.RecyclerView;
import io.github.muntashirakon.widget.SwipeRefreshLayout;

public class AppUsageActivity extends BaseActivity implements SwipeRefreshLayout.OnRefreshListener {
    private static final int[] sSortMenuItemIdsMap = {
            R.id.action_sort_by_app_label, R.id.action_sort_by_last_used,
            R.id.action_sort_by_mobile_data, R.id.action_sort_by_package_name,
            R.id.action_sort_by_screen_time, R.id.action_sort_by_times_opened,
            R.id.action_sort_by_wifi_data};

    AppUsageViewModel viewModel;
    MaterialSpinner spinner;
    RecyclerView recyclerView;
    LinearProgressIndicator progressIndicator;
    private SwipeRefreshLayout mSwipeRefresh;
    private AppUsageAdapter mAppUsageAdapter;
    private final BetterActivityResult<String, Boolean> mRequestPerm = BetterActivityResult
            .registerForActivityResult(this, new ActivityResultContracts.RequestPermission());

    @SuppressLint("WrongConstant")
    @Override
    protected void onAuthenticated(Bundle savedInstanceState) {
        if (!FeatureController.isUsageAccessEnabled()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_app_usage);
        setSupportActionBar(findViewById(R.id.toolbar));
        viewModel = new ViewModelProvider(this).get(AppUsageViewModel.class);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(getString(R.string.app_usage));
        }

        progressIndicator = findViewById(R.id.progress_linear);
        progressIndicator.setVisibilityAfterHide(View.GONE);

        // Interval
        spinner = findViewById(R.id.spinner);
        UiUtils.applyWindowInsetsAsMargin(spinner, false, false);
        spinner.requestFocus();
        ArrayAdapter<CharSequence> intervalSpinnerAdapter = SelectedArrayAdapter.createFromResource(this,
                R.array.usage_interval_dropdown_list, io.github.muntashirakon.ui.R.layout.auto_complete_dropdown_item_small);
        spinner.setAdapter(intervalSpinnerAdapter);
        spinner.setSelection(viewModel.getCurrentInterval());
        spinner.setOnItemClickListener((parent, view, position, id) -> {
            ProgressIndicatorCompat.setVisibility(progressIndicator, true);
            viewModel.setCurrentInterval(position);
        });

        // Get usage stats
        mAppUsageAdapter = new AppUsageAdapter(this);
        recyclerView = findViewById(R.id.scrollView);
        recyclerView.setEmptyView(findViewById(android.R.id.empty));
        recyclerView.setLayoutManager(UIUtils.getGridLayoutAt450Dp(this));
        recyclerView.setAdapter(mAppUsageAdapter);

        mSwipeRefresh = findViewById(R.id.swipe_refresh);
        mSwipeRefresh.setOnRefreshListener(this);
        mSwipeRefresh.setOnChildScrollUpCallback((parent, child) -> recyclerView.canScrollVertically(-1));

        // Fork (白い熊, 2026-12-15): the filter look — search with count, 族, “Sort by”.
        setupFilterHead();
        viewModel.getPackageUsageInfoList().observe(this, packageUsageInfoList -> {
            ProgressIndicatorCompat.setVisibility(progressIndicator, false);
            mAll = packageUsageInfoList;
            applyFilters();
            // Focus on the first item
            recyclerView.post(() -> {
                if (recyclerView.getChildCount() > 0) {
                    View firstChild = recyclerView.getChildAt(0);
                    if (firstChild != null) {
                        AccessibilityUtils.requestAccessibilityFocus(firstChild);
                    }
                }
            });
        });
        viewModel.getPackageUsageInfo().observe(this, packageUsageInfo -> {
            AppUsageDetailsDialog fragment = AppUsageDetailsDialog.getInstance(packageUsageInfo,
                    viewModel.getCurrentInterval(), viewModel.getCurrentDate());
            fragment.show(getSupportFragmentManager(), AppUsageDetailsDialog.TAG);
        });
        checkPermissions();
    }

    @Override
    public void onRefresh() {
        mSwipeRefresh.setRefreshing(false);
        checkPermissions();
    }

    private void checkPermissions() {
        // Check permission
        if (!SelfPermissions.checkUsageStatsPermission()) {
            promptForUsageStatsPermission();
        } else {
            ProgressIndicatorCompat.setVisibility(progressIndicator, true);
            viewModel.loadPackageUsageInfoList();
        }
        if (AppUsageStatsManager.requireReadPhoneStatePermission()) {
            // Grant READ_PHONE_STATE permission
            mRequestPerm.launch(Manifest.permission.READ_PHONE_STATE, granted -> {
                if (granted) {
                    ActivityCompat.recreate(this);
                }
            });
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Fork (白い熊, 2026-12-15): the sort menu became the filter head's “Sort by”; this screen
        // has no other action.
        return super.onCreateOptionsMenu(menu);
    }

    // ---------------------------------------------------------------- Fork (白い熊, 2026-12-15): filters

    @androidx.annotation.Nullable
    private io.github.muntashirakon.AppManager.filterlook.FilterHead mFilterHead;
    @androidx.annotation.Nullable
    private java.util.List<PackageUsageInfo> mAll;
    private boolean mSister;
    @androidx.annotation.Nullable
    private java.util.Set<String> mSisterSet;
    private String mQuery = "";
    private int mFound = -1;
    private static final int[] SORT_IDS = {SortOrder.SORT_BY_APP_LABEL, SortOrder.SORT_BY_PACKAGE_NAME,
            SortOrder.SORT_BY_LAST_USED, SortOrder.SORT_BY_SCREEN_TIME, SortOrder.SORT_BY_TIMES_OPENED,
            SortOrder.SORT_BY_MOBILE_DATA, SortOrder.SORT_BY_WIFI_DATA};
    private static final int[] SORT_LABELS = {R.string.sort_by_app_label, R.string.sort_by_package_name,
            R.string.sort_by_last_used, R.string.sort_by_screen_time, R.string.sort_by_times_opened,
            R.string.sort_by_mobile_data, R.string.sort_by_wifi_data};

    private void setupFilterHead() {
        mFilterHead = io.github.muntashirakon.AppManager.filterlook.FilterHead.install(this, "usage", recyclerView);
        mFilterHead.useOwnField(R.string.search);
        mFilterHead.attachScrolling(recyclerView);
        mFilterHead.setListener(new io.github.muntashirakon.AppManager.filterlook.FilterHead.Listener() {
            @Override
            public void onQuery(@NonNull String text) {
                mQuery = text.trim().toLowerCase(java.util.Locale.ROOT);
                applyFilters();
            }

            @Override
            public void onClearAll() {
                mFilterHead.setQueryText("");
                mQuery = "";
                mSister = false;
                if (viewModel.getSortOrder() != SortOrder.SORT_BY_APP_LABEL) setSortBy(SortOrder.SORT_BY_APP_LABEL);
                applyFilters();
            }

            @Override
            public void onSister(boolean on) {
                mSister = on;
                if (on && mSisterSet == null) {
                    io.github.muntashirakon.AppManager.filterlook.SisterApps.load(AppUsageActivity.this, set -> {
                        mSisterSet = set;
                        applyFilters();
                    });
                }
                applyFilters();
            }

            @Override
            public void onChip(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                               @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                setSortBy(Integer.parseInt(chip.id));
                refreshFilterHead();
            }

            @Override
            public void onTokenRemoved(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                                       @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                setSortBy(SortOrder.SORT_BY_APP_LABEL);
                refreshFilterHead();
            }
        });
        refreshFilterHead();
    }

    private void applyFilters() {
        java.util.List<PackageUsageInfo> all = mAll;
        if (all == null) {
            refreshFilterHead();
            return;
        }
        java.util.List<PackageUsageInfo> out = new java.util.ArrayList<>(all.size());
        for (PackageUsageInfo info : all) {
            if (!mQuery.isEmpty()) {
                boolean m = (info.appLabel != null && info.appLabel.toLowerCase(java.util.Locale.ROOT).contains(mQuery))
                        || info.packageName.toLowerCase(java.util.Locale.ROOT).contains(mQuery);
                if (!m) continue;
            }
            if (mSister && (mSisterSet == null || !mSisterSet.contains(info.packageName))) continue;
            out.add(info);
        }
        mFound = out.size();
        mAppUsageAdapter.setDefaultList(out);
        refreshFilterHead();
    }

    private void refreshFilterHead() {
        if (mFilterHead == null || viewModel == null) return;
        io.github.muntashirakon.AppManager.filterlook.FilterModel m =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel();
        m.found = mFound;
        m.total = mAll != null ? mAll.size() : -1;
        m.queryOn = !mQuery.isEmpty();
        m.sisterShown = true;
        m.sisterOn = mSister;
        int base = io.github.muntashirakon.AppManager.filterlook.FilterStyle.color(this,
                io.github.muntashirakon.AppManager.filterlook.FilterStyle.BASE);
        io.github.muntashirakon.AppManager.filterlook.FilterModel.Group sort =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel.Group("sort",
                        getString(R.string.fl_group_sort), R.drawable.ic_sort, base);
        sort.sort = true;
        sort.defaultChip = String.valueOf(SortOrder.SORT_BY_APP_LABEL);
        for (int i = 0; i < SORT_IDS.length; i++) {
            sort.add(new io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip(String.valueOf(SORT_IDS[i]),
                    getString(SORT_LABELS[i]), 0, base).on(viewModel.getSortOrder() == SORT_IDS[i]));
        }
        m.groups.add(sort);
        m.defaultPins.add(io.github.muntashirakon.AppManager.filterlook.FilterLookPrefs.pin("sort",
                String.valueOf(SortOrder.SORT_BY_SCREEN_TIME)));
        mFilterHead.setModel(m);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
        } else if (id == R.id.action_sort_by_app_label) {
            setSortBy(SortOrder.SORT_BY_APP_LABEL);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_last_used) {
            setSortBy(SortOrder.SORT_BY_LAST_USED);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_mobile_data) {
            setSortBy(SortOrder.SORT_BY_MOBILE_DATA);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_package_name) {
            setSortBy(SortOrder.SORT_BY_PACKAGE_NAME);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_screen_time) {
            setSortBy(SortOrder.SORT_BY_SCREEN_TIME);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_times_opened) {
            setSortBy(SortOrder.SORT_BY_TIMES_OPENED);
            item.setChecked(true);
        } else if (id == R.id.action_sort_by_wifi_data) {
            setSortBy(SortOrder.SORT_BY_WIFI_DATA);
            item.setChecked(true);
        } else return super.onOptionsItemSelected(item);
        return true;
    }

    private void setSortBy(@SortOrder int sort) {
        if (viewModel != null) {
            viewModel.setSortOrder(sort);
        }
    }

    private void promptForUsageStatsPermission() {
        // Fork: ForkDialog, not a bare MaterialAlertDialogBuilder — the yellow
        // frame is painted on the window background after show() and can never
        // be inherited from the theme.
        ForkDialog.present(ForkDialog.builder(this)
                .setTitle(R.string.grant_usage_access)
                .setMessage(R.string.grant_usage_acess_message)
                .setPositiveButton(R.string.go, (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        // Usage access isn't available
                        ForkDialog.present(ForkDialog.builder(this)
                                .setCancelable(false)
                                .setTitle(R.string.grant_usage_access)
                                .setMessage(R.string.usage_access_not_supported)
                                .setPositiveButton(R.string.go_back, (dialog1, which1) -> {
                                    FeatureController.getInstance().modifyState(FeatureController
                                            .FEAT_USAGE_ACCESS, false);
                                    finish();
                                }));
                    }
                })
                .setNegativeButton(getString(R.string.go_back), (dialog, which) -> finish())
                .setCancelable(false));
    }
}
