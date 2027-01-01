# CLAUDE.md — 白い熊 応用管理 (`shiroikuma.oyokanri`)

This file is loaded automatically by Claude Code. It holds what is particular to this app’s code.
**Sync, commit and release are the global skills “up”, “c” and “p”, with the sheet
`~/.claude/skills/up/repos/shiroikuma-oyokanri.md`** — remotes, tracking, the version scheme, the
build command, delivery, the changelog and what must survive a sync are there, not here.

## Project

- Fork of [AppManager](https://github.com/MuntashirAkon/AppManager) (upstream base **4.1.1**, minSdk 21, AGP 8.13.2).
- `applicationId`: `shiroikuma.oyokanri` (installs side-by-side with the official build; renamed from the former `shiroikuma.appmanager`, so it is a fresh install rather than an update).
- Java package (unchanged from upstream): `io.github.muntashirakon.AppManager`.
- Display label: 白い熊 応用管理.
- Branch: **`custom`** — all fork work lives here. `master` mirrors upstream.
- Our changelog is `CHANGELOG-shiroikuma.md`.

## Target device & environment

- Huawei Mate XT (tri-fold, Android 13, non-rooted, all-files access).
- ABI shipped: `arm64-v8a` only.
- Dev machine: Tuxedo OS Prague (TZ **Europe/Prague**).
- JDK: `/usr/lib/jvm/java-21-openjdk-amd64` (Japanese locale, so `javac` prints `ノート:` instead of `Note:`).
- Android SDK: `~/android-sdk`. Each build writes `local.properties` with `sdk.dir=$ANDROID_HOME`.
- Keystore: `~/.android-keystores/appmanager-custom.jks`, alias `appmanager`. The password is
  **never written into a tracked file**: the signing step reads it from the gitignored
  `keystore.properties` in the repository root (`storePassword=…`, mode 600), e.g.
  `KS_PASS=$(grep -oP '^storePassword=\K.*' keystore.properties) apksigner sign … --ks-pass env:KS_PASS`.
  Give `--ks-pass` **alone — never add `--key-pass`**: the store password is the key password
  here, and `--key-pass` on the same one-line file ends signing with “Failed to read Key …
  password for signer #1 : end of file reached”. Re-passworded 2026-11-30; key and certificate
  unchanged.

## Build — what is particular to this app

The build command is heading 5 of the sheet. Build after every finished change, without waiting to
be asked, and deliver as the sheet says. Work files of the build (aligned and signed APK) go to the
session scratchpad, never to bare `/tmp`.

**The version.** The name is `<customBaseVersionName>+<base commit date>.<HH-MM>.g<sha8>+<NNN>`,
e.g. `4.1.1+2026-11-03.19-47.gdc4154f4+143`; the APK is
`shiroikuma-oyokanri_$(tools/fork-version.sh)_arm64-v8a.apk`. The sha is `git merge-base HEAD
master` — **the upstream commit our patches sit on**, never our own HEAD and never `master`’s tip
(which overstates the base whenever master is fast-forwarded but `custom` not yet rebased). The
timestamp is that commit’s **committer date and time in UTC** — never build time — and exists only
so the names sort. **Two halves that must stay in step**: `upstreamBasePin()` in `app/build.gradle`
(via `providers.exec` — a plain `ProcessBuilder`/`String.execute()` is a configuration-cache
failure) and **`tools/fork-version.sh`** (the single renderer for the pipeline and for
`tools/bump-build.sh`’s printed line). Both **degrade rather than fail**: no `master` ⇒ no pin, the
timestamp unreadable ⇒ `+g<sha>` alone. A missing pin must never cost a build.

**The numbers (2026-12-08).** `tools/bump-build.sh` raises them in `gradle.properties` before every
build: `FORK_VERSION_CODE` is the versionCode, one higher with every build and never reset;
`BUILD_NUMBER` is the `+NNN` counter, restarting at 0 whenever the base differs from
`customBuildPin`, else rising by one. `customBaseVersionName`/`customBaseVersionCode` mirror
upstream’s `defaultConfig` pair (copied by hand when upstream moves it); nothing computes from the
code any more. The counter is **zero-padded to three digits in `versionName` as well as in the file
name** — before +63 the file read `+062` while the manifest read `+62`.

Filter notes:
- `ノート:` / `Note:` are mandatory `javac` summary notes for deprecation/unchecked usage; `-Xlint:none` and `-nowarn` do not suppress them.
- `[CXX5304]` is a benign SDK-XML version-skew message from the NDK pipeline. Brackets must be escaped (`\[CXX5304\]`) for `grep -E`.

**Server JARs (`assets/am.jar` + `main.jar`) — the ADB-mode landmine.** Both are
gitignored and regenerated every build by `:server:create<Variant>ServerJars`
(server/build.gradle), which `d8`-compiles them straight into `app/src/main/assets/`.
`main.jar` is the bootstrap the ADB shell runs to launch AppManager's server; an
empty/missing one makes **ADB mode hang on init then fall back to no-root** (build
+79 shipped a **0-byte main.jar** this way and looked like a code regression — it
was a build race). Two structural guards now prevent it, plus the gate in the build command:
1. **Ordering** — `app/build.gradle` makes `merge<Variant>Assets dependsOn
   :server:create<Variant>ServerJars` via a plain `tasks.matching` edge (the old
   `applicationVariants.mergeAssetsProvider` edge was unreliable under the
   configuration cache — that's how +79 slipped through).
2. **Atomic writes** — server/build.gradle `d8`s each JAR into a **per-variant**
   `server/build/serverjars-tmp/<buildType>/` dir (temp name must keep the `.jar`
   suffix — d8 rejects others; per-variant because release+debug jar tasks run in
   parallel and share nothing), then `Files.move`s it into `assets/`, so a racing
   consumer sees a whole JAR or none, never a partial. Diagnose a suspected recurrence
   with `unzip -p <apk> assets/main.jar | wc -c` (compare a known-good vs bad APK).

## Translation workflow

白い熊 supplies an English label plus its Japanese translation and where they see it. Procedure:
1. Find the matching string-resource name in `app/src/main/res/values/strings.xml` (e.g. "Frozen apps" → `name="filter_frozen_apps"`).
2. Add `<string name="…">…</string>` to `app/src/main/res/values-ja/strings.xml` under the marker `<!-- Fork: user-supplied Japanese translations -->`.
3. The translation applies wherever that resource is referenced, including the toolbar (via `MainToolbarPrefs.titleForKey`).

## Protected profile (`必要`)

Any app that is a member of an apps profile named **`必要`** is hard-blocked from being frozen and uninstalled. Enforcement sits at the two low-level chokepoints, so no UI path (single-app, batch, profile application, future code) can bypass it.

| Chokepoint | Behaviour |
|---|---|
| `FreezeUtils.freeze(pkg, userId, type)` | Throws `RemoteException` for protected packages. The 2-arg `freeze` delegates to this; all freeze methods (disable/suspend/hide) run after the guard. |
| `PackageInstallerCompat.uninstall(pkg, userId, keepData)` | Returns `false` at the very top, before any work or accessibility dialog. |
| `profiles/ProtectedAppsProfile.java` | Helper. `getProtectedPackages()` unions `packages` from every apps-profile named `必要`. 3 s TTL cache. **Fails open** (a stuck block is worse than briefly missing protection). Call `invalidate()` after profile changes. |

Concrete refusal messages fire at four entry points — the main-list freeze icon, app-details freeze, app-details uninstall, and batch freeze/uninstall — using `R.string.protected_profile_block` (single, `%s` = label) and `R.string.protected_profile_block_multiple` (list, `%s` = names joined with `、`).

## Reference notes — read the matching file BEFORE touching an area

The detailed notes (chokepoints, landmines, on-device measurements, the "why") live in
**`.claude/reference/`**, one file per area. They are **not** loaded automatically — this file must
stay under Claude Code's 150k-character limit — so **read the file for an area before editing, debugging
or answering a question about it**, and read `privileges-and-startup.md` before any rebase.

| File | Read it when the work touches |
|---|---|
| `.claude/reference/privileges-and-startup.md` | `Ops`, `PrivilegeWatchdog`, `LocalServices`, `SplashActivity`, `FeatureController`, component names/aliases, an ANR or frozen window, `LastScreenPrefs`, `AppDb.sLock`. |
| `.claude/reference/freeze.md` | `FreezeUtils`, gates and levels (`FREEZE_TOTAL`, `setLevel`, `levelOf`), `FreezeLevelBadge`, hide/suspend/disable, `ProtectedAppsProfile.ALWAYS_PROTECTED`, the uninstall chokepoint. |
| `.claude/reference/main-list.md` | `MainActivity`, `MainRecyclerAdapter`, `MainViewModel`, `MainToolbarPrefs`/`AppPanePrefs`, `RowPills`, notes, profile pills, the shelf, lenses, sort, the app pane and batch pane, layout/columns/separators, the icon cache, the top bar, `PillSpan`, `ListScreenActivity`. |
| `.claude/reference/theme-and-dialogs.md` | `ForkThemeUtils`, toasts, `ForkDialog`, dialog and bottom-sheet borders, dynamic colour. |
| `.claude/reference/backup-restore.md` | `BackupOp`/`RestoreOp`, `BatchOpsManager`/`BatchOpsService`, the progress page and `OpLog`, backup parts, `BatchBackupOptions`, cancel, `BackupItem`/`BackupCleaner`, `InstallSourcePrefs`, `AppBackupDialogFragment`, external-data restore. |
| `.claude/reference/settings-export-automation.md` | `SettingsBackupManager`, `SecurityPrefGuard`, the Export/Import panel, `StateExportReceiver`, `AutomationAuth`, `AppDataClient`/`AppDataContract`, `OwnDataProvider`, `AutomationCallers`, `MigrationKit`. |
| `.claude/reference/snooping.md` | Anything under `snooping/` or `trackers/`, the 盗み見 tab, app-ops/permission writes, the network lever, `AppDetailsSnoopingItem`, cross-tab state (`mStateEpoch`). |
| `.claude/reference/device-policy.md` | `devicepolicy/` — `DevicePolicyBridge`, `PolicyApiClient`, locks delegated by 白い熊 雫, the policy card and padlocks, `DangerDialog`; also the sister-app job-id rule in `AppDataClient`. |
| `.claude/reference/battery.md` | `battery/` — sampler, parser, Room migrations and schema versions, the battery screens, Doze on the Mate XT. |
| `.claude/reference/process-monitor.md` | `processreaper/` — classifier, kill routing, leak grouping, `SystemHealth`, the monitor's dialogs. |
| `.claude/reference/virustotal.md` | `scanner/vt/` — the APK-vetting chain, `VtContract`, `VtReportActivity`, `VtVerdict`, uploads, parking, the key store, bundles, the in-house install. |
| `.claude/reference/installer-downgrade.md` | `PackageInstallerActivity`/`PackageInstallerCompat` install and uninstall flags, a downgrade (installer dialog or Restore), system-flagged apps, `pm uninstall -k`; signing certificates of installed apps (`PackageUtils.getSignerInfo`, `isSignatureDifferent`, signature spoofing by microG); also the Android Auto test bench (Desktop Head Unit, content insets, the wallpaper app-op). |
| `.claude/reference/file-dialog.md` | `filedialog/` — any place that saves or opens a file or chooses a directory, `file:` addresses in place of trees, the search by names and tags, the tag list, the section “File dialog” of the UI page. |
| `.claude/reference/share-dialog.md` | `share/` — any place that shares something, direct targets, order and hidden apps of the share dialog. |
| `.claude/reference/filter-look.md` | `filterlook/` — `FilterHead`, the share bar, the fold-under, `MainFilterHead`, any screen's search, filters or sort, `FilterLookPrefs` screen keys, the “Filters” section of the UI page. |
| `.claude/reference/branding.md` | Any user-visible text naming the app, the About screen, links to a repository — and after every rebase (new upstream strings saying “App Manager”). |

### Rules that hold everywhere (each is explained in the file named)

1. **A `ComponentName` for one of our components** takes its package from `BuildConfig.APPLICATION_ID` and its class from the namespace `io.github.muntashirakon.AppManager.…` — never both from the applicationId (`privileges-and-startup.md`).
2. **On every rebase:** `Ops.isValidMode` must list every `@Mode`, `MODE_SHIZUKU` included; a conflict there is never "take upstream" (`privileges-and-startup.md`).
3. **No `SelfPermissions`/`Users`/`LocalServices` call in a lifecycle or menu callback** — it ANRs while the privileged server is being bound. Ask on a worker (`privileges-and-startup.md`).
4. **A read-only UI path never takes `AppDb.sLock`** — use the `NoLock` readers; no heavy non-DB work inside the lock (`privileges-and-startup.md`).
5. **Any lookup that can meet a frozen app** passes `MATCH_UNINSTALLED_PACKAGES | MATCH_DISABLED_COMPONENTS`, or a hidden package resolves to nothing (`freeze.md`).
6. **A new per-row flag read from a live `ApplicationInfo`** is set in **both** list builders (`PackageUtils.getInstalledOrBackedUpApplicationsFromDb` and `MainViewModel.getNewApplicationItem`) (`freeze.md`).
7. **Changing the freeze gate set** (a fifth gate, or dropping hide) must be told to the 白い熊 自由作業盤 repo before shipping; 雫, 応用管理 and 自由作業盤 are never frozen, suspended or uninstalled (`freeze.md`).
8. **The shell cannot do everything it appears to:** no `pm hide`, no component-state change, no `pm disable` state 2; platform writes are accepted and discarded — **re-read after every write** and report what actually landed (`freeze.md`, `snooping.md`).
9. **Wire formats are never renamed or renumbered:** `SettingsBackupManager.Category` ids, snooping capability ids and `SnoopingState` numbers, `FREEZE_*` values, `BackupOption` keys, lens/shelf ids, 雫 policy method names, the automation extras (`text` vs `result`), `VtContract` names.
10. **A write that changes what the list shows** calls `BroadcastUtils.sendPackageAltered`; a write in app details that changes what an app may do bumps `mStateEpoch` (`freeze.md`, `snooping.md`).
11. **A new `shared_prefs` file** is classified in `SettingsBackupManager` — or put in `EXCLUDED_PREFS` when it is device-local state. An import never goes through the `SharedPreferences` API (`settings-export-automation.md`).
12. **Every screen is black-yellow (+123)** — `AppearanceUtils` pins the theme for all activities, so a new one needs no line anywhere. **A colour is a role, never a literal:** XML names `@color/fork_*` / `@color/theme_bright_yellow` (never `#FFFF00`, never `@android:color/black`), code asks `ForkPalette.get(...)`; a new dialog goes through `ForkDialog` (or it is borderless); a button built in code calls `Pills.button`; pass an **activity** context to `LayoutGeometry` (`theme-and-dialogs.md`, `main-list.md`).
13. **Room:** never renumber a live migration (the database is at version **13**; upstream tables are appended at the fork's next free version), and every `@ColumnInfo(defaultValue)` must match its `ALTER … DEFAULT` exactly, or the app dies at start (`battery.md`, `virustotal.md`).
14. **A registry key is never simply renamed** — `MainToolbarPrefs.alias`; adding to `DEFAULT_VISIBLE` is inert on an edited install and needs a one-shot migration (`main-list.md`).
15. **Confirm `BUILD SUCCESSFUL` before signing** — a build that died mid-way leaves the previous unsigned APK behind and the pipeline will happily sign it under the new name (`battery.md`).
16. **An app's enabled state is changed only through `FreezeUtils.setEnabledStateGuarded`** — a bare `setApplicationEnabledSetting` on some system apps (`com.huawei.lbs`) kills `system_server` and loses the write (`freeze.md`).

## Conventions

- Fork-only Java/XML additions get a comment beginning `// Fork: …` (or `<!-- Fork: … -->`) so they're recognisable later.
- New public Java files start with `// SPDX-License-Identifier: GPL-3.0-or-later`.
- The selection toolbar button label is whatever `MainToolbarPrefs.titleForKey` returns; the menu-XML title is overridden.
- For new toolbar actions: id in the selection-actions menu XML + key registered in `MainToolbarPrefs.ALL_KEYS` + entries in the three switch maps + dispatch in `MainActivity` + (optionally) gating in `MainBatchOpsHandler`.

## Keeping notes

When a new piece of knowledge surfaces (a new chokepoint, a non-obvious file naming convention, a regression cause), write it into the matching file under `.claude/reference/` so it persists into the next session. **Keep this file lean** — Claude Code truncates a `CLAUDE.md` over 150k characters, which is why the notes were moved out on 2026-11-15. Only a rule that must hold in *every* session earns a line here, under *Rules that hold everywhere*; a new area gets a new reference file and a row in the index.

## Commit / branch process

- `custom` is a growing stack of small, self-describing commits on top of upstream `master`. **Keep appending commits**; when a new upstream version is released, **rebase `custom` onto it (“up”)**. There is no goal to squash the history down to a fixed number of commits — do not autosquash/collapse the stack.

## Commit convention — no Claude attribution

Do **not** add any `Co-Authored-By: Claude …` trailer — nor a "🤖 Generated with Claude Code" / Anthropic-attribution line — to commit messages or PR bodies in this repo. 白い熊 does not want Claude attribution in the history; this **overrides** the harness's default to append such a trailer. End commit messages at the last line of the body. (The existing history was scrubbed of these trailers on 2026-06-08; the global rule lives in `~/.claude/CLAUDE.md`.)
