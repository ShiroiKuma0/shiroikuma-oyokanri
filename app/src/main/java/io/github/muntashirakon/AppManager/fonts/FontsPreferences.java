// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fonts;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.muntashirakon.AppManager.utils.ForkDialog;
import io.github.muntashirakon.AppManager.utils.UIUtils;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.AppCompatSeekBar;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.utils.ForkPalette;
import io.github.muntashirakon.AppManager.utils.LayoutGeometry;
import io.github.muntashirakon.AppManager.main.MainLayoutPrefs;
import io.github.muntashirakon.AppManager.appdata.self.MigrationKit;
import io.github.muntashirakon.AppManager.main.LastScreenPrefs;
import io.github.muntashirakon.AppManager.processreaper.MonitorPrefs;
import io.github.muntashirakon.AppManager.processreaper.MonitorSeparatorPrefs;
import io.github.muntashirakon.AppManager.settings.AutomationAuth;
import io.github.muntashirakon.AppManager.settings.Prefs;
import io.github.muntashirakon.AppManager.settings.SettingsExportImportPanel;
import io.github.muntashirakon.AppManager.utils.ClipboardUtils;
import io.github.muntashirakon.AppManager.utils.Pills;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;

/**
 * Settings → Appearance → Fonts. Lets each text surface pick family, weight
 * and size, with a Default (all text) group that the others inherit from.
 * Controls are inline per the mockup: tap the Font / weight rows for a
 * chooser, drag the size slider (or tap the value to type a larger size),
 * and a preview line updates live.
 *
 * Data-driven: {@link #GROUPS} declares the section structure. Adding a
 * surface later = one entry here + one {@link FontUtil#apply} call at that
 * surface's bind site.
 */
public class FontsPreferences extends Fragment {

    public static final String TAG = FontsPreferences.class.getSimpleName();

    private static final class ColorSpec {
        final String key;
        final int labelRes;
        /** Fork (+129): the label of an item role, which is put together and has no string of its own. */
        @Nullable
        final CharSequence label;
        ColorSpec(String key, int labelRes) {
            this.key = key;
            this.labelRes = labelRes;
            this.label = null;
        }
        ColorSpec(String key, @NonNull CharSequence label) {
            this.key = key;
            this.labelRes = 0;
            this.label = label;
        }
    }

    private static final ColorSpec[] NO_COLORS = new ColorSpec[0];

    private static final class Cat {
        final String key;
        final int labelRes;
        final ColorSpec[] colors;
        Cat(String key, int labelRes, ColorSpec[] colors) {
            this.key = key;
            this.labelRes = labelRes;
            this.colors = colors;
        }
        Cat(String key, int labelRes) {
            this(key, labelRes, NO_COLORS);
        }
    }

    private static final class Group {
        final int titleRes;
        final Cat[] cats;
        Group(int titleRes, Cat[] cats) {
            this.titleRes = titleRes;
            this.cats = cats;
        }
    }

    // Increment 1: Default + the first two main-list surfaces. Later
    // increments append cats here (version, install date, SDK, signature,
    // backup info) and add the matching FontUtil.apply call.
    private static final Group[] GROUPS = {
            new Group(R.string.pref_font_group_default, new Cat[]{
                    new Cat(FontPrefs.DEFAULT, R.string.pref_font_cat_default),
            }),
            new Group(R.string.pref_font_group_main_list, new Cat[]{
                    new Cat(FontPrefs.LABEL, R.string.pref_font_cat_label, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.LABEL_USER, R.string.pref_color_label_user),
                            new ColorSpec(ColorPrefs.LABEL_SYSTEM, R.string.pref_color_label_system),
                            new ColorSpec(ColorPrefs.LABEL_FROZEN, R.string.pref_color_label_frozen),
                    }),
                    new Cat(FontPrefs.PACKAGE, R.string.pref_font_cat_package, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.PACKAGE_NORMAL, R.string.pref_color_package_normal),
                            new ColorSpec(ColorPrefs.PACKAGE_TRACKERS, R.string.pref_color_package_trackers),
                    }),
                    new Cat(FontPrefs.VERSION, R.string.pref_font_cat_version, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.VERSION_NORMAL, R.string.pref_color_version_normal),
                            new ColorSpec(ColorPrefs.VERSION_INACTIVE, R.string.pref_color_version_inactive),
                    }),
                    new Cat(FontPrefs.APP_TYPE, R.string.pref_font_cat_app_type, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.APPTYPE_NORMAL, R.string.pref_color_apptype_normal),
                            new ColorSpec(ColorPrefs.APPTYPE_PERSISTENT, R.string.pref_color_apptype_persistent),
                    }),
                    new Cat(FontPrefs.INSTALL_DATE, R.string.pref_font_cat_install_date, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.DATE_NORMAL, R.string.pref_color_date_normal),
                            new ColorSpec(ColorPrefs.DATE_READABLE, R.string.pref_color_date_readable),
                    }),
                    new Cat(FontPrefs.UID, R.string.pref_font_cat_uid, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.UID_NORMAL, R.string.pref_color_uid_normal),
                            new ColorSpec(ColorPrefs.UID_SHARED, R.string.pref_color_uid_shared),
                    }),
                    new Cat(FontPrefs.SDK, R.string.pref_font_cat_sdk, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.SDK_NORMAL, R.string.pref_color_sdk_normal),
                            new ColorSpec(ColorPrefs.SDK_CLEARTEXT, R.string.pref_color_sdk_cleartext),
                    }),
                    new Cat(FontPrefs.SIGNATURE, R.string.pref_font_cat_signature, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.SIGNATURE, R.string.pref_color_signature),
                    }),
                    new Cat(FontPrefs.BACKUP_INFO, R.string.pref_font_cat_backup_info, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.BACKUP, R.string.pref_color_backup),
                    }),
            }),
            new Group(R.string.pref_color_group_indicators, new Cat[]{
                    // (The former "Card outline" colour rows are gone: unselected
                    // cells draw no stroke since the edge-to-edge separator grid.)
                    new Cat(null, R.string.pref_color_cat_freeze, new ColorSpec[]{
                            // Fork (白い熊, +034): FREEZE_FROZEN is now only the fallback
                            // for a surface that cannot work out the ladder rung; the
                            // rungs themselves are the category below. The suspended
                            // padlock's own colour row is gone with it — it took its
                            // colour from the ladder now, and a settings row that
                            // changes nothing is worse than no row at all.
                            new ColorSpec(ColorPrefs.FREEZE_FROZEN, R.string.pref_color_freeze_frozen),
                            new ColorSpec(ColorPrefs.FREEZE_THAWED, R.string.pref_color_freeze_thawed),
                    }),
                    // Fork (白い熊, +034): the freeze ladder — one colour per gate for
                    // the snowflake, the badge and the Freeze box's switches, and one
                    // row shading per gate from step 2 up. Step 1 has no shading: a
                    // force-stopped app is not frozen and keeps an ordinary row.
                    new Cat(null, R.string.pref_color_cat_freeze_levels, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.FREEZE_LEVEL_1, R.string.pref_color_freeze_level_1),
                            new ColorSpec(ColorPrefs.FREEZE_LEVEL_2, R.string.pref_color_freeze_level_2),
                            new ColorSpec(ColorPrefs.FREEZE_LEVEL_3, R.string.pref_color_freeze_level_3),
                            new ColorSpec(ColorPrefs.FREEZE_LEVEL_4, R.string.pref_color_freeze_level_4),
                    }),
                    new Cat(null, R.string.pref_color_cat_freeze_level_films, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.FILM_LEVEL_2, R.string.pref_color_film_level_2),
                            new ColorSpec(ColorPrefs.FILM_LEVEL_3, R.string.pref_color_film_level_3),
                            new ColorSpec(ColorPrefs.FILM_LEVEL_4, R.string.pref_color_film_level_4),
                    }),
                    new Cat(null, R.string.pref_color_cat_chips, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.CHIP, R.string.pref_color_chip),
                    }),
                    new Cat(null, R.string.pref_color_cat_addpill, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.ADDPILL, R.string.pref_color_addpill),
                    }),
            }),
            new Group(R.string.pref_font_group_app_details, new Cat[]{
                    new Cat(FontPrefs.DETAIL_LABEL, R.string.pref_font_cat_label, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.DETAIL_LABEL, R.string.pref_color_detail_label),
                    }),
                    new Cat(FontPrefs.DETAIL_PACKAGE, R.string.pref_font_cat_package, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.DETAIL_PACKAGE, R.string.pref_color_detail_package),
                    }),
                    new Cat(FontPrefs.DETAIL_VERSION, R.string.pref_font_cat_version, new ColorSpec[]{
                            new ColorSpec(ColorPrefs.DETAIL_VERSION, R.string.pref_color_detail_version),
                    }),
            }),
    };

    // Fork: the five text surfaces of the process detail page (built into a manual
    // group alongside the icon-size / line-padding sliders).
    private static final Cat[] DETAIL_CATS = {
            new Cat(FontPrefs.MONITOR_DETAIL_LABEL, R.string.pref_detail_cat_label, new ColorSpec[]{
                    new ColorSpec(ColorPrefs.MONITOR_DETAIL_LABEL, R.string.pref_detail_color_label)}),
            new Cat(FontPrefs.MONITOR_DETAIL_ID, R.string.pref_detail_cat_id, new ColorSpec[]{
                    new ColorSpec(ColorPrefs.MONITOR_DETAIL_ID, R.string.pref_detail_color_id)}),
            new Cat(FontPrefs.MONITOR_DETAIL_SECTION, R.string.pref_detail_cat_section, new ColorSpec[]{
                    new ColorSpec(ColorPrefs.MONITOR_DETAIL_SECTION, R.string.pref_detail_color_section)}),
            new Cat(FontPrefs.MONITOR_DETAIL_ROW_LABEL, R.string.pref_detail_cat_row_label, new ColorSpec[]{
                    new ColorSpec(ColorPrefs.MONITOR_DETAIL_ROW_LABEL, R.string.pref_detail_color_row_label)}),
            new Cat(FontPrefs.MONITOR_DETAIL_ROW_VALUE, R.string.pref_detail_cat_row_value, new ColorSpec[]{
                    new ColorSpec(ColorPrefs.MONITOR_DETAIL_ROW_VALUE, R.string.pref_detail_color_row_value)}),
    };

    // Sentinel family value for the trailing "Add custom font…" picker row.
    private static final String ADD_MARKER = "\u0000add_custom";

    @Nullable
    private String mPendingImportCat;    private ActivityResultLauncher<String[]> mOpenFont;
    @Nullable
    private Runnable mRefreshPending;

    // Fork (白い熊, +076): the page's whole view tree, and the dim-gold colour currently painted on
    // every description label and left rule in it. The description colour is a settable role now
    // (ColorPrefs.SETTINGS_DESCRIPTION), but the labels are coloured in XML, so the role is applied
    // by a single recolour pass — from whatever is painted now to the role — kept honest by this
    // field so a later swatch change recolours cleanly. 0 = never applied yet (treat as the default).
    @Nullable
    private LinearLayoutCompat mFontsContainer;
    private int mDescColorApplied = 0;

    // Fork (白い熊, 2026-11-15): Diagnostics section — the export directory picker and the
    // "Stored" line it and the purge refresh.
    private ActivityResultLauncher<Uri> mDiagExport;
    @Nullable
    private AppCompatTextView mDiagStored;

    @Override
    public void onStop() {
        super.onStop();
        // Keep-N-days is applied on leaving the page (and at app start).
        final Context app = requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> io.github.muntashirakon.AppManager.diag.ForkDiag.cleanUp(app));
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDiagExport = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            final Context app = requireContext().getApplicationContext();
            ThreadUtils.postOnBackgroundThread(() -> {
                String name = io.github.muntashirakon.AppManager.diag.ForkDiag.exportTo(app, uri);
                ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(name != null
                        ? app.getString(R.string.diag_export_done, name) : app.getString(R.string.diag_export_failed)));
            });
        });
        mOpenFont = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri == null || mPendingImportCat == null) return;
            String path = resolveFontPath(uri);
            if (path != null) {
                FontPrefs.addImportedFont(requireContext(), path);
                FontPrefs.setFamily(requireContext(), mPendingImportCat, FontUtil.FILE_PREFIX + path);
                FontUtil.clearCache();
            }
            mPendingImportCat = null;
            if (mRefreshPending != null) mRefreshPending.run();
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_fonts_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        LinearLayoutCompat container = view.findViewById(R.id.fonts_container);
        mFontsContainer = container;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (Group g : GROUPS) {
            View groupView = inflater.inflate(R.layout.view_font_group, container, false);
            header(groupView, g.titleRes);
            LinearLayoutCompat groupContent = groupView.findViewById(R.id.group_content);
            for (Cat c : g.cats) {
                View element = inflater.inflate(R.layout.view_font_element, groupContent, false);
                bindElement(element, c);
                groupContent.addView(element);
            }
            // Fork: append the main-list app-icon controls (size + roundness) to
            // the existing "Main app list" group, so there is a single group.
            if (g.titleRes == R.string.pref_font_group_main_list) {
                groupContent.addView(buildMainIconElement(inflater, groupContent));
                groupContent.addView(buildMainRoundnessElement(inflater, groupContent));
                groupContent.addView(buildRightColumnElement(inflater, groupContent));
            }
            container.addView(groupView);
        }
        // Fork: main-list separators (width slider + colour each) — built
        // manually because the data-driven Cat structure is font/colour-only.
        View sepGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(sepGroup, R.string.pref_sep_group);
        LinearLayoutCompat sepContent = sepGroup.findViewById(R.id.group_content);
        sepContent.addView(buildSeparatorElement(inflater, sepContent, true));
        sepContent.addView(buildSeparatorElement(inflater, sepContent, false));
        container.addView(sepGroup);
        // Fork: the running/active app box (border width + user/system colours).
        View boxGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(boxGroup, R.string.pref_runbox_group);
        LinearLayoutCompat boxContent = boxGroup.findViewById(R.id.group_content);
        boxContent.addView(buildRunningBoxElement(inflater, boxContent));
        container.addView(boxGroup);
        // Fork: process monitor — app-icon size + the four row-state colours.
        View monGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(monGroup, R.string.pref_monitor_group);
        LinearLayoutCompat monContent = monGroup.findViewById(R.id.group_content);
        monContent.addView(buildMonitorIconElement(inflater, monContent));
        monContent.addView(buildMonitorPaddingElement(inflater, monContent));
        monContent.addView(buildMonitorLeakCountElement(inflater, monContent));
        monContent.addView(buildMonitorLeakAgeElement(inflater, monContent));
        View monColors = inflater.inflate(R.layout.view_font_element, monContent, false);
        ((AppCompatTextView) monColors.findViewById(R.id.element_label)).setText(R.string.pref_monitor_row_colors);
        monColors.findViewById(R.id.font_controls).setVisibility(View.GONE);
        LinearLayoutCompat monCr = monColors.findViewById(R.id.color_rows);
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_KILLABLE, R.string.pref_monitor_killable), () -> {});
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_LEAK, R.string.pref_monitor_leak), () -> {});
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_PROTECTED, R.string.pref_monitor_protected), () -> {});
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_USER_PROTECTED, R.string.pref_monitor_user_protected), () -> {});
        // Fork (白い熊, 2026-12-13): the health tiles' state colours.
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_STATE_OK, R.string.pref_monitor_state_ok), () -> {});
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_STATE_WATCH, R.string.pref_monitor_state_watch), () -> {});
        addColorRow(monCr, new ColorSpec(ColorPrefs.MONITOR_STATE_ACT, R.string.pref_monitor_state_act), () -> {});
        monContent.addView(monColors);
        monContent.addView(buildMonitorSeparatorElement(inflater, monContent, true));
        monContent.addView(buildMonitorSeparatorElement(inflater, monContent, false));
        container.addView(monGroup);
        // Fork (白い熊, +116): the batch operation log — text size, the timestamp column, and a
        // colour per kind of line. The colours are the orientation: what a page of ten thousand
        // lines is scanned for is where each app starts and which of them went red.
        View logGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(logGroup, R.string.pref_oplog_group);
        LinearLayoutCompat logContent = logGroup.findViewById(R.id.group_content);
        logContent.addView(buildOpLogTextSizeElement(inflater, logContent));
        logContent.addView(buildOpLogTimestampElement(inflater, logContent));
        View logColors = inflater.inflate(R.layout.view_font_element, logContent, false);
        ((AppCompatTextView) logColors.findViewById(R.id.element_label)).setText(R.string.pref_oplog_colors);
        logColors.findViewById(R.id.font_controls).setVisibility(View.GONE);
        LinearLayoutCompat logCr = logColors.findViewById(R.id.color_rows);
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_BATCH, R.string.pref_oplog_batch), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_APP, R.string.pref_oplog_app), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_STAGE, R.string.pref_oplog_stage), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_ITEM, R.string.pref_oplog_item), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_DETAIL, R.string.pref_oplog_detail), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_OK, R.string.pref_oplog_ok), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_FAIL, R.string.pref_oplog_fail), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_FAIL_BG, R.string.pref_oplog_fail_bg), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_FAIL_MARK, R.string.pref_oplog_fail_mark), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_SKIP, R.string.pref_oplog_skip), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_WARN, R.string.pref_oplog_warn), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_TIME, R.string.pref_oplog_time), () -> {});
        addColorRow(logCr, new ColorSpec(ColorPrefs.OPLOG_GUIDE, R.string.pref_oplog_guide), () -> {});
        logContent.addView(logColors);
        container.addView(logGroup);
        // Fork: process detail page — icon size, line padding, and the five text
        // surfaces (each: font family/weight/size + colour, via bindElement).
        View detGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(detGroup, R.string.pref_detail_group);
        LinearLayoutCompat detContent = detGroup.findViewById(R.id.group_content);
        detContent.addView(buildDetailIconElement(inflater, detContent));
        detContent.addView(buildDetailPaddingElement(inflater, detContent));
        for (Cat c : DETAIL_CATS) {
            View el = inflater.inflate(R.layout.view_font_element, detContent, false);
            bindElement(el, c);
            detContent.addView(el);
        }
        container.addView(detGroup);
        // Fork: the selected card's frame (colour + border width + roundness).
        View frameGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(frameGroup, R.string.pref_selframe_group);
        LinearLayoutCompat frameContent = frameGroup.findViewById(R.id.group_content);
        frameContent.addView(buildSelectionFrameElement(inflater, frameContent));
        container.addView(frameGroup);
        // Fork (白い熊, +076): the one swatch that governs this page's own dim-gold — every
        // description, colour-role label and left rule, and the secondary text on the battery and
        // process-monitor screens. The skill asks for a settable role rather than a hard-coded
        // constant; this is it. Changing it recolours the open page live.
        View pageGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(pageGroup, R.string.pref_settings_page_group);
        LinearLayoutCompat pageContent = pageGroup.findViewById(R.id.group_content);
        addColorRow(pageContent,
                new ColorSpec(ColorPrefs.SETTINGS_DESCRIPTION, R.string.pref_color_settings_description),
                () -> { if (mFontsContainer != null) applyDescriptionColor(mFontsContainer); });
        addColorRow(pageContent, new ColorSpec(ForkPalette.HEADING, R.string.palette_heading), () -> {});
        addColorRow(pageContent, new ColorSpec(ForkPalette.DIVIDER, R.string.palette_divider), () -> {});
        // Fork (白い熊, 2026-11-27): the seven section-icon colours of this page — what kind of
        // thing a section is. Heading and chip of a section share one.
        for (String sectionRole : new String[]{ForkPalette.SECTION_BASE, ForkPalette.SECTION_CONTROLS,
                ForkPalette.SECTION_WORDS, ForkPalette.SECTION_FRAME, ForkPalette.SECTION_REACH,
                ForkPalette.SECTION_WARNING, ForkPalette.SECTION_FLASH}) {
            ForkPalette.Role r = ForkPalette.role(sectionRole);
            if (r != null) addColorRow(pageContent, new ColorSpec(sectionRole, r.labelRes), () -> {});
        }
        container.addView(pageGroup);
        // Fork: a reference legend at the TOP of the page — sample chips styled
        // in code to mirror the live list, with what each colour/style means.
        View legendGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(legendGroup, R.string.pref_legend_group);
        LinearLayoutCompat legendContent = legendGroup.findViewById(R.id.group_content);
        buildLegend(inflater, legendContent);
        container.addView(legendGroup, 0);
        // Fork: Export/Import — the FIRST separated section of the page
        // (Kōjiki flow): heading + one tappable row that opens the category
        // panel; the row summary shows the directory and the latest export.
        View eimGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(eimGroup, R.string.settings_eim_title);
        LinearLayoutCompat eimContent = eimGroup.findViewById(R.id.group_content);
        eimContent.addView(buildEimRow());
        // Fork: the 保存復元 automation contract's two rows live INSIDE this
        // section, directly below the Export/Import row — automation is a
        // backup feature, so it belongs where backup lives (never a section
        // of its own; every sister app looks the same here).
        // Fork (白い熊, +151): master switch, then "use a token?", then the token itself — which
        // is only shown when it is actually being asked for. Built in that order because the
        // require-token row has to be able to hide the one below it.
        View automationTokenRow = buildAutomationTokenRow();
        eimContent.addView(buildAutomationSwitchRow());
        eimContent.addView(buildAutomationRequireTokenRow(automationTokenRow));
        eimContent.addView(automationTokenRow);
        // Fork (白い熊, +154): write the migration kit now, rather than waiting for the next
        // backup run to refresh it.
        eimContent.addView(buildMigrationKitRow());
        container.addView(eimGroup, 0);
        // Fork (白い熊, +146): where the app comes back to. One switch, and it sits directly under
        // Export/Import rather than in a section of its own — it is a page-level habit, not a
        // colour, and the page has no other home for one.
        View screensGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(screensGroup, R.string.pref_screens_group);
        LinearLayoutCompat screensContent = screensGroup.findViewById(R.id.group_content);
        screensContent.addView(buildReopenSwitchRow());
        container.addView(screensGroup, 1);
        // Fork (白い熊, APK-vetting chain, item 8): VirusTotal scan settings.
        View vtGroup = inflater.inflate(R.layout.view_font_group, container, false);
        header(vtGroup, R.string.virus_total);
        LinearLayoutCompat vtContent = vtGroup.findViewById(R.id.group_content);
        // Fork (白い熊, +123): look up / look up while roaming / upload / upload while roaming.
        // A row that has nothing to govern while its master is off is dimmed and cannot be tapped.
        final View lookupRoaming = buildVtSwitchRow(R.string.vt_lookup_roaming_title, R.string.vt_lookup_roaming_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.lookupWhileRoaming(),
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal::setLookupWhileRoaming);
        final View uploadRoaming = buildVtSwitchRow(R.string.vt_upload_roaming_title, R.string.vt_upload_roaming_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.uploadWhileRoaming(),
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal::setUploadWhileRoaming);
        final View autoUpload = buildVtAutoUploadRow();
        final View wifiOnly = buildVtWifiOnlyRow();
        vtContent.addView(buildVtSwitchRow(R.string.vt_lookup_title, R.string.vt_lookup_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.lookupEnabled(), on -> {
                    io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.setLookupEnabled(on);
                    setRowEnabled(lookupRoaming, on);
                }));
        vtContent.addView(lookupRoaming);
        vtContent.addView(buildVtSwitchRow(R.string.vt_upload_title, R.string.vt_upload_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.uploadEnabled(), on -> {
                    io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.setUploadEnabled(on);
                    setRowEnabled(uploadRoaming, on);
                    setRowEnabled(autoUpload, on);
                    setRowEnabled(wifiOnly, on);
                }));
        vtContent.addView(uploadRoaming);
        vtContent.addView(autoUpload);
        vtContent.addView(wifiOnly);
        // Fork (白い熊, 2026-12-22): sister apps — neither looked up nor uploaded unless asked for.
        vtContent.addView(buildVtSwitchRow(R.string.vt_sister_lookup_title, R.string.vt_sister_lookup_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.sisterLookupEnabled(),
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal::setSisterLookupEnabled));
        vtContent.addView(buildVtSwitchRow(R.string.vt_sister_upload_title, R.string.vt_sister_upload_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.sisterUploadEnabled(),
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal::setSisterUploadEnabled));
        setRowEnabled(lookupRoaming, io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.lookupEnabled());
        boolean uploads = io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.uploadEnabled();
        setRowEnabled(uploadRoaming, uploads);
        setRowEnabled(autoUpload, uploads);
        setRowEnabled(wifiOnly, uploads);
        vtContent.addView(buildVtRescanAgeRow());
        container.addView(vtGroup);
        // Fork (白い熊, 2026-11-15): Diagnostics — every recording behind its own switch, off by
        // default, then the recorded data (stored, keep-N-days, export, share, purge).
        container.addView(buildDiagGroup(inflater, container));
        // Fork (白い熊, +123): the theme's own colour roles, each in the section of the thing it
        // colours, then Maintenance. They are built after the sections above but take their
        // default place right under Screens (index 2 on), ahead of the per-screen sections.
        int at = 2;
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_base,
                ForkPalette.TEXT, ForkPalette.GROUND, ForkPalette.SELECTION, ForkPalette.TRACK), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_topbar,
                ForkPalette.TOPBAR_BG, ForkPalette.TOPBAR_TEXT,
                ForkPalette.TOOLTIP_BG, ForkPalette.TOOLTIP_FRAME, ForkPalette.TOOLTIP_TEXT), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_buttons,
                ForkPalette.BUTTON_FRAME, ForkPalette.BUTTON_TEXT, ForkPalette.DELETE,
                ForkPalette.RESTORE), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_dialogs,
                ForkPalette.DIALOG_BG, ForkPalette.DIALOG_FRAME, ForkPalette.DIALOG_TEXT), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_menus,
                ForkPalette.MENU_BG, ForkPalette.MENU_FRAME, ForkPalette.MENU_TEXT, ForkPalette.MENU_DIVIDER,
                ForkPalette.SHEET_BG, ForkPalette.SHEET_FRAME), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_switches,
                ForkPalette.SWITCH_ON, ForkPalette.SWITCH_OFF), at++);
        container.addView(buildPaletteGroup(inflater, container, R.string.palette_group_icons,
                ForkPalette.ICON_CONNECT, ForkPalette.ICON_MESSAGE, ForkPalette.ICON_CONTACT,
                ForkPalette.ICON_SHARE, ForkPalette.ICON_VIEW, ForkPalette.ICON_BLOCK), at);
        addItemRoles(inflater, container);
        // Fork (白い熊, 2026-12-15): the filter look's colours and measures.
        container.addView(buildFilterGroup(inflater, container));
        container.addView(buildMaintenanceGroup(inflater, container));
        // Fork (白い熊, 2026-11-27): "App language" — the first section and the first chip. Its
        // place comes from the registry in UiPageSections, not from where it is built.
        container.addView(buildLanguageGroup(inflater, container));
        // Every row from the shared element layouts gets its icon, then the page is laid out:
        // the settings pill, the chip index, the sections folded and in the stored order.
        UiRowIcons.sweep(container);
        UiPageSections.arrange(container, view.findViewById(R.id.fonts_scroll), buildAppSettingsPill());
        // Fork (白い熊, +076): apply the settable description colour over the whole page in one pass.
        // When the role sits at its default this is a no-op, so an untouched install looks exactly
        // as it did before the role existed.
        applyDescriptionColor(container);
    }

    /**
     * Fork (白い熊, +123): a section heading. The tag is the section's stable id for the stored
     * order and fold state ({@link UiPageSections}) — the entry name of the title string, so
     * <b>never rename a section's title string</b>; change its text instead.
     */
    private void header(@NonNull View group, @StringRes int titleRes) {
        ((AppCompatTextView) group.findViewById(R.id.group_header)).setText(titleRes);
        group.setTag(R.id.fork_section_id, getResources().getResourceEntryName(titleRes));
    }

    /** Fork (+123): one section of the theme's colour roles — a swatch row per role. */
    @NonNull
    private View buildPaletteGroup(@NonNull LayoutInflater inflater, @NonNull ViewGroup container,
                                   @StringRes int titleRes, @NonNull String... roles) {
        View group = inflater.inflate(R.layout.view_font_group, container, false);
        header(group, titleRes);
        LinearLayoutCompat content = group.findViewById(R.id.group_content);
        final float density = getResources().getDisplayMetrics().density;
        LinearLayoutCompat rows = new LinearLayoutCompat(requireContext());
        rows.setOrientation(LinearLayoutCompat.VERTICAL);
        rows.setPaddingRelative(Math.round(72 * density), Math.round(4 * density),
                Math.round(16 * density), Math.round(4 * density));
        for (String key : roles) {
            ForkPalette.Role role = ForkPalette.role(key);
            if (role != null) addColorRow(rows, new ColorSpec(key, role.labelRes), () -> {});
        }
        content.addView(rows);
        return group;
    }

    /**
     * Fork (白い熊, +129): where each area of item roles is listed — the id of the section that
     * already covers those screens, or the title of a section of its own. The areas are the ones
     * {@code tools/fork_colour_roles.py} sorts the layouts into.
     */
    private static final Object[][] ITEM_AREAS = {
            {"main", R.string.pref_font_group_main_list},
            {"details", R.string.pref_font_group_app_details},
            {"monitor", R.string.pref_monitor_group},
            {"oplog", R.string.pref_oplog_group},
            {"dialogs", R.string.palette_group_dialogs},
            {"menus", R.string.palette_group_menus},
            {"uipage", R.string.pref_settings_page_group},
            {"vt", R.string.virus_total},
            {"settings", R.string.palette_group_settings_screens},
            {"fm", R.string.palette_group_fm},
            {"logs", R.string.palette_group_logs},
            {"other", R.string.palette_group_other_screens},
            {"shapes", R.string.palette_group_shapes},
            {"theme", R.string.palette_group_theme},
    };

    /**
     * Fork (白い熊, +129): every item of the XML has a colour role of its own
     * ({@link ForkPalette#ITEMS}, made at build time). Each is listed in the section its screens
     * belong to, under one caption; an area with no section yet gets one.
     */
    private void addItemRoles(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat container) {
        final float density = getResources().getDisplayMetrics().density;
        for (Object[] area : ITEM_AREAS) {
            List<ForkPalette.Item> items = new ArrayList<>();
            for (ForkPalette.Item item : ForkPalette.ITEMS) {
                if (item.area.equals(area[0])) items.add(item);
            }
            if (items.isEmpty()) continue;
            int titleRes = (Integer) area[1];
            String id = getResources().getResourceEntryName(titleRes);
            View group = null;
            for (int i = 0; i < container.getChildCount(); i++) {
                if (id.equals(container.getChildAt(i).getTag(R.id.fork_section_id))) {
                    group = container.getChildAt(i);
                    break;
                }
            }
            if (group == null) {
                group = inflater.inflate(R.layout.view_font_group, container, false);
                header(group, titleRes);
                container.addView(group);
            }
            LinearLayoutCompat content = group.findViewById(R.id.group_content);
            LinearLayoutCompat rows = new LinearLayoutCompat(requireContext());
            rows.setOrientation(LinearLayoutCompat.VERTICAL);
            rows.setPaddingRelative(Math.round(72 * density), Math.round(8 * density),
                    Math.round(16 * density), Math.round(4 * density));
            AppCompatTextView caption = new AppCompatTextView(requireContext());
            caption.setText(R.string.palette_items_caption);
            caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            caption.setTextColor(ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION));
            caption.setPadding(0, 0, 0, Math.round(4 * density));
            rows.addView(caption);
            for (ForkPalette.Item item : items) {
                addColorRow(rows, new ColorSpec(item.key, itemLabel(item)), () -> {});
            }
            content.addView(rows);
        }
    }

    @NonNull
    private CharSequence itemLabel(@NonNull ForkPalette.Item item) {
        String base;
        ForkPalette.Role role = ForkPalette.role(item.base);
        ForkPalette.Item parent = ForkPalette.item(item.base);
        if (role != null) base = getString(role.labelRes);
        else if (parent != null) base = parent.attribute != null ? parent.attribute : parent.key;
        else base = getString(R.string.pref_color_settings_description);
        String middle;
        if (item.attribute != null) {
            middle = item.attribute;
        } else {
            int kind;
            switch (item.kind) {
                case 't': kind = R.string.palette_item_kind_text; break;
                case 'i': kind = R.string.palette_item_kind_icons; break;
                case 'g': kind = R.string.palette_item_kind_ground; break;
                case 'f': kind = R.string.palette_item_kind_frame; break;
                default: kind = R.string.palette_item_kind_other; break;
            }
            middle = getString(kind);
        }
        if (item.what == null) return getString(R.string.palette_item_label_2, middle, base);
        return getString(R.string.palette_item_label_3, item.what.replace('_', ' '), middle, base);
    }

    /**
     * Fork (白い熊, 2026-11-27): "App language" — one row, "Language: ‹current›", a main pill
     * with a › that opens the picker ({@link UiLanguage}).
     */
    @NonNull
    private View buildLanguageGroup(@NonNull LayoutInflater inflater, @NonNull ViewGroup container) {
        View group = inflater.inflate(R.layout.view_font_group, container, false);
        header(group, R.string.ui_language_group);
        LinearLayoutCompat content = group.findViewById(R.id.group_content);
        View row = actionRow(R.string.ui_language_row, pillSummary(getString(R.string.ui_language_row_desc)),
                true, true, v -> UiLanguage.showPicker(requireActivity()));
        View title = row.findViewWithTag(ACTION_TITLE_TAG);
        if (title instanceof AppCompatTextView) {
            ((AppCompatTextView) title).setText(getString(R.string.ui_language_row,
                    UiLanguage.currentName(requireContext())));
            UiRowIcons.set((AppCompatTextView) title, R.drawable.ic_translate, ForkPalette.ICON_VIEW);
        }
        content.addView(row);
        return group;
    }

    private static final String ACTION_TITLE_TAG = "fork_action_title";

    /**
     * Fork (白い熊, 2026-12-15): “Filters” — every colour and measure of the filter look
     * ({@code filterlook/FilterStyle}): the field, the count, the badge, the panel, the meaning
     * colours of states and chips, the frames, the glow and the share bar. A colour row per role,
     * a slider per measure; a measure that was changed shows “Reset”.
     */
    @NonNull
    private View buildFilterGroup(@NonNull LayoutInflater inflater, @NonNull ViewGroup container) {
        View group = inflater.inflate(R.layout.view_font_group, container, false);
        header(group, R.string.fl_ui_group);
        LinearLayoutCompat content = group.findViewById(R.id.group_content);
        final float density = getResources().getDisplayMetrics().density;
        LinearLayoutCompat rows = new LinearLayoutCompat(requireContext());
        rows.setOrientation(LinearLayoutCompat.VERTICAL);
        rows.setPaddingRelative(Math.round(72 * density), Math.round(4 * density),
                Math.round(16 * density), Math.round(4 * density));
        String[] keys = io.github.muntashirakon.AppManager.filterlook.FilterStyle.COLOR_KEYS;
        int[] labels = io.github.muntashirakon.AppManager.filterlook.FilterStyle.COLOR_LABELS;
        for (int i = 0; i < keys.length; i++) {
            addColorRow(rows, new ColorSpec(keys[i], labels[i]), () -> {});
        }
        for (io.github.muntashirakon.AppManager.filterlook.FilterStyle.Measure m
                : io.github.muntashirakon.AppManager.filterlook.FilterStyle.MEASURES) {
            rows.addView(buildFilterMeasureRow(m, density));
        }
        content.addView(rows);
        return group;
    }

    @NonNull
    private View buildFilterMeasureRow(@NonNull io.github.muntashirakon.AppManager.filterlook.FilterStyle.Measure m,
                                       float density) {
        final Context ctx = requireContext();
        LinearLayoutCompat box = new LinearLayoutCompat(ctx);
        box.setOrientation(LinearLayoutCompat.VERTICAL);
        box.setPadding(0, Math.round(6 * density), 0, Math.round(2 * density));
        LinearLayoutCompat top = new LinearLayoutCompat(ctx);
        top.setOrientation(LinearLayoutCompat.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        AppCompatTextView label = new AppCompatTextView(ctx);
        label.setText(m.labelRes);
        label.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.SETTINGS_DESCRIPTION));
        top.addView(label, new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        AppCompatTextView value = new AppCompatTextView(ctx);
        value.setPadding(Math.round(8 * density), 0, Math.round(8 * density), 0);
        top.addView(value);
        AppCompatTextView reset = new AppCompatTextView(ctx);
        reset.setText(R.string.fl_measure_reset);
        io.github.muntashirakon.AppManager.utils.Pills.plain(reset, false);
        top.addView(reset);
        box.addView(top);
        AppCompatSeekBar seek = new AppCompatSeekBar(ctx);
        int steps = Math.round((m.max - m.min) / m.step);
        seek.setMax(steps);
        box.addView(seek, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Runnable render = () -> {
            float v = io.github.muntashirakon.AppManager.filterlook.FilterStyle.get(ctx, m);
            value.setText(String.format(Locale.US, m.step < 1f ? "%.2f %s" : "%.0f %s", v, m.unit));
            seek.setProgress(Math.round((v - m.min) / m.step));
            reset.setVisibility(io.github.muntashirakon.AppManager.filterlook.FilterStyle.isSet(ctx, m)
                    ? View.VISIBLE : View.GONE);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                io.github.muntashirakon.AppManager.filterlook.FilterStyle.set(ctx, m, m.min + progress * m.step);
                render.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        reset.setOnClickListener(v -> {
            io.github.muntashirakon.AppManager.filterlook.FilterStyle.reset(ctx, m);
            render.run();
        });
        return box;
    }

    /** Fork (+123): Maintenance — the page's own housekeeping. */
    @NonNull
    private View buildMaintenanceGroup(@NonNull LayoutInflater inflater, @NonNull ViewGroup container) {
        View group = inflater.inflate(R.layout.view_font_group, container, false);
        header(group, R.string.ui_maintenance_group);
        LinearLayoutCompat content = group.findViewById(R.id.group_content);
        content.addView(actionRow(R.string.ui_reset_section_order,
                pillSummary(getString(R.string.ui_reset_section_order_desc)), false, false, v -> {
                    UiPageSections.resetOrder(requireContext());
                    requireActivity().recreate();
                }));
        // Fork (白い熊, 2026-11-27): every colour of this page back to its default, after a
        // confirmation. A single colour is reset from its own picker ("Reset to default").
        // Fork (白い熊, 2026-12-15): the filter look's drag order and pins, on every screen.
        content.addView(actionRow(R.string.fl_reset_order,
                pillSummary(getString(R.string.fl_reset_order_desc)), false, false, v -> {
                    io.github.muntashirakon.AppManager.filterlook.FilterLookPrefs.resetOrder(requireContext());
                    UIUtils.displayShortToast(R.string.fl_reset_order_done);
                }));
        content.addView(actionRow(R.string.ui_reset_all_colours,
                pillSummary(getString(R.string.ui_reset_all_colours_desc)), false, false, v ->
                        Pills.danger(io.github.muntashirakon.AppManager.utils.ForkDialog.present(
                                io.github.muntashirakon.AppManager.utils.ForkDialog.builder(requireContext())
                                        .setTitle(R.string.ui_reset_all_colours)
                                        .setMessage(R.string.ui_reset_all_colours_confirm)
                                        // Fork: the safe choice is the main button (see Pills).
                                        .setNegativeButton(R.string.ui_reset_all_colours, (d, w) -> {
                                            ColorPrefs.resetAll(requireContext());
                                            requireActivity().recreate();
                                        })
                                        .setPositiveButton(R.string.cancel, null)))));
        return group;
    }

    /**
     * Fork (+123): the first element of the page — the thick pill that leads to the app's own
     * settings. Not a section: it is pinned above the chip index and never reorders.
     */
    @NonNull
    private View buildAppSettingsPill() {
        View row = actionRow(R.string.ui_app_settings, pillSummary(getString(R.string.ui_app_settings_desc)),
                true, true, v -> startActivity(new android.content.Intent(requireContext(),
                        io.github.muntashirakon.AppManager.settings.SettingsActivity.class)));
        final float density = getResources().getDisplayMetrics().density;
        row.setPaddingRelative(Math.round(16 * density), Math.round(6 * density),
                Math.round(16 * density), Math.round(2 * density));
        return row;
    }

    /**
     * Fork (白い熊, +076): paint every description/left-rule drawn in the <em>currently applied</em>
     * dim gold with the {@link ColorPrefs#SETTINGS_DESCRIPTION} role. The labels and rules are
     * coloured in XML (so an unset role still renders), so the role governs them through this
     * recolour rather than through a resource — the same shape as the list's "reopen to refresh",
     * except here it also runs live when the swatch changes.
     */
    private void applyDescriptionColor(@NonNull View root) {
        int from = mDescColorApplied != 0
                ? mDescColorApplied
                : ContextCompat.getColor(requireContext(), R.color.settings_description);
        int role = ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION);
        if (from != role) recolorMatching(root, from, role);
        mDescColorApplied = role;
    }

    /**
     * Recolour every {@link TextView} whose ink is exactly {@code from}, and every flat-colour
     * background (the left rules) at {@code from}, to {@code to}. The only things painted in the
     * description dim gold are the descriptions and the left rules, so matching on the colour is
     * precise — nothing else on the page uses that value.
     */
    private void recolorMatching(@NonNull View v, int from, int to) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                recolorMatching(g.getChildAt(i), from, to);
            }
            return;
        }
        if (v instanceof TextView && ((TextView) v).getCurrentTextColor() == from) {
            ((TextView) v).setTextColor(to);
        }
        android.graphics.drawable.Drawable bg = v.getBackground();
        if (bg instanceof android.graphics.drawable.ColorDrawable
                && ((android.graphics.drawable.ColorDrawable) bg).getColor() == from) {
            v.setBackgroundColor(to);
        }
    }

    /**
     * Fork: the Export/Import row. This is the page's <b>main</b> pressable row — the section's one
     * panel — so it is the thick (3dp) bold pill with a › (it opens the category panel), per the
     * black-yellow pill rule for settings pages. Its summary (the export directory + latest export)
     * is re-queried on every page open and whenever the panel closes.
     */
    @NonNull
    private View buildEimRow() {
        AppCompatTextView summary = pillSummary(getString(R.string.settings_eim_desc));
        refreshEimSummary(summary);
        return actionRow(R.string.settings_eim_title, summary, true, true,
                v -> SettingsExportImportPanel.show(requireActivity(),
                        () -> refreshEimSummary(summary),
                        () -> requireActivity().getOnBackPressedDispatcher().onBackPressed()));
    }

    @NonNull
    private View buildDiagGroup(@NonNull LayoutInflater inflater, @NonNull ViewGroup container) {
        final float density = getResources().getDisplayMetrics().density;
        final Context app = requireContext().getApplicationContext();
        View group = inflater.inflate(R.layout.view_font_group, container, false);
        header(group, R.string.diag_group);
        LinearLayoutCompat content = group.findViewById(R.id.group_content);

        addLegendHeader(content, R.string.diag_sub_monitor, density);
        content.addView(buildVtSwitchRow(R.string.diag_watch_title, R.string.diag_watch_desc,
                io.github.muntashirakon.AppManager.diag.ForkDiag.isWatchOn(app),
                on -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.setWatchOn(app, on);
                    io.github.muntashirakon.AppManager.processreaper.ForkWatchService.sync(app);
                })));
        content.addView(buildVtSwitchRow(R.string.diag_forkstart_title, R.string.diag_forkstart_desc,
                io.github.muntashirakon.AppManager.diag.ForkDiag.isOn(app,
                        io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_FORKSTART),
                on -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.setOn(app,
                            io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_FORKSTART, on);
                    refreshDiagStored();
                })));
        content.addView(buildVtSwitchRow(R.string.diag_kernelmem_title, R.string.diag_kernelmem_desc,
                io.github.muntashirakon.AppManager.diag.ForkDiag.isOn(app,
                        io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_KERNELMEM),
                on -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.setOn(app,
                            io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_KERNELMEM, on);
                    refreshDiagStored();
                })));
        content.addView(buildVtSwitchRow(R.string.diag_filterpool_title, R.string.diag_filterpool_desc,
                io.github.muntashirakon.AppManager.diag.ForkDiag.isOn(app,
                        io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_FILTERPOOL),
                on -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.setOn(app,
                            io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_FILTERPOOL, on);
                    refreshDiagStored();
                })));
        // Fork (白い熊, 2026-12-27): heavy load — the recording, and the two warnings of the watch.
        content.addView(buildVtSwitchRow(R.string.diag_load_title, R.string.diag_load_desc,
                io.github.muntashirakon.AppManager.diag.ForkDiag.isOn(app,
                        io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_LOAD),
                on -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.setOn(app,
                            io.github.muntashirakon.AppManager.diag.ForkDiag.KIND_LOAD, on);
                    refreshDiagStored();
                })));
        content.addView(buildVtSwitchRow(R.string.diag_load_warn_title, R.string.diag_load_warn_desc,
                io.github.muntashirakon.AppManager.processreaper.LoadWatch.isWarnOn(app),
                on -> io.github.muntashirakon.AppManager.processreaper.LoadWatch.setWarnOn(app, on)));
        content.addView(buildVtSwitchRow(R.string.diag_restart_warn_title, R.string.diag_restart_warn_desc,
                io.github.muntashirakon.AppManager.processreaper.FilterPool.isRestartWarnOn(app),
                on -> io.github.muntashirakon.AppManager.processreaper.FilterPool.setRestartWarnOn(app, on)));

        addLegendHeader(content, R.string.diag_sub_data, density);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(R.string.diag_stored_title));
        mDiagStored = pillSummary("…");
        texts.addView(mDiagStored);
        LinearLayoutCompat stored = automationRow(texts);
        stored.setClickable(false);
        stored.setFocusable(false);
        content.addView(stored);
        refreshDiagStored();

        View keep = inflater.inflate(R.layout.view_separator_element, content, false);
        ((AppCompatTextView) keep.findViewById(R.id.element_label)).setText(R.string.diag_keep_title);
        ((AppCompatTextView) keep.findViewById(R.id.sep_sublabel)).setText(R.string.diag_keep_hint);
        final AppCompatTextView keepValue = keep.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar keepSeek = keep.findViewById(R.id.sep_width_seek);
        keepSeek.setMax(io.github.muntashirakon.AppManager.diag.ForkDiag.MAX_KEEP_DAYS);
        final Runnable render = () -> {
            int d = io.github.muntashirakon.AppManager.diag.ForkDiag.getKeepDays(app);
            keepValue.setText(d <= 0 ? getString(R.string.diag_keep_all) : getString(R.string.diag_keep_days, d));
            keepSeek.setProgress(d);
        };
        render.run();
        keepSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                io.github.muntashirakon.AppManager.diag.ForkDiag.setKeepDays(app, progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        content.addView(keep);

        content.addView(actionRow(R.string.diag_export, pillSummary(getString(R.string.diag_export_desc)), true, true,
                v -> {
                    try {
                        mDiagExport.launch(io.github.muntashirakon.AppManager.diag.ForkDiag.exportStartUri());
                    } catch (Throwable t) {
                        UIUtils.displayLongToast(getString(R.string.diag_export_failed));
                    }
                }));
        content.addView(actionRow(R.string.diag_share, pillSummary(getString(R.string.diag_share_desc)), false, true,
                v -> ThreadUtils.postOnBackgroundThread(() -> {
                    android.content.Intent share = io.github.muntashirakon.AppManager.diag.ForkDiag.shareIntent(app);
                    ThreadUtils.postOnMainThread(() -> {
                        if (!isAdded()) return;
                        if (share == null) UIUtils.displayShortToast(getString(R.string.diag_stored_none));
                        else startActivity(share);
                    });
                })));
        content.addView(actionRow(R.string.diag_purge, pillSummary(getString(R.string.diag_purge_desc)), false, false,
                v -> ThreadUtils.postOnBackgroundThread(() -> {
                    io.github.muntashirakon.AppManager.diag.ForkDiag.Inventory inv =
                            io.github.muntashirakon.AppManager.diag.ForkDiag.inventory(app);
                    ThreadUtils.postOnMainThread(() -> {
                        if (!isAdded()) return;
                        if (inv.files == 0) {
                            UIUtils.displayShortToast(getString(R.string.diag_stored_none));
                            return;
                        }
                        // The warning says what goes: how many, how big, which kinds and days.
                        StringBuilder what = new StringBuilder();
                        for (java.util.Map.Entry<String, List<String>> e : inv.perKind.entrySet()) {
                            if (what.length() > 0) what.append("\n\n");
                            what.append(e.getKey()).append(":\n").append(TextUtils.join("\n", e.getValue()));
                        }
                        ForkDialog.present(ForkDialog.builder(requireContext())
                                .setTitle(R.string.diag_purge)
                                .setMessage(getString(R.string.diag_purge_warning, inv.files,
                                        android.text.format.Formatter.formatShortFileSize(app, inv.bytes), what))
                                // Fork: the safe choice is the main button (see Pills).
                                .setPositiveButton(R.string.cancel, null)
                                .setNegativeButton(R.string.diag_purge_confirm, (d, w) ->
                                        ThreadUtils.postOnBackgroundThread(() -> {
                                            int n = io.github.muntashirakon.AppManager.diag.ForkDiag.purge(app);
                                            ThreadUtils.postOnMainThread(() -> UIUtils.displayShortToast(
                                                    app.getString(R.string.diag_purged, n)));
                                            refreshDiagStored();
                                        })));
                    });
                })));
        return group;
    }

    /** Count the stored recordings off the main thread and show files, size and day span. */
    private void refreshDiagStored() {
        Context c = getContext();  // also called from a worker, possibly after the page is gone
        if (c == null) return;
        final Context app = c.getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            io.github.muntashirakon.AppManager.diag.ForkDiag.Inventory inv =
                    io.github.muntashirakon.AppManager.diag.ForkDiag.inventory(app);
            String text = inv.files == 0 ? app.getString(R.string.diag_stored_none)
                    : app.getString(R.string.diag_stored_value, inv.files,
                    android.text.format.Formatter.formatShortFileSize(app, inv.bytes), inv.firstDay, inv.lastDay);
            ThreadUtils.postOnMainThread(() -> {
                if (mDiagStored != null) mDiagStored.setText(text);
            });
        });
    }

    /**
     * Fork (白い熊, 2026-11-07): a pressable settings row drawn as the black-yellow pill — an
     * outlined pill (never filled) holding the label, its explanation beneath it in dim gold. A
     * thick 3dp bold frame for the section's main action, a thin 1.25dp frame otherwise; a › at the
     * right when it opens something, none when it acts in place. Mirrors 白い熊 読書's
     * {@code DokshoUiActivity.actionRow}.
     */
    @NonNull
    private View actionRow(@StringRes int titleRes, @Nullable AppCompatTextView summary,
                           boolean main, boolean opens, @NonNull View.OnClickListener onClick) {
        final float density = getResources().getDisplayMetrics().density;
        // Fork (+123): the role of the row decides the icon's colour, and a deleting row is red
        // all over; frame and label are otherwise the button roles.
        String name = getResources().getResourceEntryName(titleRes);
        String role = UiRowIcons.roleOf(name);
        boolean destructive = ForkPalette.DELETE.equals(role);
        final int frameInk = ForkPalette.get(requireContext(), destructive ? ForkPalette.DELETE : ForkPalette.BUTTON_FRAME);
        final int ink = destructive ? frameInk : ForkPalette.get(requireContext(), ForkPalette.BUTTON_TEXT);
        // The pill and its explanation stack vertically; the whole item is then wrapped with the
        // skill's dim-gold left rule, which spans pill + explanation (白い熊). Minimal padding.
        LinearLayoutCompat row = new LinearLayoutCompat(requireContext());
        row.setOrientation(LinearLayoutCompat.VERTICAL);

        LinearLayoutCompat pill = new LinearLayoutCompat(requireContext());
        pill.setOrientation(LinearLayoutCompat.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPaddingRelative(Math.round(16 * density), Math.round(9 * density),
                Math.round(16 * density), Math.round(9 * density));
        pill.setBackground(io.github.muntashirakon.AppManager.utils.Pills.frame(requireContext(), main, frameInk));
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setOnClickListener(onClick);

        AppCompatTextView title = new AppCompatTextView(requireContext());
        title.setText(titleRes);
        title.setTag(ACTION_TITLE_TAG);
        title.setTextColor(ink);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(null, main ? Typeface.BOLD : Typeface.NORMAL);
        UiRowIcons.set(title, UiRowIcons.glyphFor(name), role);
        pill.addView(title, new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (opens) {
            AppCompatTextView chevron = new AppCompatTextView(requireContext());
            chevron.setText("›");
            chevron.setTextColor(ink);
            chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            chevron.setTypeface(null, main ? Typeface.BOLD : Typeface.NORMAL);
            chevron.setIncludeFontPadding(false);
            LinearLayoutCompat.LayoutParams clp = new LinearLayoutCompat.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(Math.round(10 * density));
            pill.addView(chevron, clp);
        }
        // The pill hugs its label (白い熊, 2026-11-09): a short action stretched across the line
        // reads as a banner, not a button.
        row.addView(pill, new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (summary != null) {
            summary.setPaddingRelative(Math.round(16 * density), Math.round(3 * density), 0, 0);
            row.addView(summary);
        }
        // Wrap pill + explanation with the left rule, at minimal vertical padding; the pill's own
        // inner padding (≈9dp) stays, so the touch target is still easy to hit.
        LinearLayoutCompat outer = new LinearLayoutCompat(requireContext());
        outer.setOrientation(LinearLayoutCompat.HORIZONTAL);
        outer.setPaddingRelative(Math.round(60 * density), Math.round(3 * density),
                Math.round(16 * density), Math.round(3 * density));
        outer.addView(leftRule(density));
        outer.addView(row, new LinearLayoutCompat.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return outer;
    }

    /** A dim-gold explanation line for an {@link #actionRow} pill. */
    @NonNull
    private AppCompatTextView pillSummary(@Nullable CharSequence text) {
        AppCompatTextView sum = new AppCompatTextView(requireContext());
        sum.setTextColor(ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION));
        sum.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        if (!TextUtils.isEmpty(text)) {
            sum.setText(text);
        }
        return sum;
    }

    /**
     * Fork: an Export/Import section row in the kxkb item style — a vertical
     * text block (16sp title over a 13sp dim summary, 72dp indent, ripple)
     * with room for a trailing control.
     */
    @NonNull
    private LinearLayoutCompat automationRow(@NonNull LinearLayoutCompat texts) {
        final float density = getResources().getDisplayMetrics().density;
        LinearLayoutCompat row = new LinearLayoutCompat(requireContext());
        row.setOrientation(LinearLayoutCompat.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        // Fork (白い熊): minimal vertical padding (2dp — the skill's row-padding rule); the text
        // stays at its ~72dp indent, with the dim-gold left rule sitting ~12dp before it.
        row.setPaddingRelative(Math.round(60 * density), Math.round(2 * density),
                Math.round(16 * density), Math.round(2 * density));
        TypedValue ripple = new TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        row.setBackgroundResource(ripple.resourceId);
        row.setClickable(true);
        row.setFocusable(true);
        // The skill's left rule: a thin dim-gold bar down the whole item's left edge, ~10dp before
        // the text. It marks a settings item that carries an explanation.
        row.addView(leftRule(density));
        texts.setOrientation(LinearLayoutCompat.VERTICAL);
        row.addView(texts, new LinearLayoutCompat.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** The skill's 2dp dim-gold left rule — the whole item's height, a 10dp gap before the text. */
    private View leftRule(float density) {
        View bar = new View(requireContext());
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                Math.round(2 * density), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMarginEnd(Math.round(10 * density));
        bar.setLayoutParams(lp);
        bar.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.settings_description));
        return bar;
    }

    @NonNull
    private AppCompatTextView rowTitle(@StringRes int textRes) {
        AppCompatTextView tv = new AppCompatTextView(requireContext());
        tv.setText(textRes);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        // Fork (白い熊): the skill's row label is bold, so a bold tag below can never outweigh it.
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        // Fork (+123): every row has an icon, coloured by what the row does.
        UiRowIcons.auto(tv, textRes);
        return tv;
    }

    @NonNull
    private AppCompatTextView rowSummary(@StringRes int textRes) {
        AppCompatTextView tv = new AppCompatTextView(requireContext());
        tv.setText(textRes);
        tv.setTextColor(ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        return tv;
    }

    /**
     * Fork: the automation master switch (保存復元 contract). Default OFF —
     * nothing in {@code StateExportReceiver} is reachable until this is on.
     */
    /**
     * Fork (白い熊, +146): reopen the screen the app was left on. Default ON — it is what the app
     * already tries to do while the task survives (+97), and this only makes it survive the task.
     */
    // Fork (白い熊, APK-vetting chain, item 8): a themed switch row, same shape as buildReopenSwitchRow.
    @NonNull
    private View buildVtSwitchRow(@StringRes int titleRes, @StringRes int descRes,
                                  boolean initial, @NonNull androidx.core.util.Consumer<Boolean> onChange) {
        final int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(titleRes));
        texts.addView(rowSummary(descRes));
        LinearLayoutCompat row = automationRow(texts);
        MaterialSwitch sw = (MaterialSwitch) View.inflate(requireContext(), R.layout.item_switch, null);
        sw.setLayoutParams(new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        io.github.muntashirakon.AppManager.utils.ForkSwitch.outline(sw);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((v, checked) -> onChange.accept(checked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /** Fork (+123): a row whose master switch is off — dimmed to 38 %, and deaf to taps. */
    private static void setRowEnabled(@NonNull View row, boolean enabled) {
        row.setAlpha(enabled ? 1f : 0.38f);
        setEnabledDeep(row, enabled);
    }

    private static void setEnabledDeep(@NonNull View v, boolean enabled) {
        v.setEnabled(enabled);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) setEnabledDeep(g.getChildAt(i), enabled);
        }
    }

    @NonNull
    private View buildVtAutoUploadRow() {
        // "Upload automatically" is the inverse of the stored prompt-before-upload flag.
        return buildVtSwitchRow(R.string.vt_upload_auto_title, R.string.vt_upload_auto_desc,
                !io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.promptBeforeUpload(),
                checked -> io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal
                        .setPromptBeforeUpload(!checked));
    }

    @NonNull
    private View buildVtWifiOnlyRow() {
        return buildVtSwitchRow(R.string.vt_wifi_only_title, R.string.vt_wifi_only_desc,
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.uploadOnWifiOnly(),
                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal::setUploadOnWifiOnly);
    }

    @NonNull
    private View buildVtRescanAgeRow() {
        AppCompatTextView summary = pillSummary(rescanAgeSummary());
        return actionRow(R.string.vt_rescan_age_title, summary, false, false, v ->
                new io.github.muntashirakon.dialog.TextInputDialogBuilder(requireContext(), R.string.vt_rescan_age_title)
                        .setTitle(R.string.vt_rescan_age_title)
                        .setInputText(String.valueOf(io.github.muntashirakon.AppManager.settings.Prefs
                                .VirusTotal.getRescanAgeDays()))
                        .setInputInputType(android.text.InputType.TYPE_CLASS_NUMBER)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.save, (d, w, text, checked) -> {
                            try {
                                int days = Integer.parseInt(text.toString().trim());
                                io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.setRescanAgeDays(days);
                                summary.setText(rescanAgeSummary());
                            } catch (NumberFormatException ignored) {
                            }
                        })
                        .show());
    }

    @NonNull
    private CharSequence rescanAgeSummary() {
        int days = io.github.muntashirakon.AppManager.settings.Prefs.VirusTotal.getRescanAgeDays();
        return getString(R.string.vt_rescan_age_desc) + "  ·  " + getString(R.string.vt_rescan_age_value, days);
    }

    @NonNull
    private View buildReopenSwitchRow() {
        final Context appContext = requireContext().getApplicationContext();
        final int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(R.string.pref_reopen_last_screen));
        texts.addView(rowSummary(R.string.pref_reopen_last_screen_desc));
        LinearLayoutCompat row = automationRow(texts);

        MaterialSwitch sw = (MaterialSwitch) View.inflate(requireContext(), R.layout.item_switch, null);
        sw.setLayoutParams(new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        io.github.muntashirakon.AppManager.utils.ForkSwitch.outline(sw);
        sw.setChecked(LastScreenPrefs.isEnabled(appContext));
        sw.setOnCheckedChangeListener((v, checked) -> LastScreenPrefs.setEnabled(appContext, checked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /**
     * Fork (白い熊, +154): deposit the two APKs, the state archive and the marker at the backup
     * root — the set a clean phone needs before it can read a backup at all.
     */
    @NonNull
    private View buildMigrationKitRow() {
        final Context appContext = requireContext().getApplicationContext();
        // A regular (thin) pill with no › — it acts in place (writes the kit to disk) rather than
        // opening a screen.
        return actionRow(R.string.migration_kit_row, pillSummary(getString(R.string.migration_kit_row_desc)),
                false, false, v -> {
                    UIUtils.displayShortToast(R.string.migration_kit_writing);
                    ThreadUtils.postOnBackgroundThread(() -> {
                        String where;
                        try {
                            where = MigrationKit.write(appContext).getFilePath();
                        } catch (Throwable th) {
                            ThreadUtils.postOnMainThread(() -> UIUtils.displayLongToast(R.string.failed));
                            return;
                        }
                        ThreadUtils.postOnMainThread(() ->
                                UIUtils.displayLongToast(R.string.migration_kit_written, where));
                    });
                });
    }

    /**
     * Fork (白い熊, +151): whether a caller must present the token at all.
     *
     * <p>Off by default — the v2 shape of the sister-app contract. The token row below is
     * hidden while it is off, because a secret you are not being asked for is furniture.
     */
    @NonNull
    private View buildAutomationRequireTokenRow(@NonNull View tokenRow) {
        final Context appContext = requireContext().getApplicationContext();
        final int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(R.string.settings_automation_require_token));
        texts.addView(rowSummary(R.string.settings_automation_require_token_desc));
        LinearLayoutCompat row = automationRow(texts);

        MaterialSwitch sw = (MaterialSwitch) View.inflate(requireContext(), R.layout.item_switch, null);
        sw.setLayoutParams(new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        io.github.muntashirakon.AppManager.utils.ForkSwitch.outline(sw);
        boolean required = AutomationAuth.isTokenRequired(appContext);
        sw.setChecked(required);
        tokenRow.setVisibility(required ? View.VISIBLE : View.GONE);
        sw.setOnCheckedChangeListener((v, checked) -> {
            AutomationAuth.setTokenRequired(appContext, checked);
            tokenRow.setVisibility(checked ? View.VISIBLE : View.GONE);
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    @NonNull
    private View buildAutomationSwitchRow() {
        final Context appContext = requireContext().getApplicationContext();
        final int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(R.string.settings_automation_switch));
        texts.addView(rowSummary(R.string.settings_automation_switch_desc));
        LinearLayoutCompat row = automationRow(texts);

        MaterialSwitch sw = (MaterialSwitch) View.inflate(requireContext(), R.layout.item_switch, null);
        sw.setLayoutParams(new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        io.github.muntashirakon.AppManager.utils.ForkSwitch.outline(sw);
        sw.setChecked(AutomationAuth.isEnabled(appContext));
        sw.setOnCheckedChangeListener((v, checked) -> AutomationAuth.setEnabled(appContext, checked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    /**
     * Fork: the automation token row — shows it abbreviated, copies the full
     * value on tap, and carries a Regenerate action that warns pasted copies
     * (自由作業盤's 「保存復元の設定」) go stale.
     */
    @NonNull
    private View buildAutomationTokenRow() {
        final Context appContext = requireContext().getApplicationContext();
        final float density = getResources().getDisplayMetrics().density;
        final int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        LinearLayoutCompat texts = new LinearLayoutCompat(requireContext());
        texts.addView(rowTitle(R.string.settings_automation_token));
        AppCompatTextView value = new AppCompatTextView(requireContext());
        value.setTextColor(yellow);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        value.setText(AutomationAuth.abbreviate(AutomationAuth.getToken(appContext)));
        texts.addView(value);
        texts.addView(rowSummary(R.string.settings_automation_token_desc));
        LinearLayoutCompat row = automationRow(texts);
        row.setOnClickListener(v -> {
            ClipboardUtils.copyToClipboard(requireContext(),
                    getString(R.string.settings_automation_token),
                    AutomationAuth.getToken(appContext));
            UIUtils.displayShortToast(R.string.settings_automation_token_copied);
        });

        AppCompatTextView regenerate = new AppCompatTextView(requireContext());
        regenerate.setText(R.string.settings_automation_regenerate);
        regenerate.setTextColor(yellow);
        regenerate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        regenerate.setTypeface(null, Typeface.BOLD);
        regenerate.setAllCaps(false);
        regenerate.setPadding(Math.round(12 * density), Math.round(10 * density),
                Math.round(4 * density), Math.round(10 * density));
        TypedValue ripple = new TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        regenerate.setBackgroundResource(ripple.resourceId);
        regenerate.setClickable(true);
        regenerate.setFocusable(true);
        regenerate.setOnClickListener(v -> Pills.danger(ForkDialog.present(ForkDialog.builder(requireContext())
                .setTitle(R.string.settings_automation_regenerate_title)
                .setMessage(R.string.settings_automation_regenerate_msg)
                // Fork: the safe choice is the main button (see Pills).
                .setNegativeButton(R.string.settings_automation_regenerate, (d, w) -> {
                    value.setText(AutomationAuth.abbreviate(AutomationAuth.regenerate(appContext)));
                    UIUtils.displayShortToast(R.string.settings_automation_regenerated);
                })
                .setPositiveButton(R.string.cancel, null))));
        row.addView(regenerate);
        return row;
    }

    /** Query the export directory for the latest export off the UI thread. */
    private void refreshEimSummary(@NonNull AppCompatTextView summary) {
        final Context appContext = requireContext().getApplicationContext();
        ThreadUtils.postOnBackgroundThread(() -> {
            String dir = Prefs.Storage.getSettingsExportDirectory();
            androidx.core.util.Pair<String, Boolean> status =
                    SettingsExportImportPanel.lastExportStatus(appContext);
            String text = dir.isEmpty() ? status.first : dir + "\n" + status.first;
            boolean warn = Boolean.TRUE.equals(status.second);
            ThreadUtils.postOnMainThread(() -> {
                if (!isAdded()) return;
                summary.setText(text);
                // Dim-gold normally, warn-red when there is no export yet. The dim case follows the
                // settable description role (this runs after the page's recolour pass, so a literal
                // would revert just this line while the rest followed the swatch).
                summary.setTextColor(warn ? 0xFFFF5252
                        : ColorPrefs.getColor(appContext, ColorPrefs.SETTINGS_DESCRIPTION));
            });
        });
    }

    /** Fork: applies the sample-chip styling for one legend row. */
    private interface LegendStyler {
        void apply(@NonNull AppCompatTextView sample);
    }

    /**
     * Fork: the colour/style legend. Each row's sample chip is styled to look
     * like the real main-list row (coloured label text, a stroked box, a shaded
     * background, or a tinted snowflake), reading the CURRENT configured colours
     * so it stays accurate after recolouring — reopen the page to refresh.
     */
    private void buildLegend(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat content) {
        final Context ctx = requireContext();
        final float density = ctx.getResources().getDisplayMetrics().density;
        final CharSequence sample = getString(R.string.pref_legend_sample);

        addLegendHeader(content, R.string.pref_legend_sec_name, density);
        addLegendRow(inflater, content, sample, R.string.pref_legend_user,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.LABEL_USER)));
        addLegendRow(inflater, content, sample, R.string.pref_legend_system,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.LABEL_SYSTEM)));
        addLegendRow(inflater, content, sample, R.string.pref_legend_dormant, tv -> {
            tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.LABEL_USER));
            tv.setTypeface(null, Typeface.ITALIC);
        });
        addLegendRow(inflater, content, sample, R.string.pref_legend_uninstalled, tv -> {
            tv.setTextColor(ColorUtils.setAlphaComponent(ColorPrefs.getColor(ctx, ColorPrefs.LABEL_USER), 0xA6));
            tv.setTypeface(null, Typeface.ITALIC);
        });

        addLegendHeader(content, R.string.pref_legend_sec_id, density);
        addLegendRow(inflater, content, "com.app", R.string.pref_legend_id_normal,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.PACKAGE_NORMAL)));
        addLegendRow(inflater, content, "com.app", R.string.pref_legend_id_trackers,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.PACKAGE_TRACKERS)));

        addLegendHeader(content, R.string.pref_legend_sec_box, density);
        addLegendRow(inflater, content, sample, R.string.pref_legend_box_user,
                tv -> tv.setBackground(boxChip(ColorPrefs.getColor(ctx, ColorPrefs.STROKE_USER),
                        RunningBoxPrefs.getWidthDp(ctx), density)));
        addLegendRow(inflater, content, sample, R.string.pref_legend_box_system,
                tv -> tv.setBackground(boxChip(ColorPrefs.getColor(ctx, ColorPrefs.STROKE_SYSTEM),
                        RunningBoxPrefs.getWidthDp(ctx), density)));
        addLegendRow(inflater, content, sample, R.string.pref_legend_box_none, tv -> {});
        addLegendRow(inflater, content, sample, R.string.pref_legend_selected,
                tv -> tv.setBackground(boxChip(ColorPrefs.getColor(ctx, ColorPrefs.SELECTED_FRAME),
                        Math.max(2f, SelectionFramePrefs.getWidthDp(ctx)), density)));

        addLegendHeader(content, R.string.pref_legend_sec_shading, density);
        // Fork (白い熊, +034): the shading is the freeze ladder now — one rung per
        // gate, deepening as the freeze does — so the legend shows the ladder rather
        // than the single "frozen" tint it replaced. Step 1 has no shading and is
        // therefore not here: a force-stopped app keeps an ordinary row.
        addLegendRow(inflater, content, sample, R.string.pref_color_film_level_2,
                tv -> tv.setBackground(shadeChip(ColorPrefs.getColor(ctx, ColorPrefs.FILM_LEVEL_2), density)));
        addLegendRow(inflater, content, sample, R.string.pref_color_film_level_3,
                tv -> tv.setBackground(shadeChip(ColorPrefs.getColor(ctx, ColorPrefs.FILM_LEVEL_3), density)));
        addLegendRow(inflater, content, sample, R.string.pref_color_film_level_4,
                tv -> tv.setBackground(shadeChip(ColorPrefs.getColor(ctx, ColorPrefs.FILM_LEVEL_4), density)));
        addLegendRow(inflater, content, sample, R.string.pref_legend_film_uninstalled,
                tv -> tv.setBackground(shadeChip(ColorPrefs.getColor(ctx, ColorPrefs.FILM_UNINSTALLED), density)));

        addLegendHeader(content, R.string.pref_legend_sec_freeze, density);
        addLegendRow(inflater, content, "❄", R.string.pref_legend_freeze_off,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.FREEZE_THAWED)));
        addLegendRow(inflater, content, "❄", R.string.pref_color_freeze_level_1,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.FREEZE_LEVEL_1)));
        addLegendRow(inflater, content, "❄", R.string.pref_color_freeze_level_2,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.FREEZE_LEVEL_2)));
        addLegendRow(inflater, content, "❄", R.string.pref_color_freeze_level_3,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.FREEZE_LEVEL_3)));
        addLegendRow(inflater, content, "❄", R.string.pref_color_freeze_level_4,
                tv -> tv.setTextColor(ColorPrefs.getColor(ctx, ColorPrefs.FREEZE_LEVEL_4)));
    }

    /**
     * kxkb sub-heading: 17sp bold yellow with a 1.5dp TEXT-WIDTH underline
     * (match_parent View inside a wrap_content vertical box), at the 54dp
     * sub-heading indent.
     */
    private void addLegendHeader(@NonNull LinearLayoutCompat content, int textRes, float density) {
        int yellow = ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow);
        AppCompatTextView h = new AppCompatTextView(requireContext());
        h.setText(textRes);
        h.setTextColor(yellow);
        h.setTypeface(h.getTypeface(), Typeface.BOLD);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        View underline = new View(requireContext());
        LinearLayoutCompat.LayoutParams ulp = new LinearLayoutCompat.LayoutParams(
                LinearLayoutCompat.LayoutParams.MATCH_PARENT, Math.round(1.5f * density));
        ulp.topMargin = Math.round(2 * density);
        underline.setLayoutParams(ulp);
        underline.setBackgroundColor(yellow);
        LinearLayoutCompat box = new LinearLayoutCompat(requireContext());
        box.setOrientation(LinearLayoutCompat.VERTICAL);
        LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(
                LinearLayoutCompat.LayoutParams.WRAP_CONTENT, LinearLayoutCompat.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(10 * density);
        lp.setMarginStart(Math.round(54 * density));
        box.setLayoutParams(lp);
        box.addView(h);
        box.addView(underline);
        content.addView(box);
    }

    private void addLegendRow(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent,
                              @NonNull CharSequence sampleText, int descRes, @NonNull LegendStyler styler) {
        View row = inflater.inflate(R.layout.view_legend_row, parent, false);
        AppCompatTextView sample = row.findViewById(R.id.legend_sample);
        sample.setText(sampleText);
        styler.apply(sample);
        ((AppCompatTextView) row.findViewById(R.id.legend_desc)).setText(descRes);
        parent.addView(row);
    }

    /** A transparent rounded chip with a coloured stroke (mimics a card box). */
    @NonNull
    private GradientDrawable boxChip(int strokeColor, float widthDp, float density) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(4 * density);
        int w = widthDp <= 0f ? Math.round(density) : Math.max(1, Math.round(widthDp * density));
        g.setStroke(w, strokeColor);
        return g;
    }

    /** A filled rounded chip in the shading colour, hair-lined so dark tints show. */
    @NonNull
    private GradientDrawable shadeChip(int fillColor, float density) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fillColor);
        g.setCornerRadius(4 * density);
        g.setStroke(Math.max(1, Math.round(density)), 0xFF555555);
        return g;
    }

    /** Fork: the process-detail header icon size slider. */
    @NonNull
    private View buildDetailIconElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_detail_icon_size);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_detail_icon_size_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        final int min = MonitorPrefs.MIN_DETAIL_ICON_DP;
        seek.setMax(MonitorPrefs.MAX_DETAIL_ICON_DP - min);
        final Runnable render = () -> {
            int dp = MonitorPrefs.getDetailIconDp(requireContext());
            valueView.setText(String.format(Locale.US, "%d dp", dp));
            seek.setProgress(dp - min);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setDetailIconDp(requireContext(), min + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the process-detail per-row vertical-padding slider. */
    @NonNull
    private View buildDetailPaddingElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_detail_row_pad);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_detail_row_pad_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        seek.setMax(MonitorPrefs.MAX_DETAIL_ROW_PAD_DP);
        final Runnable render = () -> {
            int dp = MonitorPrefs.getDetailRowPadDp(requireContext());
            valueView.setText(String.format(Locale.US, "%d dp", dp));
            seek.setProgress(dp);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setDetailRowPadDp(requireContext(), progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the main app list app-icon size slider. */
    @NonNull
    /**
     * Fork (白い熊, +173): how wide the version/backup block is, <b>for this geometry</b>.
     *
     * <p>The row has one pool of width and the split is a real trade — the version in full, or the
     * package id in full. 100% is exactly the width of a full fork version name, so the version
     * always fits; pull it down and the app name gets the difference while the version falls back
     * to shrinking and then to a middle ellipsis, which keeps its two useful ends.
     *
     * <p>It is per geometry because the right answer is not the same folded, unfolded and in a
     * four-column grid — the same reason the column count beside it is stored that way. The value
     * line names the geometry it is editing, or a slider that silently means something different
     * after unfolding would be worse than no slider.
     */
    private View buildRightColumnElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label))
                .setText(R.string.pref_mainlist_right_width);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel))
                .setText(R.string.pref_mainlist_right_width_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        final int min = MainLayoutPrefs.RIGHT_COLUMN_PCT_MIN;
        seek.setMax(MainLayoutPrefs.RIGHT_COLUMN_PCT_MAX - min);
        final Runnable render = () -> {
            // The VIEW's context, never the fragment's application one: LayoutGeometry reads the
            // window configuration to decide which geometry is being edited.
            int pct = MainLayoutPrefs.getRightColumnPct(element.getContext());
            valueView.setText(getString(R.string.pref_mainlist_right_width_value, pct,
                    LayoutGeometry.key(element.getContext())));
            seek.setProgress(pct - min);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MainLayoutPrefs.setRightColumnPct(element.getContext(), min + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    private View buildMainIconElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_mainlist_icon_size);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_mainlist_icon_size_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        final int min = MainIconPrefs.MIN_SIZE_DP;
        seek.setMax(MainIconPrefs.MAX_SIZE_DP - min);
        final Runnable render = () -> {
            int dp = MainIconPrefs.getSizeDp(requireContext());
            valueView.setText(String.format(Locale.US, "%d dp", dp));
            seek.setProgress(dp - min);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MainIconPrefs.setSizeDp(requireContext(), min + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the main app list app-icon roundness slider (% of the icon size). */
    @NonNull
    private View buildMainRoundnessElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_mainlist_icon_roundness);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_mainlist_icon_roundness_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        final int min = MainIconPrefs.MIN_ROUNDNESS_PCT;
        seek.setMax(MainIconPrefs.MAX_ROUNDNESS_PCT - min);
        final Runnable render = () -> {
            int pct = MainIconPrefs.getRoundnessPercent(requireContext());
            valueView.setText(String.format(Locale.US, "%d%%", pct));
            seek.setProgress(pct - min);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MainIconPrefs.setRoundnessPercent(requireContext(), min + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the process-monitor app-icon size slider (reuses the separator element). */
    @NonNull
    private View buildMonitorIconElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_monitor_icon_size);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_monitor_icon_size_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        final int min = MonitorPrefs.MIN_ICON_DP;
        seek.setMax(MonitorPrefs.MAX_ICON_DP - min);
        final Runnable render = () -> {
            int dp = MonitorPrefs.getIconSizeDp(requireContext());
            valueView.setText(String.format(Locale.US, "%d dp", dp));
            seek.setProgress(dp - min);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setIconSizeDp(requireContext(), min + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the process-monitor row vertical-padding slider. */
    @NonNull
    private View buildMonitorPaddingElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_monitor_row_pad);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_monitor_row_pad_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        seek.setMax(MonitorPrefs.MAX_ROW_PAD_DP);
        final Runnable render = () -> {
            int dp = MonitorPrefs.getRowPaddingDp(requireContext());
            valueView.setText(String.format(Locale.US, "%d dp", dp));
            seek.setProgress(dp);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setRowPaddingDp(requireContext(), progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork (+116): text size of the batch operation log. */
    @NonNull
    private View buildOpLogTextSizeElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_oplog_text_size);
        element.findViewById(R.id.sep_sublabel).setVisibility(View.GONE);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        seek.setMax(OpLogPrefs.MAX_TEXT_SIZE_SP - OpLogPrefs.MIN_TEXT_SIZE_SP);
        final Runnable render = () -> {
            int sp = OpLogPrefs.getTextSizeSp(requireContext());
            valueView.setText(String.format(Locale.US, "%d sp", sp));
            seek.setProgress(sp - OpLogPrefs.MIN_TEXT_SIZE_SP);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                OpLogPrefs.setTextSizeSp(requireContext(), OpLogPrefs.MIN_TEXT_SIZE_SP + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork (+116): whether the log carries its timestamp column. */
    @NonNull
    private View buildOpLogTimestampElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_font_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_oplog_timestamps);
        element.findViewById(R.id.font_controls).setVisibility(View.GONE);
        LinearLayoutCompat rows = element.findViewById(R.id.color_rows);
        MaterialSwitch sw = (MaterialSwitch) View.inflate(requireContext(), R.layout.item_switch, null);
        sw.setLayoutParams(new LinearLayoutCompat.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        io.github.muntashirakon.AppManager.utils.ForkSwitch.outline(sw);
        sw.setChecked(OpLogPrefs.showTimestamps(requireContext()));
        sw.setOnCheckedChangeListener((v, checked) -> OpLogPrefs.setShowTimestamps(requireContext(), checked));
        rows.addView(sw);
        return element;
    }

    /** Fork: the leak-grouping count threshold slider (min identical processes). */
    @NonNull
    private View buildMonitorLeakCountElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_monitor_leak_count);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_monitor_leak_count_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        seek.setMax(MonitorPrefs.MAX_LEAK_COUNT - MonitorPrefs.MIN_LEAK_COUNT);
        final Runnable render = () -> {
            int n = MonitorPrefs.getLeakThreshold(requireContext());
            valueView.setText(String.format(Locale.US, "%d", n));
            seek.setProgress(n - MonitorPrefs.MIN_LEAK_COUNT);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setLeakThreshold(requireContext(), MonitorPrefs.MIN_LEAK_COUNT + progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /** Fork: the leak min-age slider (sustained-age filter; 0 = off). */
    @NonNull
    private View buildMonitorLeakAgeElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_monitor_leak_age);
        ((AppCompatTextView) element.findViewById(R.id.sep_sublabel)).setText(R.string.pref_monitor_leak_age_hint);
        final AppCompatTextView valueView = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar seek = element.findViewById(R.id.sep_width_seek);
        seek.setMax(MonitorPrefs.MAX_LEAK_AGE_SEC / MonitorPrefs.LEAK_AGE_STEP_SEC);
        final Runnable render = () -> {
            int s = MonitorPrefs.getLeakMinAgeSec(requireContext());
            valueView.setText(s <= 0 ? getString(R.string.pref_monitor_leak_age_off)
                    : String.format(Locale.US, "%d s", s));
            seek.setProgress(s / MonitorPrefs.LEAK_AGE_STEP_SEC);
        };
        render.run();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorPrefs.setLeakMinAgeSec(requireContext(), progress * MonitorPrefs.LEAK_AGE_STEP_SEC);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        return element;
    }

    /**
     * Fork: the running/active app box — border-width slider (0.5dp steps, 0 =
     * no box), corner-roundness slider (1dp steps, 0 = square), and the
     * user/system stroke colours. Reuses the selection-frame element (two
     * sliders + colour rows).
     */
    @NonNull
    private View buildRunningBoxElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_selection_frame_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_runbox_cat);
        final AppCompatTextView widthValue = element.findViewById(R.id.frame_width_value);
        final AppCompatSeekBar widthSeek = element.findViewById(R.id.frame_width_seek);
        final AppCompatTextView radiusValue = element.findViewById(R.id.frame_radius_value);
        final AppCompatSeekBar radiusSeek = element.findViewById(R.id.frame_radius_seek);
        widthSeek.setMax(Math.round(RunningBoxPrefs.MAX_WIDTH_DP * 2));  // half-dp steps
        radiusSeek.setMax(RunningBoxPrefs.MAX_RADIUS_DP);
        final Runnable render = () -> {
            float widthDp = RunningBoxPrefs.getWidthDp(requireContext());
            int radiusDp = RunningBoxPrefs.getRadiusDp(requireContext());
            widthValue.setText(String.format(Locale.US, "%.1f dp", widthDp));
            widthSeek.setProgress(Math.round(widthDp * 2));
            radiusValue.setText(String.format(Locale.US, "%d dp", radiusDp));
            radiusSeek.setProgress(radiusDp);
        };
        render.run();
        widthSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                RunningBoxPrefs.setWidthDp(requireContext(), progress / 2f);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        radiusSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                RunningBoxPrefs.setRadiusDp(requireContext(), progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayoutCompat colorRows = element.findViewById(R.id.color_rows);
        addColorRow(colorRows, new ColorSpec(ColorPrefs.STROKE_USER, R.string.pref_color_stroke_user), () -> {});
        addColorRow(colorRows, new ColorSpec(ColorPrefs.STROKE_SYSTEM, R.string.pref_color_stroke_system), () -> {});
        return element;
    }

    /** Fork: one process-monitor separator (horizontal or vertical): width slider + colour. */
    @NonNull
    private View buildMonitorSeparatorElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent,
                                              boolean horizontal) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(
                horizontal ? R.string.pref_sep_cat_horizontal : R.string.pref_sep_cat_vertical);
        final AppCompatTextView widthValue = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar widthSeek = element.findViewById(R.id.sep_width_seek);
        widthSeek.setMax(Math.round(MonitorSeparatorPrefs.MAX_WIDTH_DP * 2));
        final Runnable render = () -> {
            float dp = MonitorSeparatorPrefs.getWidthDp(requireContext(), horizontal);
            widthValue.setText(String.format(Locale.US, "%.1f dp", dp));
            widthSeek.setProgress(Math.round(dp * 2));
        };
        render.run();
        widthSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                MonitorSeparatorPrefs.setWidthDp(requireContext(), horizontal, progress / 2f);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayoutCompat colorRows = element.findViewById(R.id.color_rows);
        addColorRow(colorRows, new ColorSpec(
                horizontal ? ColorPrefs.MONITOR_SEPARATOR_H : ColorPrefs.MONITOR_SEPARATOR_V,
                R.string.pref_color_separator), () -> {});
        return element;
    }

    /**
     * The selected (checked) card's frame: border-width slider (0.5dp steps,
     * 0 = no border), corner-roundness slider (1dp steps, 0 = square), and a
     * colour row reusing the standard picker.
     */
    @NonNull
    private View buildSelectionFrameElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent) {
        View element = inflater.inflate(R.layout.view_selection_frame_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(R.string.pref_selframe_cat);
        final AppCompatTextView widthValue = element.findViewById(R.id.frame_width_value);
        final AppCompatSeekBar widthSeek = element.findViewById(R.id.frame_width_seek);
        final AppCompatTextView radiusValue = element.findViewById(R.id.frame_radius_value);
        final AppCompatSeekBar radiusSeek = element.findViewById(R.id.frame_radius_seek);
        widthSeek.setMax(Math.round(SelectionFramePrefs.MAX_WIDTH_DP * 2));  // half-dp steps
        radiusSeek.setMax(SelectionFramePrefs.MAX_RADIUS_DP);
        final Runnable render = () -> {
            float widthDp = SelectionFramePrefs.getWidthDp(requireContext());
            int radiusDp = SelectionFramePrefs.getRadiusDp(requireContext());
            widthValue.setText(String.format(Locale.US, "%.1f dp", widthDp));
            widthSeek.setProgress(Math.round(widthDp * 2));
            radiusValue.setText(String.format(Locale.US, "%d dp", radiusDp));
            radiusSeek.setProgress(radiusDp);
        };
        render.run();
        widthSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                SelectionFramePrefs.setWidthDp(requireContext(), progress / 2f);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        radiusSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                SelectionFramePrefs.setRadiusDp(requireContext(), progress);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayoutCompat colorRows = element.findViewById(R.id.color_rows);
        addColorRow(colorRows, new ColorSpec(ColorPrefs.SELECTED_FRAME, R.string.pref_color_separator), () -> {});
        return element;
    }

    /**
     * One separator element: heading, width value + slider (0–{@link SeparatorPrefs#MAX_WIDTH_DP}dp
     * in 0.5dp steps, 0 = none), and a colour row reusing the standard picker.
     */
    @NonNull
    private View buildSeparatorElement(@NonNull LayoutInflater inflater, @NonNull LinearLayoutCompat parent,
                                       boolean horizontal) {
        View element = inflater.inflate(R.layout.view_separator_element, parent, false);
        ((AppCompatTextView) element.findViewById(R.id.element_label)).setText(
                horizontal ? R.string.pref_sep_cat_horizontal : R.string.pref_sep_cat_vertical);
        final AppCompatTextView widthValue = element.findViewById(R.id.sep_width_value);
        final AppCompatSeekBar widthSeek = element.findViewById(R.id.sep_width_seek);
        widthSeek.setMax(Math.round(SeparatorPrefs.MAX_WIDTH_DP * 2));  // half-dp steps
        final Runnable render = () -> {
            float dp = SeparatorPrefs.getWidthDp(requireContext(), horizontal);
            widthValue.setText(String.format(Locale.US, "%.1f dp", dp));
            widthSeek.setProgress(Math.round(dp * 2));
        };
        render.run();
        widthSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                SeparatorPrefs.setWidthDp(requireContext(), horizontal, progress / 2f);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayoutCompat colorRows = element.findViewById(R.id.color_rows);
        addColorRow(colorRows, new ColorSpec(
                horizontal ? ColorPrefs.SEPARATOR_H : ColorPrefs.SEPARATOR_V,
                R.string.pref_color_separator), () -> {});
        return element;
    }

    private void bindElement(@NonNull View element, @NonNull Cat cat) {
        final AppCompatTextView label = element.findViewById(R.id.element_label);
        label.setText(cat.labelRes);

        if (cat.key == null) {
            // Colour-only element (non-text indicator): hide the font controls,
            // render just the colour rows.
            element.findViewById(R.id.font_controls).setVisibility(View.GONE);
            LinearLayoutCompat cr = element.findViewById(R.id.color_rows);
            for (ColorSpec spec : cat.colors) {
                addColorRow(cr, spec, () -> {});
            }
            return;
        }

        final View rowFont = element.findViewById(R.id.row_font);
        final AppCompatTextView fontValue = element.findViewById(R.id.font_value);
        final View rowWeight = element.findViewById(R.id.row_weight);
        final AppCompatTextView weightValue = element.findViewById(R.id.weight_value);
        final AppCompatTextView sizeValue = element.findViewById(R.id.size_value);
        final AppCompatSeekBar sizeSeek = element.findViewById(R.id.size_seek);
        final AppCompatTextView preview = element.findViewById(R.id.preview);

        sizeSeek.setMax(FontUtil.SIZE_SLIDER_MAX);

        final Runnable render = () -> {
            String fam = FontPrefs.getFamily(requireContext(), cat.key);
            int weight = FontPrefs.getWeight(requireContext(), cat.key);
            int size = FontPrefs.getSize(requireContext(), cat.key);
            fontValue.setText(FontUtil.familyLabel(requireContext(), fam));
            weightValue.setText(FontUtil.weightLabel(weight));
            sizeValue.setText(size > 0 ? size + " sp" : getString(R.string.pref_font_size_inherit));
            int sliderPos = size > 0 ? size : 0;
            if (sliderPos > FontUtil.SIZE_SLIDER_MAX) sliderPos = FontUtil.SIZE_SLIDER_MAX;
            sizeSeek.setProgress(sliderPos);
            // Live preview: resolve the EFFECTIVE styling (so DEFAULT shows
            // through on inheriting categories).
            String efam = FontPrefs.effectiveFamily(requireContext(), cat.key);
            int eweight = FontPrefs.effectiveWeight(requireContext(), cat.key);
            int esize = FontPrefs.effectiveSize(requireContext(), cat.key);
            Typeface tf = FontUtil.resolveTypeface(efam, eweight, Typeface.DEFAULT);
            preview.setTypeface(tf != null ? tf : Typeface.DEFAULT);
            preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, esize > 0 ? esize : 16);
        };
        render.run();

        rowFont.setOnClickListener(v -> {
            final List<FontUtil.Option> opts = new java.util.ArrayList<>(FontUtil.families(requireContext()));
            opts.add(new FontUtil.Option(getString(R.string.pref_font_add_custom), ADD_MARKER));
            // Preview each option in its own typeface, at the category's
            // effective weight so it reflects how the surface will look.
            int weight = FontPrefs.effectiveWeight(requireContext(), cat.key);
            ForkDialog.present(ForkDialog.builder(requireContext())
                    .setTitle(R.string.pref_font_family)
                    .setAdapter(fontPickerAdapter(opts, weight), (d, which) -> {
                        FontUtil.Option chosen = opts.get(which);
                        if (ADD_MARKER.equals(chosen.value)) {
                            // "Add custom font…" — remember which category to
                            // assign the picked file to, then launch SAF.
                            mPendingImportCat = cat.key;
                            mRefreshPending = render;
                            mOpenFont.launch(new String[]{"font/ttf", "font/otf",
                                    "application/x-font-ttf", "application/x-font-otf",
                                    "application/octet-stream", "*/*"});
                        } else {
                            FontPrefs.setFamily(requireContext(), cat.key, chosen.value);
                            render.run();
                        }
                    })
                    .setNegativeButton(R.string.cancel, null));
        });

        rowWeight.setOnClickListener(v -> ForkDialog.present(ForkDialog.builder(requireContext())
                .setTitle(R.string.pref_font_weight)
                .setItems(FontUtil.WEIGHT_LABELS, (d, which) -> {
                    FontPrefs.setWeight(requireContext(), cat.key, FontUtil.WEIGHT_VALUES[which]);
                    render.run();
                })
                .setNegativeButton(R.string.cancel, null)));

        sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                int sz = Math.max(FontUtil.SIZE_SLIDER_MIN, progress);
                FontPrefs.setSize(requireContext(), cat.key, sz);
                render.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        // Tap the size value to type an exact size (allows values beyond the
        // slider max, up to SIZE_HARD_CAP). Long-press the value to reset
        // size back to inherit.
        sizeValue.setOnClickListener(v -> {
            final EditText input = new EditText(requireContext());
            input.setInputType(InputType.TYPE_CLASS_NUMBER);
            int cur = FontPrefs.getSize(requireContext(), cat.key);
            if (cur > 0) input.setText(String.valueOf(cur));
            ForkDialog.present(ForkDialog.builder(requireContext())
                    .setTitle(R.string.pref_font_size)
                    .setView(input)
                    .setPositiveButton(R.string.ok, (d, w) -> {
                        try {
                            int sz = Integer.parseInt(input.getText().toString().trim());
                            sz = Math.max(0, Math.min(FontUtil.SIZE_HARD_CAP, sz));
                            FontPrefs.setSize(requireContext(), cat.key, sz);
                            render.run();
                        } catch (NumberFormatException ignored) {
                        }
                    })
                    .setNeutralButton(R.string.pref_font_size_inherit, (d, w) -> {
                        FontPrefs.setSize(requireContext(), cat.key, 0);
                        render.run();
                    })
                    .setNegativeButton(R.string.cancel, null));
        });

        // --- Per-element colours (fork) ---
        // The font preview reflects the element's primary (first) colour role.
        final LinearLayoutCompat colorRows = element.findViewById(R.id.color_rows);
        final Runnable previewColor = () -> {
            if (cat.colors.length > 0) {
                preview.setTextColor(ColorPrefs.getColor(requireContext(), cat.colors[0].key));
            }
        };
        previewColor.run();
        for (ColorSpec spec : cat.colors) {
            addColorRow(colorRows, spec, previewColor);
        }
    }

    /** Add one tappable colour role row (swatch + label + value) to a container. */
    private void addColorRow(@NonNull LinearLayoutCompat container, @NonNull ColorSpec spec,
                             @NonNull Runnable previewRefresh) {
        View row = LayoutInflater.from(requireContext()).inflate(R.layout.view_color_row, container, false);
        AppCompatTextView label = row.findViewById(R.id.cr_label);
        AppCompatTextView value = row.findViewById(R.id.cr_value);
        View swatch = row.findViewById(R.id.cr_swatch);
        if (spec.label != null) label.setText(spec.label);
        else label.setText(spec.labelRes);
        final Runnable refresh = () -> {
            int color = ColorPrefs.getColor(requireContext(), spec.key);
            swatch.setBackground(swatchDrawable(color));
            value.setText(ColorPrefs.isSet(requireContext(), spec.key)
                    ? hex(color) : getString(R.string.pref_color_default));
        };
        refresh.run();
        row.setOnClickListener(v -> openColorPicker(spec, () -> {
            refresh.run();
            previewRefresh.run();
            // Fork (+123): a theme role is laid over the resources — this screen is rebuilt with
            // it now, every other one when it next comes forward (ForkPalette.isStale).
            if (ForkPalette.isRole(spec.key) || ColorPrefs.SETTINGS_DESCRIPTION.equals(spec.key)) {
                requireActivity().recreate();
            }
        }));
        container.addView(row);
    }

    /** Colour picker dialog: hex input + live preview + preset palette swatches. */
    /** Wire one A/R/G/B slider: drag updates argb[index] + the hex/preview (the hex stays canonical). */
    private void wireColorChannel(@NonNull AppCompatSeekBar seek, @NonNull AppCompatTextView val,
                                  @NonNull int[] argb, int index, @NonNull EditText hexInput,
                                  @NonNull View preview, @NonNull boolean[] updating) {
        seek.setMax(255);
        seek.setProgress(argb[index]);
        val.setText(String.valueOf(argb[index]));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                val.setText(String.valueOf(progress));
                if (!fromUser) return;
                argb[index] = progress;
                int col = Color.argb(argb[0], argb[1], argb[2], argb[3]);
                updating[0] = true;
                hexInput.setText(hex(col));
                updating[0] = false;
                preview.setBackground(swatchDrawable(col));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
    }

    private void openColorPicker(@NonNull ColorSpec spec, @NonNull Runnable onChanged) {
        View body = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_color_picker, null);
        // The dialog's A/R/G/B value labels are the dim-gold description colour too; this is a
        // separate view tree painted at the XML default, so recolour it to the role straight.
        int cpDef = ContextCompat.getColor(requireContext(), R.color.settings_description);
        int cpRole = ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION);
        if (cpDef != cpRole) recolorMatching(body, cpDef, cpRole);
        final View preview = body.findViewById(R.id.cp_preview);
        final EditText hexInput = body.findViewById(R.id.cp_hex);
        final LinearLayoutCompat presets = body.findViewById(R.id.cp_presets);
        final AppCompatSeekBar aSeek = body.findViewById(R.id.cp_alpha);
        final AppCompatSeekBar rSeek = body.findViewById(R.id.cp_red);
        final AppCompatSeekBar gSeek = body.findViewById(R.id.cp_green);
        final AppCompatSeekBar bSeek = body.findViewById(R.id.cp_blue);
        final AppCompatTextView aVal = body.findViewById(R.id.cp_alpha_val);
        final AppCompatTextView rVal = body.findViewById(R.id.cp_red_val);
        final AppCompatTextView gVal = body.findViewById(R.id.cp_green_val);
        final AppCompatTextView bVal = body.findViewById(R.id.cp_blue_val);
        final int[] argb = new int[4];
        final boolean[] updating = {false};
        int current = ColorPrefs.getColor(requireContext(), spec.key);
        hexInput.setText(hex(current));
        preview.setBackground(swatchDrawable(current));
        argb[0] = Color.alpha(current);
        argb[1] = Color.red(current);
        argb[2] = Color.green(current);
        argb[3] = Color.blue(current);
        wireColorChannel(aSeek, aVal, argb, 0, hexInput, preview, updating);
        wireColorChannel(rSeek, rVal, argb, 1, hexInput, preview, updating);
        wireColorChannel(gSeek, gVal, argb, 2, hexInput, preview, updating);
        wireColorChannel(bSeek, bVal, argb, 3, hexInput, preview, updating);
        hexInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) {
                if (updating[0]) return;
                Integer col = parseColor(e.toString());
                if (col == null) return;
                preview.setBackground(swatchDrawable(col));
                argb[0] = Color.alpha(col);
                argb[1] = Color.red(col);
                argb[2] = Color.green(col);
                argb[3] = Color.blue(col);
                updating[0] = true;
                aSeek.setProgress(argb[0]);
                rSeek.setProgress(argb[1]);
                gSeek.setProgress(argb[2]);
                bSeek.setProgress(argb[3]);
                aVal.setText(String.valueOf(argb[0]));
                rVal.setText(String.valueOf(argb[1]));
                gVal.setText(String.valueOf(argb[2]));
                bVal.setText(String.valueOf(argb[3]));
                updating[0] = false;
            }
        });
        int[] palette = {
                ContextCompat.getColor(requireContext(), R.color.theme_bright_orange),
                ContextCompat.getColor(requireContext(), R.color.theme_bright_yellow),
                ContextCompat.getColor(requireContext(), R.color.theme_ice_blue),
                ContextCompat.getColor(requireContext(), io.github.muntashirakon.ui.R.color.stopped),
                Color.MAGENTA,
                ContextCompat.getColor(requireContext(), io.github.muntashirakon.ui.R.color.textColorSecondary),
                Color.WHITE,
                Color.BLACK,
        };
        int sz = (int) dp(32);
        int m = (int) dp(3);
        for (int p : palette) {
            View sw = new View(requireContext());
            LinearLayoutCompat.LayoutParams lp = new LinearLayoutCompat.LayoutParams(sz, sz);
            lp.setMargins(m, 0, m, 0);
            sw.setLayoutParams(lp);
            sw.setBackground(swatchDrawable(p));
            sw.setOnClickListener(v -> {
                hexInput.setText(hex(p));
                preview.setBackground(swatchDrawable(p));
            });
            presets.addView(sw);
        }
        ForkDialog.present(ForkDialog.builder(requireContext())
                .setTitle(spec.label != null ? spec.label : getString(spec.labelRes))
                .setView(body)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    Integer col = parseColor(hexInput.getText().toString());
                    if (col != null) {
                        ColorPrefs.setColor(requireContext(), spec.key, col);
                        onChanged.run();
                    } else {
                        UIUtils.displayShortToast(R.string.pref_color_invalid);
                    }
                })
                .setNeutralButton(R.string.pref_color_reset, (d, w) -> {
                    ColorPrefs.reset(requireContext(), spec.key);
                    onChanged.run();
                })
                .setNegativeButton(R.string.cancel, null));
    }

    @NonNull
    private GradientDrawable swatchDrawable(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(4));
        d.setColor(color);
        d.setStroke((int) dp(1), 0xFF666666);
        return d;
    }

    @NonNull
    private static String hex(int c) {
        if (Color.alpha(c) == 255) return String.format("#%06X", 0xFFFFFF & c);
        return String.format("#%08X", c);
    }

    @Nullable
    private static Integer parseColor(@NonNull String s) {
        s = s.trim();
        if (s.isEmpty()) return null;
        if (!s.startsWith("#")) s = "#" + s;
        try {
            return Color.parseColor(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /**
     * Adapter for the Font family chooser: each row shows a small caption
     * (the filename, for imported fonts) above a preview line rendered in
     * that font at {@code weight}, so the user sees the actual typeface.
     */
    @NonNull
    private ArrayAdapter<FontUtil.Option> fontPickerAdapter(@NonNull List<FontUtil.Option> opts, int weight) {
        final LayoutInflater inf = LayoutInflater.from(requireContext());
        return new ArrayAdapter<FontUtil.Option>(requireContext(), 0, opts) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View v = convertView != null ? convertView
                        : inf.inflate(R.layout.item_font_picker, parent, false);
                FontUtil.Option o = opts.get(position);
                TextView caption = v.findViewById(R.id.fp_caption);
                // Fork (+124): a picker row has its icon too.
                UiRowIcons.set(caption, R.drawable.ic_font_download, ForkPalette.ICON_MESSAGE);
                TextView previewLine = v.findViewById(R.id.fp_preview);
                if (ADD_MARKER.equals(o.value)) {
                    caption.setVisibility(View.GONE);
                    previewLine.setText(o.label);
                    previewLine.setTypeface(Typeface.DEFAULT);
                } else {
                    boolean isFile = o.value.startsWith(FontUtil.FILE_PREFIX);
                    caption.setVisibility(isFile ? View.VISIBLE : View.GONE);
                    if (isFile) {
                        caption.setText(o.label);
                        // The caption is the dim-gold description colour; follow the settable role.
                        caption.setTextColor(ColorPrefs.getColor(requireContext(), ColorPrefs.SETTINGS_DESCRIPTION));
                    }
                    previewLine.setText(isFile ? stripExtension(o.label) : o.label);
                    Typeface tf = FontUtil.resolveTypeface(o.value, weight, null);
                    previewLine.setTypeface(tf != null ? tf : Typeface.DEFAULT);
                }
                return v;
            }
        };
    }

    @NonNull
    private static String stripExtension(@NonNull String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /**
     * Resolve a SAF document Uri to an absolute file path so the font can be
     * referenced in place. Handles ExternalStorageProvider primary:/volume:
     * paths; otherwise copies the file into filesDir/fonts and returns that.
     */
    @Nullable
    private String resolveFontPath(@NonNull Uri uri) {
        String docId = null;
        try {
            docId = android.provider.DocumentsContract.getDocumentId(uri);
        } catch (Exception ignored) {
        }
        if (docId != null && docId.contains(":")) {
            String[] split = docId.split(":", 2);
            String type = split[0];
            String rel = split[1];
            if ("primary".equalsIgnoreCase(type)) {
                File f = new File(Environment.getExternalStorageDirectory(), rel);
                if (f.exists()) return f.getAbsolutePath();
            } else if (!"raw".equalsIgnoreCase(type)) {
                File candidate = new File("/storage/" + type + "/" + rel);
                if (candidate.exists()) return candidate.getAbsolutePath();
            } else {
                File candidate = new File(rel);
                if (candidate.exists()) return candidate.getAbsolutePath();
            }
        }
        // Fallback: copy into internal storage.
        return copyToInternal(uri);
    }

    @Nullable
    private String copyToInternal(@NonNull Uri uri) {
        try {
            File dir = new File(requireContext().getFilesDir(), "fonts");
            if (!dir.exists() && !dir.mkdirs()) return null;
            String name = "font_" + System.currentTimeMillis();
            File out = new File(dir, name);
            try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
                 OutputStream os = new FileOutputStream(out)) {
                if (in == null) return null;
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            return out.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }
}
