// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.debloat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import io.github.muntashirakon.AppManager.BaseActivity;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.apk.behavior.FreezeUnfreeze;
import io.github.muntashirakon.AppManager.batchops.BatchOpsManager;
import io.github.muntashirakon.AppManager.batchops.BatchOpsService;
import io.github.muntashirakon.AppManager.batchops.BatchQueueItem;
import io.github.muntashirakon.AppManager.batchops.struct.BatchFreezeOptions;
import io.github.muntashirakon.AppManager.batchops.struct.IBatchOpOptions;
import io.github.muntashirakon.AppManager.misc.SearchViewDebouncer;
import io.github.muntashirakon.AppManager.profiles.AddToProfileDialogFragment;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.StoragePermission;
import io.github.muntashirakon.AppManager.utils.UIUtils;
import io.github.muntashirakon.multiselection.MultiSelectionActionsView;
import io.github.muntashirakon.widget.MultiSelectionView;
import io.github.muntashirakon.widget.RecyclerView;

public class DebloaterActivity extends BaseActivity implements MultiSelectionView.OnSelectionChangeListener,
        MultiSelectionActionsView.OnItemSelectedListener, MultiSelectionView.OnSelectionModeChangeListener {
    DebloaterViewModel viewModel;

    private LinearProgressIndicator mProgressIndicator;
    private MultiSelectionView mMultiSelectionView;
    private DebloaterRecyclerViewAdapter mAdapter;
    private SearchViewDebouncer mSearchDebouncer;

    private final StoragePermission mStoragePermission = StoragePermission.init(this);
    private final BroadcastReceiver mBatchOpsBroadCastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mProgressIndicator != null) {
                mProgressIndicator.hide();
            }
        }
    };
    private final OnBackPressedCallback mOnBackPressedCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            if (mAdapter != null && mMultiSelectionView != null && mAdapter.isInSelectionMode()) {
                mMultiSelectionView.cancel();
                return;
            }
            setEnabled(false);
            getOnBackPressedDispatcher().onBackPressed();
        }
    };

    @Override
    protected void onAuthenticated(@Nullable Bundle savedInstanceState) {
        setContentView(R.layout.activity_debloater);
        setSupportActionBar(findViewById(R.id.toolbar));
        getOnBackPressedDispatcher().addCallback(this, mOnBackPressedCallback);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        // Fork (白い熊, 2026-12-15): the search moved from the action bar into the filter head.
        mSearchDebouncer = new SearchViewDebouncer(SearchViewDebouncer.DELAY_STANDARD);
        viewModel = new ViewModelProvider(this).get(DebloaterViewModel.class);

        mProgressIndicator = findViewById(R.id.progress_linear);
        mProgressIndicator.show();

        RecyclerView recyclerView = findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(UIUtils.getGridLayoutAt450Dp(this));
        mAdapter = new DebloaterRecyclerViewAdapter(this);
        recyclerView.setAdapter(mAdapter);
        mMultiSelectionView = findViewById(R.id.selection_view);
        mMultiSelectionView.setAdapter(mAdapter);
        mMultiSelectionView.hide();
        mMultiSelectionView.setOnItemSelectedListener(this);
        mMultiSelectionView.setOnSelectionModeChangeListener(this);
        mMultiSelectionView.setOnSelectionChangeListener(this);

        // Fork (白い熊, 2026-12-15): the filter look — search with count, 族, and the options sheet
        // as the fold-under.
        setupFilterHead(recyclerView);
        viewModel.getDebloatObjectListLiveData().observe(this, debloatObjects -> {
            mProgressIndicator.hide();
            mFlShown = debloatObjects;
            flApply();
        });
        viewModel.loadPackages();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ContextCompat.registerReceiver(this, mBatchOpsBroadCastReceiver,
                new IntentFilter(BatchOpsService.ACTION_BATCH_OPS_COMPLETED), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(mBatchOpsBroadCastReceiver);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mSearchDebouncer != null) {
            mSearchDebouncer.unbind();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Fork (白い熊, 2026-12-15): the list options are the filter head's fold-under now.
        return super.onCreateOptionsMenu(menu);
    }

    // ---------------------------------------------------------------- Fork (白い熊, 2026-12-15): filters

    private io.github.muntashirakon.AppManager.filterlook.FilterHead mFilterHead;
    private io.github.muntashirakon.AppManager.misc.AdvancedSearchView mFlSearch;
    @Nullable
    private java.util.List<DebloatObject> mFlShown;
    private boolean mFlSister;
    @Nullable
    private java.util.Set<String> mFlSisterSet;
    private int mFlFound = -1;
    private static final int FL_LIST_ALL = DebloaterListOptions.FILTER_LIST_AOSP | DebloaterListOptions.FILTER_LIST_OEM
            | DebloaterListOptions.FILTER_LIST_CARRIER | DebloaterListOptions.FILTER_LIST_GOOGLE
            | DebloaterListOptions.FILTER_LIST_MISC;
    private static final int FL_REMOVAL_ALL = DebloaterListOptions.FILTER_REMOVAL_SAFE
            | DebloaterListOptions.FILTER_REMOVAL_REPLACE | DebloaterListOptions.FILTER_REMOVAL_CAUTION
            | DebloaterListOptions.FILTER_REMOVAL_UNSAFE;
    private static final int[][] FL_LIST = {
            {DebloaterListOptions.FILTER_LIST_AOSP, R.string.debloat_list_aosp},
            {DebloaterListOptions.FILTER_LIST_OEM, R.string.debloat_list_oem},
            {DebloaterListOptions.FILTER_LIST_CARRIER, R.string.debloat_list_carrier},
            {DebloaterListOptions.FILTER_LIST_GOOGLE, R.string.debloat_list_google},
            {DebloaterListOptions.FILTER_LIST_MISC, R.string.debloat_list_misc}};
    private static final int[][] FL_REMOVAL = {
            {DebloaterListOptions.FILTER_REMOVAL_SAFE, R.string.debloat_removal_safe},
            {DebloaterListOptions.FILTER_REMOVAL_REPLACE, R.string.debloat_removal_replace},
            {DebloaterListOptions.FILTER_REMOVAL_CAUTION, R.string.debloat_removal_caution},
            {DebloaterListOptions.FILTER_REMOVAL_UNSAFE, R.string.debloat_removal_unsafe}};
    private static final int[][] FL_APPS = {
            {DebloaterListOptions.FILTER_USER_APPS, R.string.filter_user_apps},
            {DebloaterListOptions.FILTER_SYSTEM_APPS, R.string.filter_system_apps},
            {DebloaterListOptions.FILTER_INSTALLED_APPS, R.string.installed_apps},
            {DebloaterListOptions.FILTER_UNINSTALLED_APPS, R.string.uninstalled_apps},
            {DebloaterListOptions.FILTER_FROZEN_APPS, R.string.filter_frozen_apps},
            {DebloaterListOptions.FILTER_UNFROZEN_APPS, R.string.filter_unfrozen_apps}};

    private void setupFilterHead(@NonNull RecyclerView recyclerView) {
        mFilterHead = io.github.muntashirakon.AppManager.filterlook.FilterHead.install(this, "debloater", recyclerView);
        mFlSearch = io.github.muntashirakon.AppManager.filterlook.FilterSearch.create(this);
        mFlSearch.setQueryHint(getString(R.string.search));
        mFilterHead.setField(mFlSearch);
        mSearchDebouncer.bindAdvanced(mFlSearch, (query, type) -> {
            if (viewModel != null) viewModel.setQuery(query, type);
        });
        mFilterHead.attachScrolling(recyclerView);
        mFilterHead.setListener(new io.github.muntashirakon.AppManager.filterlook.FilterHead.Listener() {
            @Override
            public void onQuery(@NonNull String text) {
            }

            @Override
            public void onClearAll() {
                mFlSister = false;
                mFlSearch.setQuery("", false);
                // Every list and every removal type, nothing narrowed — an empty flag set would
                // show nothing at all here.
                viewModel.setFilterFlags(FL_LIST_ALL | FL_REMOVAL_ALL);
            }

            @Override
            public void onSister(boolean on) {
                mFlSister = on;
                if (on && mFlSisterSet == null) {
                    io.github.muntashirakon.AppManager.filterlook.SisterApps.load(DebloaterActivity.this, set -> {
                        mFlSisterSet = set;
                        flApply();
                    });
                }
                flApply();
            }

            @Override
            public void onChip(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                               @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                int bit = Integer.parseInt(chip.id);
                int flags = viewModel.getFilterFlags();
                int all = "list".equals(group.id) ? FL_LIST_ALL : "removal".equals(group.id) ? FL_REMOVAL_ALL : 0;
                if (all != 0) {
                    // These two groups say what is let in. All of them in is “no filter”; a chip
                    // tapped then narrows to it alone, and the last one taken away lets all in again.
                    if ((flags & all) == all) flags = (flags & ~all) | bit;
                    else flags ^= bit;
                    if ((flags & all) == 0) flags |= all;
                } else if ((flags & bit) != 0 && flCounterpart(bit) != 0) {
                    // Fork (白い熊, 2026-12-15): a lit chip of a pair turns into its counterpart.
                    flags = (flags & ~bit) | flCounterpart(bit);
                } else {
                    flags ^= bit;
                }
                viewModel.setFilterFlags(flags);
            }

            @Override
            public boolean onTokenTapped(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                                         @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                int bit = Integer.parseInt(chip.id);
                if (!"apps".equals(group.id) || flCounterpart(bit) == 0) return false;
                viewModel.setFilterFlags((viewModel.getFilterFlags() & ~bit) | flCounterpart(bit));
                return true;
            }

            @Override
            public void onTokenRemoved(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Group group,
                                       @NonNull io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip chip) {
                if ("apps".equals(group.id)) {
                    viewModel.setFilterFlags(viewModel.getFilterFlags() & ~Integer.parseInt(chip.id));
                } else {
                    onChip(group, chip);
                }
            }
        });
        flRefresh();
    }

    /** The other half of a pair of the “Filter” group, or 0. */
    private static int flCounterpart(int bit) {
        switch (bit) {
            case DebloaterListOptions.FILTER_USER_APPS: return DebloaterListOptions.FILTER_SYSTEM_APPS;
            case DebloaterListOptions.FILTER_SYSTEM_APPS: return DebloaterListOptions.FILTER_USER_APPS;
            case DebloaterListOptions.FILTER_INSTALLED_APPS: return DebloaterListOptions.FILTER_UNINSTALLED_APPS;
            case DebloaterListOptions.FILTER_UNINSTALLED_APPS: return DebloaterListOptions.FILTER_INSTALLED_APPS;
            case DebloaterListOptions.FILTER_FROZEN_APPS: return DebloaterListOptions.FILTER_UNFROZEN_APPS;
            case DebloaterListOptions.FILTER_UNFROZEN_APPS: return DebloaterListOptions.FILTER_FROZEN_APPS;
            default: return 0;
        }
    }

    private void flApply() {
        java.util.List<DebloatObject> shown = mFlShown;
        if (shown == null) return;
        java.util.List<DebloatObject> out;
        if (mFlSister) {
            out = new java.util.ArrayList<>(shown.size());
            for (DebloatObject o : shown) {
                if (mFlSisterSet != null && mFlSisterSet.contains(o.packageName)) out.add(o);
            }
        } else out = shown;
        mFlFound = out.size();
        mAdapter.setDefaultList(out);
        flRefresh();
    }

    private void flRefresh() {
        if (mFilterHead == null || viewModel == null) return;
        io.github.muntashirakon.AppManager.filterlook.FilterModel m =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel();
        m.found = mFlFound;
        m.total = viewModel.getTotalItemCount() > 0 ? viewModel.getTotalItemCount() : -1;
        m.queryOn = mFlSearch != null && mFlSearch.getQuery() != null && mFlSearch.getQuery().length() > 0;
        m.sisterShown = true;
        m.sisterOn = mFlSister;
        int flags = viewModel.getFilterFlags();
        m.groups.add(flGroup("list", R.string.debloat_list_type, R.drawable.ic_fl_layers, 0, FL_LIST, flags, FL_LIST_ALL));
        m.groups.add(flGroup("removal", R.string.debloat_removal_type, R.drawable.ic_trash_can, 1, FL_REMOVAL, flags, FL_REMOVAL_ALL));
        m.groups.add(flGroup("apps", R.string.filter, R.drawable.ic_filter, 2, FL_APPS, flags, 0));
        m.defaultPins.add(io.github.muntashirakon.AppManager.filterlook.FilterLookPrefs.pin("apps",
                String.valueOf(DebloaterListOptions.FILTER_INSTALLED_APPS)));
        mFilterHead.setModel(m);
    }

    @NonNull
    private io.github.muntashirakon.AppManager.filterlook.FilterModel.Group flGroup(
            @NonNull String id, int label, int icon, int colorIndex, @NonNull int[][] chips, int flags, int all) {
        int color = io.github.muntashirakon.AppManager.filterlook.FilterHead.groupColor(this, colorIndex);
        io.github.muntashirakon.AppManager.filterlook.FilterModel.Group g =
                new io.github.muntashirakon.AppManager.filterlook.FilterModel.Group(id, getString(label), icon, color);
        boolean everything = all != 0 && (flags & all) == all;
        for (int[] c : chips) {
            g.add(new io.github.muntashirakon.AppManager.filterlook.FilterModel.Chip(String.valueOf(c[0]),
                    getString(c[1]), 0, color).on(!everything && (flags & c[0]) != 0));
        }
        return g;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
            return true;
        } else if (id == R.id.action_list_options) {
            DebloaterListOptions dialog = new DebloaterListOptions();
            dialog.show(getSupportFragmentManager(), DebloaterListOptions.TAG);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onSelectionModeEnabled() {
        mOnBackPressedCallback.setEnabled(true);
    }

    @Override
    public void onSelectionModeDisabled() {
        mOnBackPressedCallback.setEnabled(false);
    }

    @Override
    public boolean onSelectionChange(int selectionCount) {
        // TODO: 7/8/22
        return false;
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_uninstall) {
            handleBatchOpWithWarning(BatchOpsManager.OP_UNINSTALL);
        } else if (id == R.id.action_put_back) {
            // TODO: 8/8/22
        } else if (id == R.id.action_freeze_unfreeze) {
            showFreezeUnfreezeDialog(Prefs.Blocking.getDefaultFreezingMethod());
        } else if (id == R.id.action_save_apk) {
            mStoragePermission.request(granted -> {
                if (granted) handleBatchOp(BatchOpsManager.OP_BACKUP_APK);
            });
        } else if (id == R.id.action_block_unblock_trackers) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.block_unblock_trackers)
                    .setMessage(R.string.choose_what_to_do)
                    .setPositiveButton(R.string.block, (dialog, which) ->
                            handleBatchOp(BatchOpsManager.OP_BLOCK_TRACKERS))
                    .setNegativeButton(R.string.cancel, null)
                    .setNeutralButton(R.string.unblock, (dialog, which) ->
                            handleBatchOp(BatchOpsManager.OP_UNBLOCK_TRACKERS))
                    .show();
        } else if (id == R.id.action_add_to_profile) {
            AddToProfileDialogFragment dialog = AddToProfileDialogFragment.getInstance(viewModel.getSelectedPackages()
                    .keySet().toArray(new String[0]));
            dialog.show(getSupportFragmentManager(), AddToProfileDialogFragment.TAG);
        } else return false;
        return true;
    }

    private void showFreezeUnfreezeDialog(int freezeType) {
        View view = View.inflate(this, R.layout.item_checkbox, null);
        MaterialCheckBox checkBox = view.findViewById(R.id.checkbox);
        checkBox.setText(R.string.freeze_prefer_per_app_option);
        FreezeUnfreeze.getFreezeDialog(this, freezeType)
                .setIcon(R.drawable.ic_snowflake)
                .setTitle(R.string.freeze_unfreeze)
                .setView(view)
                .setPositiveButton(R.string.freeze, (dialog, which, selectedItem) -> {
                    if (selectedItem == null) {
                        return;
                    }
                    BatchFreezeOptions options = new BatchFreezeOptions(selectedItem, checkBox.isChecked());
                    handleBatchOp(BatchOpsManager.OP_ADVANCED_FREEZE, options);
                })
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.unfreeze, (dialog, which, selectedItem) ->
                        handleBatchOp(BatchOpsManager.OP_UNFREEZE))
                .show();
    }

    private void handleBatchOpWithWarning(@BatchOpsManager.OpType int op) {
        Pills.danger(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.are_you_sure)
                .setMessage(R.string.this_action_cannot_be_undone)
                // Fork: the safe choice is the main button (see Pills).
                .setNegativeButton(R.string.yes, (dialog, which) -> handleBatchOp(op))
                .setPositiveButton(R.string.no, null)
                .show());
    }

    private void handleBatchOp(@BatchOpsManager.OpType int op) {
        handleBatchOp(op, null);
    }

    private void handleBatchOp(@BatchOpsManager.OpType int op, @Nullable IBatchOpOptions options) {
        if (viewModel == null) return;
        if (mProgressIndicator != null) {
            mProgressIndicator.show();
        }
        BatchOpsManager.Result input = new BatchOpsManager.Result(viewModel.getSelectedPackagesWithUsers());
        BatchQueueItem item = BatchQueueItem.getBatchOpQueue(op, input.getFailedPackages(), input.getAssociatedUsers(), options);
        ContextCompat.startForegroundService(this, BatchOpsService.getServiceIntent(this, item));
        mMultiSelectionView.cancel();
    }
}
