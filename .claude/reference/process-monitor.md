# Process monitor / reaper (`processreaper/`)

> Moved verbatim out of `CLAUDE.md` (2026-11-15) to keep that file under the size limit. `CLAUDE.md` holds the index; add new knowledge about this area **here**, not there.


Fork replacement for the legacy "Running apps" screen, now **deleted** (`RunningAppsActivity`/`Adapter`/`ViewModel`/`RunningAppDetails`, their layouts/menus, the manifest + `activity_main_actions` entries, and `Prefs.RunningApps`). The **shared** enumeration infra it relied on stays — `runningapps/ProcessParser`, `ProcessItem`, `AppProcessItem` (the monitor uses these). The two now-dead `PREF_RUNNING_APPS_*` keys are kept in the `AppPref` enum with inlined int defaults (0) to avoid touching the persisted enum's ordering. Entry point: the standalone gauge icon (`drawable/ic_monitor.xml`, custom `actionLayout` `view_toolbar_monitor.xml`) left of the filter icon on the main top bar; long-pressing the monitor's overflow opens the 白い熊 応用管理 UI page (same `attachOverflowLongPress` trick as MainActivity).

- **Enumeration** reuses `runningapps/ProcessParser` (made callable via the new `public static getRunningProcessList()`). Live **instantaneous CPU%** is NOT from `ProcessItem` — its `cpuTimeConsumed` is truncated to whole seconds (`Ps.java` divides ticks by CLK_TCK). The monitor samples raw `utime+stime` ticks itself via `Runner.runCommand("cat /proc/[0-9]*/stat …")` and diffs across refreshes (`ProcessMonitorViewModel.sampleCpuTicks`). **Memory ranks by PSS, not RSS** (`samplePss`): RSS double-counts shared pages, but killing a process frees roughly its *unique* footprint = PSS, so PSS is the right number for a reaper. **LANDMINE:** non-root shell **cannot** read `/proc/<pid>/smaps_rollup` (ptrace-gated → `EPERM` cross-process; only ~8 of ~787 pids, all shell-owned, are readable) — verified on-device, so the cheap `/proc` path is dead. The only source is `dumpsys meminfo`'s "Total PSS by process" section (`<kB>K: name (pid N …)`), parsed pid→bytes and **cached `PSS_TTL_MS` (15 s)** because that dumpsys is heavy and memory moves slowly (vs. the 2 s CPU tick). `memBytesFor(p)` returns PSS when known, else falls back to `p.getMemory()` (RSS) — used for both the displayed size and the sort key in all three row builders (`singleRow`/`sharedRow`/`leakRow`).
- **`ProcessClassifier`** = PROTECTED vs KILLABLE. **LANDMINE:** `ProcessParser` resolves uid 2000 to its owning package `com.android.shell`, so every shell process (incl. orphaned `logcat`) arrives as an `AppProcessItem` — gate leak/shell logic on the **kill method** (`METHOD_SIGKILL` = shell-owned), NEVER on `instanceof AppProcessItem`. Smart kill router: app package → `PackageManagerCompat.forceStopPackage`; package-less shell pid → `kill -9 <pid>` (shell can signal its own uid; the legacy screen wrongly gated this on root). Built-in denylist (Tasker/Shizuku/self/IME/system…) + **user-editable** protected set (`ReaperPrefs`, tap-Protect/Allow); the privilege chain (our own `am.jar`/`main.jar` server, Shizuku) is hard-protected so the reaper can't sever its own kill ability. The **built-in denylist is itself user-overridable** (`ReaperPrefs` `allowed_packages`): **long-press** a built-in-protected app (e.g. Huawei Home) → "Allow killing" makes it killable; long-press again → "Restore protection". `ProcessClassifier.isOverridableDenylist(pkg)` (= in `DENYLIST` && NOT a `SHELL_PROTECT_SUBSTR` match) gates this — the privilege chain (shizuku/am/self) can never be overridden. The adapter routes long-press to the override toggle for these apps (instead of multi-select) and hides their Protect button; `classify`'s denylist check skips protection when the pkg is in the allowed set and not privilege-chain. The foreground launcher still shows "in use" while it's on screen, so kill it from inside the monitor (launcher backgrounded). **LANDMINE — our own command shells:** `Runner` pipes every command (including the kill) through a long-lived `sh` spawned by the `:priv:0` server, plus transient `sh -c` helpers per command (each refresh runs several dumpsys/cat). These arrive as bare `sh` tagged `com.android.shell` (uid 2000) — the cmdline-substring guard misses them, so they were mis-grouped as a killable **"sh ×N" leak**; tapping it tried to `kill -9` the very shell running the kill and failed with "Couldn't kill". Fixed by three layers: (1) **ancestry protection** (`ProcessClassifier.ancestryProtectedPids`) walks each pid's `PPid` chain (harvested for free from the same `/proc/*/stat` batch — field 1 after `comm` — into `mPpid`) and protects (`"privilege"`) anything descending from our roots; genuine orphaned leaks (reparented to init) are NOT descendants and stay killable. (2) **LANDMINE — root detection can't use `ProcessParser`:** the `:priv:0` server runs as **uid 2000** with **`comm` = "main"**, is **reparented to init**, and `ProcessParser`'s name/cmdline fields don't expose our package for it — so the server was never flagged as a root and the walk `sh → main(:priv:0) → init` hit nothing. Roots are read straight from `/proc/*/cmdline` via `grepOurRootPids()` (`grep -la -e <pkg> -e shizuku -e am_local_server /proc/[0-9]*/cmdline`). **The chain is INVERTED from the obvious guess:** the ADB-mode tree is `am_local_server (uid 2000, comm "main", reparented to init) → sh → sh → shiroikuma.oyokanri:priv:0`, i.e. the package-bearing `:priv:0` is the **leaf** and the two helper `sh` are its **ancestors** — so a pure descendant-closure from the `:priv:0` root never reaches them. Two cover it: (a) the grep also matches `am_local_server` (the true top of the chain) so its whole subtree closes downward; (b) `ancestryProtectedPids` also walks **UP** via PPid from each **uid-2000** root, adding ancestors until init (pid ≤ 1) — never from the app / shizuku-api (uid ≥ 10000, zygote children — walking up would hit the shared zygote and over-protect everything). (3) **Liveness filter:** the monitor's own pipeline (`ps`, `cat`, `sed`, `sh` — all names in `TRANSIENT`) spawns helpers that land in the enumeration then die ms later, masquerading as a leak. `load()` now enumerates FIRST, reads `/proc/*/stat` AFTER, and drops any pid absent from that later stat read (ghosts gone; the persistent server shell that survives is caught by ancestry). Also, SIGKILL **reports by whether the kill was permitted, not by exit code or a liveness probe** (`doKill`): `kill -9` returns non-zero if any listed pid already exited (ESRCH), and — the subtler trap — it returns *before* the kernel finishes teardown, so an immediate `[ -d /proc/$p ]` race-catches a dying/zombie entry and reports a false "Couldn't kill" even though the row vanished. For a same-uid SIGKILL the only true failure is **EPERM**, so `doKill` runs `kill -9 <pids> 2>&1` and fails only if the output contains "operation not permitted"/"permission denied"; ESRCH ("No such process") and silent success both count as killed. **Actively-in-use protection** (reason `"in use"`): the foreground/top app(s) and any process hosting a live **foreground service** (media/nav/recorder/sync) are protected so you can't one-tap kill what's on screen or playing. Detected in `ProcessMonitorViewModel.gatherActivePackages()` by parsing `dumpsys activity services` (ServiceRecord blocks carrying `isForeground=true`) and `dumpsys activity activities` (every `ResumedActivity` line — plural on the foldable in split-screen), unioned into a package set passed to `classify(...)`. The set is **cached `ACTIVE_TTL_MS` (5 s)** because the two dumpsys parses are heavier than the per-tick `/proc` read and foreground state changes slowly; best-effort, so a parse miss just drops back to the prior (less-protective) behaviour, never a crash. These rows render grey (`MONITOR_PROTECTED`) with no Kill/Protect button — no adapter change was needed.
- **Leak grouping** clusters identical package-less shell commands into one "comm ×N — LEAK" row (multi-pid `kill -9`); leaks are **pinned to the top** of the sort (they're tiny and would otherwise sink). The cluster size is the **configurable** `MonitorPrefs.getLeakThreshold` (default 3, min 2, max 10; known-transient comms in `TRANSIENT` floor at 2). An optional **min-age** filter (`getLeakMinAgeSec`, default 0 = off) only flags a cluster once its **oldest** member has lived that long — so a momentary burst isn't flagged; age is `elapsedRealtime − starttime/CLK_TCK`, with `starttime` (proc stat field 22 → `mStart`) harvested from the same `/proc/*/stat` batch as ppid. Shared processes (one pid, many packages, e.g. `system_server`) dedupe into one row. **Multi-process apps collapse by package** (`appRow`): a browser's main + `:tab`/`:gpu` children (same package, uid ≥ 10000, not shell) become ONE row summing RAM/CPU with all pids — force-stop kills the whole package anyway, so N near-identical rows were just noise (`isAppGroupable` gates it; single-process apps still go through `singleRow`). Toolbar subtitle shows "N processes · M killable · L leaks". A **toolbar SearchView** (`action_monitor_search`, themed yellow-on-black) filters the live list by app label / process name / package (`ProcessMonitorViewModel.setQuery` → `filterRows` over the cached `mAllRows`); the query survives the 2 s auto-refresh because every load re-applies it. (Search is the way to find a specific app like the launcher, which sinks low in the PSS-sorted list.) **Tap a row opens the dedicated `ProcessDetailActivity`** (a full screen, not the kill dialog — kill is the per-row ✕ button or the detail's "Kill" toolbar action). It's launched with the cheap fields as Intent extras (pid, pids[], pkg, title, killable, method, uid, reason, user, cpu, pss, in-use) and gathers the rest fresh for its one pid via a single privileged read of `/proc/<pid>/{status,stat,oom_score_adj,oom_score,attr/current,cgroup,cmdline,fd}` (marker-delimited `@ST@`/`@SS@`/… sections, parsed in `gather()`), plus app metadata from the PackageManager. Sections: Process · Memory (PSS/RSS/peak/virtual/data/stack/swap/FDs) · CPU & scheduling (CPU%/CPU time/priority/nice/policy/ctxt switches) · Lifecycle & security (oom_score_adj/oom_score/in-use/age/tracer/seccomp/SELinux/cgroup) · App (label/version/SDKs/system/debuggable/install dates/paths) · Classification. Values render as a two-column label→value list, **selectable** (copyable). A tappable **app icon header** sits at the top (`addIconHeader`, `ImageLoader`) — icon on the left with the app label (large) + package id (smaller) stacked to its right; tap the header to jump into `AppDetailsActivity`. Toolbar: App details (→ `AppDetailsActivity`, real apps only), Kill, Refresh. Must be in `AppearanceUtils.isYellowOnBlackActivity()` + a manifest `<activity>` with `AppTheme.YellowOnBlack`. Long-press still does override/multi-select; the per-row buttons still Protect/Kill. **The whole detail page is settable** in the 白い熊 応用管理 UI "Process detail page" group: header **icon size** + **line padding** sliders (`MonitorPrefs.getDetailIconDp`/`getDetailRowPadDp`), plus the five text surfaces (app label, app ID, section header, field label, field value) each with full font attrs via the data-driven `FontPrefs`/`FontUtil.apply` system (family + weight + size) + colour (`ColorPrefs.MONITOR_DETAIL_*`). `ProcessDetailActivity` sets factory defaults then `FontUtil.apply(tv, FontPrefs.MONITOR_DETAIL_*)` (size 0/weight 0/family "" = inherit, so DEFAULT cascades). A **faceted filter** (toolbar funnel `action_monitor_filter`) narrows the list across two AND-ed dimensions — killability {Killable, Protected, **Togglable**} × type {User, System, Shell, Leaks} (`ProcessMonitorViewModel.setFilter(killMask, typeMask)` + `typeOf(row)` + `killBits(row)`; combined with the search query in `filterRows`). The killability facets **OR-combine** (`killBits` is a bitmask): a **Togglable** row is protected *now* but user-flippable to killable (`isTogglable` = reason `"you"` OR `isOverridableDenylist`), and it also carries `F_PROTECTED`, so **Killable + Togglable = everything that can ultimately be killed**. Session-only multi-choice dialog; nothing checked in a dimension = unconstrained.
- **Prefs / UI** (all in the `pref_monitor_*` "Process monitor" group on the UI page; live via per-bind reads + `onResume` separator reload): columns — adaptive (default, the 450dp auto-fit grid) or a fixed 1–4, held in `MonitorPrefs` and picked from the **same single-choice dialog as the main list** (`ProcessMonitorActivity.showLayoutPicker`/`applyListLayout`, mirroring `MainActivity`; the top-bar grid icon used to cycle blind, which showed neither the options nor the current one) — app-icon size, row vertical padding, **leak threshold + leak min-age** sliders, four row-state colours (`ColorPrefs.MONITOR_KILLABLE/LEAK/PROTECTED/USER_PROTECTED`), and the separator grid (`MonitorSeparatorPrefs` + `ColorPrefs.MONITOR_SEPARATOR_H/V`, drawn by `MonitorSeparatorDecoration` — a copy of `MainSeparatorDecoration` that also draws a top line on the first row).
- **System-health header (白い熊, +051).** `processreaper/SystemHealth.java` + `@id/monitor_health` above the list, bound by `ProcessMonitorActivity.bindHealth`. Exists because on 2026-10-29 the phone crawled while the monitor showed nothing: 160 % of 800 % CPU, load 17 — **the load is ~32 Huawei kernel threads parked in D state (`bbox_main`, `mailboxNormal`, `hisee_mntn`, …), always counted, never working; never read load average as a symptom here** — and the cause was the Huawei launcher after 16 days holding **67 Activities with 0 ViewRootImpl** and **378 MB GL mtrack**. Neither figure is in a CPU or PSS ranking. Two cadences: the fast half (uptime, MemAvailable, `workingset_refault_file` + `pgmajfault` rates, `PowerManager.getCurrentThermalStatus`, and the graphics allocator HAL's PSS, now captured by name inside the existing `samplePss` pass) every refresh — `/proc/meminfo`/`/proc/vmstat` are world-readable so they are read in-process; the slow half, **`dumpsys meminfo --checkin`** (~9 s here, vs ~4 s for the plain dump), once per `OBJECTS_TTL_MS` (60 s) on its **own** thread behind `mObjectsBusy`, so it never stalls the 2 s loop. **Checkin covers app (Java) processes only** — the allocator and other natives come from the plain dump. Line shape: `4,pid,name,` + four groups of four (the PSS total is `t[18]`), then labelled categories of 8 values, then **directly after `Other mtrack`'s eight** the objects: Views, ViewRootImpl, AppContexts, Activities; a line of any other shape is skipped. Flags: activities − windows ≥ `ACTIVITY_LEAK_EXCESS` (5) — a stopped back-stack Activity keeps its window, so the two agree in a healthy app — or GPU ≥ 256 MB, or GPU growth ≥ 128 MB since the screen was opened. A flagged line taps through to the row's `ProcessDetailActivity`, which gained an **App objects** section (`dumpsys meminfo <pid>`). **The allocator's PSS does NOT track app GPU memory one-for-one**: it stayed ~695 MB after the launcher was recycled and released its 378 MB, so it is shown with its session delta and never used as a flag by itself. First live run also flagged `shiroikuma.handyrss` (63 Activities / 1 window / 22 990 Views / 809 MB PSS) — a leak in that sister repo, not here. **A high absolute GPU size is NOT a leak (白い熊 / 地図, +079, 2026-11-12).** `shiroikuma.chizu`'s OpenGL map renderer holds ~304 MB of GL mtrack flat for its whole session (measured on the phone, byte-for-byte steady across samples; activities 1 / ViewRootImpl 1) and was wrongly called `LEAKING` by the `GRAPHICS_HIGH_BYTES` threshold alone. A leak is now **`SystemHealth.Suspect.isLeak()` = retained screens (`leaksActivities()`) OR growth ≥ `GRAPHICS_GROWTH_BYTES`** — never the absolute size. The absolute-≥256 MB condition still *enters* the app into `mSuspects` so it is surfaced, but as **heavy-but-steady**, not a leak: `Row.leakGenuine` (set from `isLeak()` in `markLeakSuspects`) drives the split — a genuine leak is pinned top, orange, `LEAKING`, counted in the header, force-stop-and-relaunch; a heavy app keeps its ordinary row colour, sorts by its own PSS (not pinned), wears a calm yellow `HIGH GPU` badge (`monitor_badge_heavy_gpu`) with its GPU-size note, is **not** force-stoppable via the leak pill (`leakPackage` null unless genuine), and is named separately in the header (`monitor_health_heavy_summary`, dim). **Rule: a leak is accumulation (screens kept or GPU growing); steady high GPU — a 3D map, a game, a camera — is normal and never `LEAKING`.** The founding launcher case trips both surviving signals, so nothing that mattered is lost.
- **Dialogs LANDMINE:** `DynamicColors.applyToActivityIfAvailable` (in `AppearanceUtils`, run after `setTheme`) clobbers the activity's `materialAlertDialogTheme`, AND `MaterialAlertDialogBuilder.create()` overrides the window background with its own borderless `MaterialShapeDrawable`. So themed dialogs must (a) pass `R.style.ThemeOverlay_AppTheme_MaterialAlertDialog_YellowOnBlack` **explicitly** to the builder (for yellow text/radio), and (b) set the bordered drawable on the **window background after `show()`** (`presentWithYellowBorder`) — theme attrs alone won't paint the border. The yellow-on-black dialog overlay now also pins `colorControlActivated` (selected radio) and a 2dp border stroke. Any new fork screen must be added to `AppearanceUtils.isYellowOnBlackActivity()` or it gets the dynamic theme.
- **Process-start watch (白い熊, +094, 2026-11-15).** `processreaper/ForkStartWatch.java` + `ForkProbeService` + the header line / panel / staged fix in `ProcessMonitorActivity` (`addForkLine`, `showForkPanel`, `onFixResult`, `showStopChecklist`). Exists because on 2026-11-15 (kernel uptime 62 d) freshly forked zygote children aborted with `F zygote64: seccomp_policy.cpp:179] Could not set seccomp filter of size 224: Out of memory` and WebView renderers with `[FATAL:sandbox_bpf.cc(139)] Kernel refuses to turn on BPF filters`, which kills the host app (`crash wasn't handled by all associated webviews`) — 書籍閲覧, 自由作業盤 and 習得管理 all died that morning. **Measured, not guessed:** ordinary memory was NOT exhausted (MemAvailable 4.7 GB) but MemFree was 93 MB; SUnreclaim 1.8–1.9 GB, `kmalloc-64` 5.2 M objects (318 MB), `vmap_area` 308 k objects. **The failure is intermittent** — solid bursts of ~6 failures/min (08:31–08:41, 09:29–09:55) with processes starting normally in between, and the 08:41 burst ended with no intervention, so **`am kill-all` is unproven as a cure** (the last failure was 4.5 min before it). Which kernel allocation fails is **unproven** (no root: `/proc/vmallocinfo`, `buddyinfo` unreadable; the seccomp chain cap is ruled out because `zygote64` and `webview_zygote` failed together and recovered). **Load average is never a symptom here** (see the health header note). Signals: (1) `usap64`/`usap32` count, taken from the `comm` field of the existing `/proc/*/stat` batch — an empty pool for 8 s only *triggers a probe*, it is never a verdict; (2) log scan on its own thread every 10 s through the privileged shell — `logcat -d -b main,crash -s zygote64:F zygote:F DEBUG:F`, incremental with `-T`, first scan takes the whole buffer; **the crash dump repeats the seccomp line as an `Abort message` under tag `DEBUG`, so only zygote's own line is counted**; the crashed app's name comes from the `>>> name <<<` line of the same logging pid; **the `events` buffer is empty on EMUI**, so process starts cannot be read from the log; (3) the fork probe — bind to `ForkProbeService` (`isolatedProcess`, `:forkprobe`; `AppManager.onCreate` already returns early in an isolated process), 8 s time-out, the service kills its own process in `onUnbind` so each probe forks anew, and the prober waits for the old process to be gone. **Never call `probe()` on the main thread.** Status: FAILING = a failure line within 90 s not followed by a passing probe, or a failed probe within 90 s; RECENT = a failure within 30 min. Fix is staged, a probe after each step, stop at the first pass: probe only → `am kill` of the ticked background apps (`fixCandidates()` = rows the classifier already calls force-stop-killable, so in-use/protected/denylist/privilege-chain are out; 雫, 自由作業盤 and self excluded by name in `neverStop` as well) → force-stop of the ticked heaviest. LiveData results are guarded by `mProbePending`/`mFixPending` because a re-created activity (a fold) gets the last value re-delivered.
- **Diagnostics (白い熊, +094).** `diag/ForkDiag.java` is the app's first Diagnostics store, per the global `diagnostics-ui-settings` skill: switches off by default in `shiroikuma_diag` (in `SettingsBackupManager.EXCLUDED_PREFS`), files `Android/data/shiroikuma.oyokanri/files/diag/oyokanri-<kind>_<yyyy-MM-dd>.txt` (**never `.log`**), every write opens-appends-closes (so a deleted file is simply recreated), 16 MB/day cap, keep-N-days, export/share/purge and the recording notification (`ForkDiagReceiver`: Mark, Turn all off). The section is `FontsPreferences.buildDiagGroup`. One kind so far: `forkstart` — `episode-start`/`failing`/`episode-end`/`sample` lines with the memory figures, `log` (new failures found), `probe`, `fix`. **A new recording = a new `KIND_*` in `ForkDiag.KINDS` + a switch row in its themed subsection.** The record is what will settle whether stopping apps cures the start failure: compare `probe` results before and after each `fix` line across episodes.
- **Process-start watch, second pass (白い熊, +095, 2026-11-15).** A live test settled the open question above: `am kill-all` at 11:50:06, in the middle of a burst failing every 10 s, gave **zero failures in the next 95 s** and seven processes started — so ending cached processes **does** clear a burst (it is relief, not a cure: after the 10:00 kill the failures crept back in ~20 min). MemFree went 444 MB → 1.59 GB while `SUnreclaim` did not move, so the leaked slab is not what runs out. **During a burst 応用管理 itself cannot be started**, hence: (1) **`ForkWatchService`** — opt-in foreground service (switch `ForkDiag.isWatchOn`, key `watch_background` in `shiroikuma_diag`; started from the switch, `AppManager.onCreate` and `BootReceiver` via `ForkWatchService.sync`), ticks the watch every 60 s / 30 s (recent) / 10 s (episode), no wake lock, alert notification with **Free memory** → `ForkFix.run(cachedTargets())`. (2) **`ForkStartWatch` is now a process singleton (`get()`)** shared by the view model and the service; `tick` is `synchronized`. (3) **The usap pool count is NOT a signal** (7 `usap64` alive mid-burst) — it is only recorded. (4) **Episode = `active`** (a log failure or a failed probe within 90 s), separate from the UI status; while active the watch probes every 15 s (the pass rate says whether every start fails or the log lines are one service retrying), and in the background a heartbeat probe every 5 min. (5) **The probe is two processes side by side** — isolated `:forkprobe` and ordinary `:forkprobeplain` (`ForkProbeService.Plain`; `AppManager.onCreate` returns early there via `isProbeProcess()` — **keep that early return, or every probe runs the whole app start-up**). (6) **`ForkFix`** holds the fix for both callers: while active, the chosen apps go in **two random halves**, probe (twice on a pass) after each, second half spared on a cure — to separate "too many processes" from "one culprit"; `am kill` through the shell **plus** `ActivityManager.killBackgroundProcesses` (manifest now holds `KILL_BACKGROUND_PROCESSES`), so step 1 needs no privileged server (unverified on EMUI whether the in-process call alone suffices). (7) Diagnostics lines added to `forkstart`: `pre` (ten-minute pre-trigger buffer of rich samples), `sample` (procs/threads/kthreads/zygote children/cached count, wider meminfo, `kernelTop`/`userTop` CPU ticks since the last sample), `snap` (full meminfo, vmstat, slab ≥ 1 MB, memcg counters) and `snapdiff` (largest changes first — episode-start vs a ≤ 10-min-old baseline, episode-end vs start, each fix group), `ctx` (every surviving log line within 2 s of a failure; first three per episode, then one a minute), `fix-app` (package, size, age per stopped app). Sampling runs only while the recording switch is on. **Measured on the phone:** the app holds `READ_LOGS` and `DUMP` (granted), so the log scan and `dumpsys activity lru` work without the server; `/proc/slabinfo` and other processes' `/proc/<pid>/stat` need the shell; **unreadable even to the shell:** `dmesg`, the `kernel` log buffer (empty), `/proc/pressure/*`, `/proc/pagetypeinfo`, `/dev/memcg/memory.stat`, most `vm` sysctls; readable: `/proc/vmstat`, `/dev/memcg/memory.{failcnt,kmem.failcnt,usage_in_bytes}` (all fail counters 0, zygote sits in the root memory cgroup), `pid_max` = 32768 with ~5,900 threads. `zygote64` itself has `Seccomp: 0` — each child installs its own filter. `Committed_AS` was 190 GB against a 14 GB `CommitLimit`.
- **Launcher mark (白い熊, +095).** `drawable/ic_launcher_foreground.xml` is the kanji 応 traced as a yellow outline on black — the glyph of Source Han Serif JP Heavy (SIL OFL), 60 of the 108 viewport units, stroke 2.4. The splash logo is a layer list over it; the legacy `mipmap-*/ic_launcher{,_round}.png` were regenerated from the same path. The TV banner (`ic_banner*`) still carries the old mark.
- **Kernel memory that cannot be reclaimed (白い熊, +097, 2026-11-15).** `processreaper/KernelMemWatch.java`. Measured at 63 d uptime: `SUnreclaim` 1.85 GB = `SlabLarge` 1.04 GB (Huawei's meminfo line for large kernel allocations) + `kmalloc-64` 318 MB (5.2 M objects) + ordinary small caches. **Nothing on a non-rooted phone can free it** — only the allocating driver or a reboot — and it is **not proven to cause the start failures** (the 11:50 kill-all ended a burst without moving it). So the two tools only look for *what grows it*: (1) diagnostics kind **`kernelmem`** (`ForkDiag.KIND_KERNELMEM`, switch on the UI page) — every 10 min a `kmem` line: the figures, change since the last line (wall seconds from `elapsedRealtime`, which counts deep sleep, and awake seconds from `uptimeMillis`, which does not), the ten caches that moved most, and the phone's state (screen, charging, wifi/vpn/mobile transports, wifi and bluetooth radio settings, car mode, display count, top app); driven by `ForkStartWatch.tick`, so it records while the monitor is open or the background watch is on. (2) **Compare kernel memory…** in the monitor's overflow menu — first snapshot, the user toggles one suspect, second snapshot, differences (`KernelMemWatch.compare`; the base lives in the singleton so a fold does not lose it; each comparison is also written as a `compare` line). Both reuse `ForkStartWatch.takeSnap()`. **Header rule (+096):** every tappable line in the monitor's health header is a pill (`addHealthPill`; the failing process-start pill is the *main* pill — 3 dp frame, bold); only non-tappable text uses `addHealthLine`.
- **LANDMINE — a literal line break inside a `<string>` is collapsed to a space by aapt.** A dialog text that needs a paragraph break must carry `\n\n` in the XML. +094–+096 shipped nine multi-paragraph strings with raw line breaks (the fix-result dialogs, the purge warning); fixed in +097, English and Japanese.
- **TV banner (+097).** `mipmap-xhdpi/ic_banner.png` and `ic_banner_foreground.png` (320 × 180) now carry the 応 mark and, from +098, the app name 白い熊 / 応用管理 (Noto Sans CJK JP, regular over bold) in place of upstream's "App Manager".
- **+099 (白い熊, 2026-11-15).** (1) **Every notification's small icon is `ic_default_notification`**, now the 応 silhouette (vector in `drawable-anydpi-v24`, PNG fallbacks regenerated); `ForkDiag`, `ForkWatchService`, `BatteryAlerts` and `WifiWaitService` used other glyphs and were switched. A new notification must use it too. (2) **The monitor's overflow is `showMoreMenu()`** — a `PopupWindow` of `RowPills.actionPill` pills behind an always-shown `action_monitor_more` item, because the platform overflow draws bare-text entries; the long-press to the UI page is attached to that item by id in `attachOverflowLongPress`. A new overflow entry is added to the `titles`/`actions` arrays there, not to the menu XML. (3) The monitor rows passed an unversioned tag to `ImageLoader`, so an updated app kept its old icon for up to 7 days; they now use `ImageLoader.versionedTag(pkg, lastUpdateTime)`. (4) First comparison run: VPN off then on moved `SUnreclaim` by −260 KB / −204 KB and `SlabLarge` by −16 KB / 0 — **the VPN is not what holds the non-reclaimable kernel memory.**
- **Kernel-memory record, second pass (白い熊, +100, 2026-11-15) — for a clean start after the next reboot.** Measured before it: `kmalloc-64` 5,236,548 of 5,236,736 slots in use (a true leak of live objects, not fragmentation); `/proc/stat processes` = 116 M forks in 63 d (~21/s, ≈ one leaked object per 22 forks — a candidate driver, unproven); `/sys/kernel/slab/<cache>/alloc_calls` is absent (no SLUB user tracking), so nothing can name the allocating function; `/sys/power/wakeup_count` and `suspend_stats` are unreadable. The `kmem` line is now **all `key=value` tokens** so `KernelMemWatch.report()` can read it back: `m.*` meminfo kB, `o.<cache>` exact object counts, `d.*`/`do.<cache>` change since the last line, `a.*` activity in the interval (`wallS`, `awakeS`, `screenS` accumulated tick by tick, `forks`, `ctxt`, `netpk`, `n.<iface>`), `s.*` state. A `boot` line when `/proc/stat btime` moves by > 120 s (kept in `shiroikuma_diag` as `state_kmem_btime`), and `full` lines (every cache's object count, caches ≥ 64 KB, all of meminfo) at each boot and every 24 h. **Kernel memory report** in the monitor's More menu: totals and hourly rates since the last `boot` line, Pearson correlation of each interval's growth against each `a.*` counter, and the hourly rate with each state on vs off (only states seen ≥ 20 min each way). **Never rename a token** — the report parses them, and old record files must stay readable.

- **+101 — what the first recorded burst showed, and the probe order (2026-11-15).** Burst 14:53:23–15:00:50: no
  memory signal in the ten minutes before (MemFree 271–837 MB, PSI 0.00, `SUnreclaim` +3 MB, `Percpu` fixed at
  21,936 kB), no process/thread threshold. The isolated probe started 16 of 17 times, the ordinary one 0 of 17;
  **Free memory** from the notification cured it with group A alone (8 cached apps). Working hypothesis, unproven:
  a small fixed kernel pool (per-CPU allocator — every seccomp filter takes a `bpf_prog_stats` block) is full, and
  the isolated probe, bound first, re-took the block its predecessor freed. So `ForkStartWatch.probe` now
  **alternates which process is bound first** and writes `first=ordinary|isolated` in the `probe` line — read the
  next burst by that token. Also: the ongoing watch notification carries **Free memory** while failing (EMUI
  collapses the separate alert and 白い熊 could not find the button); the panel's main pill is **Free memory** while
  failing (`fixFreeMemory`, origin `panel`), with **Choose apps…** for the checklist flow;
  `ForkFix.cachedTargets` reads size and age from `/proc/<pid>/statm|stat` (they were `-1`).
- **EMUI's notification shade shows the app's launcher icon, not the small icon** — and caches it. After the 応
  mark replaced the old one, the shade kept drawing the old yellow “A” although the APK carries the new adaptive
  icon and the new `ic_default_notification` (checked with `aapt2 dump`). Not an app bug; expect it to clear when
  SystemUI restarts.

- **+102 — second recorded burst, the kernel-call probe, and "cached" means the whole app (2026-11-15).** Burst
  18:31:37–18:52:46: both probes failed in both orders for 21 minutes. **Free memory**, group A (10 apps, +1.5 GB
  free) did not cure it — the probe right after had the ordinary process bound first and failing while the
  isolated one, bound second, started — group B (11 more) did. So freed memory is not the cure, a count of
  something is, and ordinary processes are harder to start than isolated ones whatever the order (an ordinary
  start copies the mount table, ~142 mounts, each a per-CPU block, before the filter; 9,232 mounts in
  `mnt_cache`). Ruled out: memory cgroups (everything sits in the root memory group, `failcnt` 0), `RLIMIT_NPROC`.
  New instrument: `KernelProbe` + `cpp/shiroikuma_kernel_probe.c` (in `libam`) — a forked child of the app makes
  `seccomp(SET_MODE_FILTER)` with 1 and 224 instructions, `io_setup` and `unshare(NEWUSER|NEWNS)`; one `kprobe`
  line beside every `probe` line (`seccomp1= seccomp224= iosetup= unshare= tookMs= probe= reason=`; `ok`,
  `ENOMEM`, `errnoN`, `signalN`). Read a burst by whether `seccomp224` turns `ENOMEM` together with the probes
  (kernel-wide) or stays `ok` (specific to the zygote's children). `ForkFix.cachedTargets` now skips any app with
  a process that is not `cch` in `dumpsys activity lru`: one cached helper of the previous app had the whole app
  ended.

- **+103 — what the kernel-call probe showed, and the socket-filter test (2026-11-15).** Burst 19:54–20:00:26
  on +102: `seccomp1` and `seccomp224` from the app's own child returned `ENOMEM` in step with the failing app
  starts (12 of 13 probes agree) while `iosetup` (three per-CPU allocations) worked every time, and all recovered
  3 s after **Free memory** ended 8 apps (+430 MB only). So: the kernel refuses the filter call from **any**
  process (the zygote and its mount-table copy are not needed to explain it), filter size is irrelevant, the
  per-CPU pool is ruled out. Candidate, unproven: the kernel's fixed-size region for compiled filter programs
  (arm64) is full after 63 days, so a new program fits only when a dying process returns its own.
  `KernelProbe.nativeSockets` tests that without a new process: `SO_ATTACH_FILTER` on UDP sockets, 20 × 1 and
  20 × 224 instructions (`sockflt1=refused/tries sockflt224=…`), and a **reserve** socket that holds a filter
  while healthy and is released when all 40 are refused — `reserve=freed-ok@Nms` proves the region idea,
  `freed-ENOMEM@1000ms` contradicts it; `held`/`new`/`none` otherwise. `unshare` is always `errno1` for an app
  and carries no information.

- **+104 — the first socket test measured the room, and was too greedy (2026-11-15).** +103's first healthy line,
  20:04:33, four minutes after a cure: `seccomp1=ok seccomp224=ok` but `sockflt1=16/20 sockflt224=20/20
  reserve=none` — only the first 4 of 41 socket filters in a row were accepted. So on a phone that starts apps
  normally the kernel has room for only a handful of filter programs (released ones come back a little later,
  from a work queue). That measures the pool directly, and it means **a test that attaches many in a row drains
  the phone's whole headroom for a moment**. Reworked: `nativeSockets` now holds at most 6 one-instruction
  filters, counts how many work before the first refusal (`sockfree=N`, `6+` = at least six) and closes them; the
  reserve is set up only when at least 3 fit. On a healthy phone the gauge runs every 30 min at most
  (`QUIET_GAUGE_MS`); with every probe while a probe fails or an episode is active. There is no
  `net.core.bpf_jit_*` sysctl on this kernel (so no JIT region to blame), `optmem_max` is 20480 (not the socket
  charge). Do not raise the gauge's size or rate: if this kernel loses room per program, the test would add to
  the leak.

- **+104 also carries the black-yellow menu and switch rule** — see `theme-and-dialogs.md`; the monitor's ⋮ menu
  is built with `MenuPills.pillRow` (full-width pills with icons).

- **+105 — the cause is established, and the room is now measured and recorded (2026-11-15).** Burst 20:48–20:51
  on +104: three probes in a row read `sockfree=0 reserve=freed-ok@20ms/32ms/32ms` — with no room every filter
  program was refused, and the moment the reserve was released exactly one new one was accepted. **"New processes
  cannot start" is the kernel's pool for filter programs being full**; every app process holds one, something else
  takes the rest over weeks, only a restart returns it. What takes it is still unknown.
  `processreaper/FilterPool` measures the room three ways (all UDP sockets with a one-instruction filter): **quick**
  (≤ 6, every 30 min; also beside every failing probe), **deep** (≤ 2,048; once per boot after 15 min of uptime,
  then every 24 h, and **Measure now**), **size** (≤ 16,384, on demand only). A reading below its cap emptied the
  pool for a moment — app starts in that moment fail — so the caps and rates stay low. New diagnostics kind
  `filterpool` (switch **Filter-program room**): one `room` line per reading — `free= exact= cap= kind= tookMs=
  failing= [reserve=] boot= uptimeS= forks= o.vmap_area= o.kmalloc-64= o.mnt_cache= m.SUnreclaimKB= m.PercpuKB=
  procs= threads= apps=` — and a `churn` line for the churn test (2,000 programs created and released one by one,
  room before and after: tells whether program churn itself loses room). The monitor header has a **Filter room N**
  pill (warning colour under 64 exact) → panel: room now, pool size, history since the restart (matched by `boot=`),
  highest/lowest, a least-squares trend per day and per million creations, days left, the latest 24 readings;
  **Measure now**, **Tests…** (Pool size, Churn test). Last values live in `shiroikuma_diag` as `state_pool_*`.
  The fork-based `seccomp` tests of the `kprobe` line now also run only every 30 min on a healthy phone.

- **+106 — the filter-room page and drawn panels (2026-11-15).** `processreaper/FilterPoolActivity` (black-yellow,
  reuses `activity_process_detail.xml`; in `AppearanceUtils.isYellowOnBlackActivity`): hero figure with a meter
  against the measured pool size, six tiles, a chart of the room over time (`PanelViews.Chart`: hollow marks for
  "at least" readings, warning-coloured marks while failing, shaded bands for bursts, an optional second curve —
  apps, processes, creations, mounts, kernel memory — on a scale of its own, touch for a reading's figures), a
  range selector (since restart / 24 h / 7 d / everything, across restarts), the burst list (parsed from
  `episode-start`/`episode-end`/`fix` lines of the `forkstart` recording), the readings table with **Show all**,
  and **Measure now**, **Pool size…**, **Churn test…**. Data: `FilterPool.summary()` / `run(ctx, what)` →
  `Summary{all readings, bursts}`; trend through `FilterPool.trend`.
  `processreaper/PanelViews` holds the shared blocks — `hero`, `status`, `meter`, `tiles`, `heading`, `note`,
  `mono`, `pill`, `dialogBody`, and `pretty(text)` which gives a generated text headings, dim-gold labels and
  bold values. The monitor's **Filter-program room** and **Process starts** panels are built from them
  (`setView`, no longer `setMessage`); the report, comparison and health explanations go through `pretty`. A new
  panel in the monitor is built the same way — never a bare block of text. Churn test of 21:04: room 9 → 6 with
  apps 76 → 79, so 2,000 socket-filter cycles lost nothing; a loss on the process-exit path is not excluded.

- **+107 — the pool is about 1,500 programs (2026-11-15, after the restart at 21:19).** First readings on the
  clean pool: 1,435 free with 63 app processes, 1,434 with 66. Before the restart 6–9 were left, so roughly 1,360
  were lost in 63.4 days, about 21 a day; `kmalloc-64` fell from 5.25 M to 0.19 M objects with the restart.
  Consequences in the code: every deep reading (cap 2,048) now counts to the end, ~80 ms with the pool empty —
  kept once a day because it is what gives an exact figure, but **Measure now** is refused within 10 minutes of
  an exact reading (`REMEASURE_MS`). `Summary.fullest` = the highest exact reading since the restart, whichever
  measurement took it; the "Fullest since the restart" tile and the meter use it (the tile used to say
  "Not measured" unless the Pool size test had run). `store()` no longer lets the half-hourly "at least 6"
  replace a fresher exact reading as the shown figure (`EXACT_KEEP_MS`, 26 h).
- **+108 — the chart drew "at least 6" as 6, and the full count now runs hourly (白い熊, 2026-11-16).** After the
  first night the chart showed a flat line at zero between two exact readings: the half-hourly quick readings
  (cap 6, "at least 6") were plotted at their value and joined into the curve. `PanelViews.Chart` now draws the
  curve through **exact points only**, on a scale **fitted to them** (`mMin`…`mMax`, so 1,435 → 1,380 is
  visible), and puts inexact points as small hollow marks on the top edge (still pickable). `DEEP_MS` is one
  hour (it was 24 h — the night had no exact reading at all); each full count empties the pool for ~80 ms.
  The trend needs `TREND_MIN_POINTS` 5 exact readings over `TREND_MIN_SPAN_MS` 6 h (three points over one hour
  produced "−96.1 a day, 14.4 days"). First real interval: 1,435 → 1,380 in 13.6 h with apps 63 → 76.
- **+109 — no more half-hourly quick reading (白い熊, 2026-11-16: “they are misleading”).** With ~1,400 free the
  cap-6 gauge can only say "at least 6", and the hourly full count makes it redundant. `maybeMeasure` runs the
  full count only; the gauge survives **only beside a failing probe** (`gaugeForProbe`, kind `probe`), where it
  is exact and carries the reserve proof. `rows()` drops every line with `exact=0` unless `failing=1`, so old
  `quick` lines stay in the file but appear nowhere; the charts skip inexact points altogether and the legend
  lost its "at least" entry. An inexact reading **while failing** is kept in the list on purpose: it would
  contradict the full-pool explanation.
- **+110 — held programs counted directly (白い熊, 2026-11-17).** One day of hourly readings: room + app
  processes stayed 1,452–1,463 for 24 h (−3.6 ± 1.8 a day with the app count regressed out), after a one-off drop
  of 43 in the first 13.6 h; forks now ~305 k/day against a 63-day average of 1.84 M/day, and the old loss per
  fork (1 per 86 k) predicts 3.5 a day — fits, unproven. The kernel (5.10) prints `Seccomp_filters:` in
  `/proc/<pid>/status`, readable by the shell (gid readproc): 91 processes in filter mode, 96 programs in sum,
  with 83 app processes. Each `room` line now carries **`fproc=`** (processes with `Seccomp: 2`) and **`fsum=`**
  (sum of `Seccomp_filters`); `Reading.held`/`holders`. **free + fsum** is the figure to watch — its fall is the
  loss, measured, not inferred. Page: second curves "Room + held" and "Held by processes", and the apps tile
  shows the held figure once a reading has it. Caveat: a child that inherited its parent's filter is counted
  with the same program again, so `fsum` can overcount shared programs. Toybox here has no `awk`.
- **Load figures — "why is the phone slow?" (白い熊, 2026-12-13).** `processreaper/CpuLoad`. On
  2026-12-13 (13.8 d up) the Matrix live wallpaper (~56 % of a core), 自由作業盤 (46–60 %, 11 overlay
  windows) and `surfaceflinger` (~56 %) were busy all the time, thermal status 2 capped the fast
  cores at 2.05 of 2.30 GHz — and the monitor showed it only as a list whose order changed every
  2 s, with 応用管理 itself (`:am` 28.9 % + app 12.5 %) and `system_server` (78 %, its own dumpsys
  calls) at the top. Now: (1) the `/proc/*/stat` shell batch carries `CpuLoad.SHELL_TAIL` —
  `/proc/stat`, every cpufreq `policy*` (`scaling_max_freq`, `cpuinfo_max_freq`, `scaling_cur_freq`,
  `related_cpus`) and the two `/proc/vmstat` counters, after the line `@@SYS@@` (the per-pid parser
  stops there). **The app cannot read `/proc/vmstat` on this phone** — the refault pills had shown
  “—/s” for ever; the shell copy fills in. (2) `CpuLoad` keeps the tick samples of the last 30 s
  (`WINDOW_MS`); `Row.cpuFig` = `now` (last refresh), `avg` (window), `life` (ticks ÷ age),
  `ticks`. (3) Sorts: `SORT_CPU` (avg; falls back to `now` until two samples), `SORT_CPU_LONG`
  (life), `SORT_RAM`; the toolbar button cycles them. **`Row.isSelf`** (reason `self` or
  `privilege`) sinks in both CPU sorts; its cost is the `+N this screen` of the CPU pill. (4)
  `SystemHealth.Load` → `bindLoad`: busy cores (others ≥ 1.5 = warn), most-capped cluster (< 97 %
  of hardware = warn), storage (≥ 90 %), and the compositor row when `surfaceflinger`’s average ≥
  20 % or the live wallpaper’s ≥ 10 %. The wallpaper is `WallpaperManager.getWallpaperInfo()`
  (fallback `dumpsys wallpaper`), cached 60 s; overlays are `dumpsys window windows` blocks with
  `ty=APPLICATION_OVERLAY` and `mHasSurface=true`, read only while the compositor row is shown,
  at most every 30 s (heavy for system_server). Those rows get `Row.note`. (5) `thermalHot()` from
  2 (MODERATE). (6) Observer cost cut: `ACTIVE_TTL_MS` 5 → 15 s, `PSS_TTL_MS` 15 → 30 s. **The
  load average stays out** — it is inflated by Huawei kernel threads in state D (see the health
  header note).
  **+148:** the first reading of +147 said “+0.7 this screen”. `ProcessParser.getRunningProcessList()`
  and `grepOurRootPids()` now run every `ENUM_TTL_MS` (10 s) into `mEnumCache`/`mRootCache`; every
  refresh filters the cache by the stat read (so a killed pid vanishes at once, a new one shows within
  10 s); `mEnumMs = 0` beside each `mObjectsMs = 0` and in `loadFresh()` (refresh button). Overlay
  pills are deduplicated by package (an app can have two rows). `Row.cpuShort` (ranking figure only)
  is shown when a column is under 420 dp (`ProcessMonitorAdapter.narrowColumns`).
  **+149 — the speed caps are standing, not throttling (measured 2026-12-13, 19:0x).** With thermal
  status 0, every sensor cool (CPU 40–50 °C, casing 34 °C) and again with Huawei's **performance mode
  on**, `scaling_max_freq` stayed at 1.40/1.55 GHz (cpu 0–3) and 2.05/2.18 GHz (cpu 4–9); cpu 10–11
  run at 2.30/2.30. So +147's “CPU capped” warning was wrong. `CpuLoad.updateStanding` learns per
  policy the highest cap seen while the thermal status is 0 (`shiroikuma_cpu_limits`, key
  `standing_<policy>_<hwMax>`, in `SettingsBackupManager.EXCLUDED_PREFS`); `Load.speedThrottled()` =
  a cap below it (or, before anything is learned, any cap with status > 0). The thermal status lags:
  it read 1 with every sensor at status 0. The thermal pill's tap runs `CpuLoad.readSensors()`
  (`dumpsys thermalservice`: “Current temperatures from HAL” + `hotThrottlingThresholds`): CPU
  clusters throttle from 55 °C, the casing (`shell_frame`) from 37 °C. `CpuLoad.cores()` is the
  online count of the last sample (the phone parks cores: `top` showed 800 %, not 1200 %).
- **+150 — the header is tiles (白い熊 chose variant 3.2 with the fold, 2026-12-13).**
  `ProcessMonitorActivity.bindHealth` builds `HTile`s (section, icon, bolt, label, value, note,
  state, gauge fraction, click) and `Verdict`s, then draws: the verdict box (3 dp frame in the most
  urgent state's colour, second line = the next verdict), per section a coloured label
  (`ForkPalette.SECTION_FRAME/BASE/FLASH/WORDS`) and rows of `tileView`s (2/3/4 per row at
  screenWidthDp < 470 / < 700 / ≥ 700), then the fold pill. **`mFineOpen`** (session) shows the
  green tiles; folded by default. State colours are roles `ColorPrefs.MONITOR_STATE_OK/WATCH/ACT`
  (green `#4CD07A`, yellow, orange), on the UI page's monitor colour rows. Icons are
  `drawable/ic_mon_*.xml`, white, tinted in code. Thresholds: CPU others ≥ 1.5 act, ≥ 0.8 watch;
  heat status ≥ 3 act, ≥ 1 (or a sensor at/over its first threshold) watch; memory < 10 % act,
  < 20 % watch; storage ≥ 90 act, ≥ 80 watch; refaults ≥ 2000/s act, ≥ 500 watch. The compositor
  verdict is suppressed while charging (自由作業盤's charging animation is expected). The Heat
  tile's sensor comes from `CpuLoad.sensors(thermal)` (30 s while hot, 2 min otherwise) →
  `CpuLoad.hottest` (highest temp ÷ first threshold). `Load.speedThrottled()` is now only "below the
  learned standing limit" — +149's fallback called the standing 1.40 GHz throttled on a fresh
  install. `addForkLine` is gone; the process-start state is a Kernel tile (tap → `showForkPanel`).
- **+151/+152 fixes.** Tiles are WRAP_CONTENT high with every slot present (note " ", an invisible
  gauge gap) — MATCH_PARENT tiles in a wrap_content row measured 0 high (+150 showed labels, no
  tiles). Verdict lines: justification off, BREAK_STRATEGY_SIMPLE. Folded, the non-green tiles flow
  in one run without section labels, each with its section icon in the corner (`sectionMark`);
  the fold switch is `addFinePill` (tile-styled, `ic_mon_check`).
- **+153.** `updateStanding` also keeps `seen_<policy>_<hwMax>` = highest cap at any status;
  `standingKHz` = max(status-0 value, seen), `standingConfirmed` = the status-0 value covers it.
  +152 showed a real 1.88 GHz throttle as "standing limit" because nothing was learned yet on a
  phone warm since install. The CPU-speed tile says "limit · learning" until confirmed. Paging
  shows "…"/measuring until the second sample.
- **+154 — the cap is a 30 s median.** Measured 2026-12-13 (20:08, 0.5 s sampling, 20 s): policy1
  `scaling_max_freq` read 2.05 GHz 70 % of the time, 2.18 GHz (touch boost) 10 %, and 335–778 MHz
  (idle) the rest. Single readings are noise: +153's "highest cap seen" learned the boost and called
  2.05 "throttled". Now `CpuLoad.mCapHistory` keeps every reading of `CAP_WINDOW_MS` per policy,
  `Policy.maxKHz` = median (`instantKHz` = this reading, `capSamples`), `updateStanding` learns
  `cap2_<policy>_<hwMax>` from the median only at status 0 with ≥ 5 readings, `mostThrottled` needs
  `standingConfirmed` and a ratio < `THROTTLE_RATIO` (0.95). Pref key `median_v2` clears the old
  single-reading keys once.
- **+155.** `Load.animCores` = avg cores of `surfaceflinger` + rows of
  `SystemHealth.CHARGING_ANIMATION_PKG` (自由作業盤); `otherPid/Label/Pct` = busiest row apart from
  them. Charging (sticky `ACTION_BATTERY_CHANGED`, `EXTRA_PLUGGED`): the CPU state is judged on
  `othersCores() - animCores`; calm rest → tile yellow, note "mostly the charging animation", no
  verdict; busy rest → verdict names `otherLabel`.
- **+157.** `mCpuBusySince` (activity, elapsed ms): the CPU state ST_ACT is held at ST_WATCH (note
  "busy for N s — watching") until it has been ACT without a break for `CPU_BUSY_LASTING_MS` (30 s);
  any non-ACT reading resets it. Measured 2026-12-13 20:25: system_server 17 % per-thread over 30 s,
  after showing 40–65 % during five installs and a cable plug-in — a burst, not a fault. Huawei
  has binder_calls_stats disabled (empty even with the global setting on).
- **+166 — the list was empty because of one 32-bit field, and the heavy-load watch (白い熊,
  2026-12-27).** (1) **LANDMINE — upstream’s `ProcessEntry` held the page-fault counters as `int`.**
  After 28 days `system_server` had 2,277,440,842 minor faults; `Ps.newProcess` threw
  `IllegalArgumentException: For input string`, the server’s `getRunningProcesses()` failed as a
  whole, `ProcessParser.parse()` swallowed it and the monitor showed “No processes” while its tiles
  (own `/proc/*/stat` read) worked. Now: `majorPageFaults`/`minorPageFaults` are `long` (parcelled
  as long — **both ends are the same APK; a privileged server left running from the build before
  must be restarted**), the tick and start-time fields are read with `getLong`, `Ps.loadProcesses`
  catches per process, and `ProcessParser.getLastError()` → `ProcessMonitorViewModel.getListError()`
  → the empty text reads `monitor_list_failed` with the reason. **An empty list with working tiles
  = look at the `ProcessParser` ERROR lines in logcat** (they survive on EMUI). (2) **The thermal
  status is not “the phone is hot”.** It follows the CPU clusters, which read 81–83 °C in a burst
  and 32–42 °C seconds later while the casing stays at 32 °C (thresholds: clusters 55/65/75/80/85/95,
  casing 37/40/43/46/48/53). The Heat tile and verdict are judged on the **30 s median** of the
  status (`thermalLasting` in the view model → `Load.thermalLasting/thermalSamples`; under five
  readings a raised status is only “watch”) and on the casing sensor (`Load.skin`, type 3: status
  ≥ 3 = act, at its first threshold = watch); a status above the median shows as the note “brief
  peak”. `dumpsys thermalservice` “Cached temperatures” are the values at the last callback, not
  now — read “Current temperatures from HAL” only. (3) **`LoadWatch`** (singleton, ticked every
  15 s by `ForkWatchService.mLoadTick`): one shell `grep '^cpu' /proc/stat` per tick; an episode
  opens at ≥ 3.0 busy cores for 30 s, a CPU sensor ≥ 75 °C, or casing status ≥ 2; inside it `top`
  (two iterations, 3 s; the last block is the measurement) and `top -H`, the app on top, once a
  minute. Diagnostics kind **`load`** (`episode-start`/`sample`/`capture`/`proc`/`thread`/
  `episode-end`, `key=value` — never rename a token). The notification (channel
  `shiroikuma.loadwatch`, high) needs lasting load, two hot readings in a row or the casing, at most
  once per episode and per 15 min; switch `load_warn` (default on) in `shiroikuma_diag`. Nothing
  happens without the background watch. (4) **“Restart the phone soon”**: `FilterPool.maybeWarnRestart`
  after every exact reading under `RESTART_ROOM` (100), once per restart and again after 24 h; with
  the `filterpool` recording off the full count runs once a day while the watch is on (switch
  `restart_warn`, default on). (5) Measured the same evening: the hall sensor’s 1 ms rate is
  harmless (on-change, last event four hours old); the sensor path’s ~25 % of a core was
  自由作業盤’s accelerometer listener at 5 ms (class `jr7`, registered with its standby screen).
- **+173 — the heavy-load notification names the app behind a WebView (白い熊, 2026-12-30).** A
  renderer runs as `com.huawei.webview:sandboxed_process0…` under a throw-away uid (`u0_i9971`), so
  "Huawei WebView 200 %" hid the culprit (記事's background refresh). `LoadWatch.parseOwners` reads the
  owner from `dumpsys activity processes` (60 ms): `ProcessRecord{… <pid>:<name>/u0a366i971}` = app uid
  10366, isolated uid 99971. Read before **and** after `top`, because a renderer lives only seconds
  (that one died 0.5 s after the capture). Shown as "記事 (WebView)" (`load_watch_owned`); `proc` lines
  of the `load` recording carry `owner=<package>` before `name=` when the process works for another
  app. After the fact, `dumpsys activity exit-info <package>` lists a dead renderer with its
  `packageUid`.
- **+174 — LANDMINE: the idle counters of `/proc/stat` restart at every sleep (白い熊, 2026-12-30).**
  At each suspend the kernel (5.10) takes cpu1–cpu11 offline and their idle column begins again at 0
  (measured: cpu11 idle 196 s = exactly the time since the last wake-up, cpu0 19 days). So
  `busy / (busy + idle)` over a sleep reads far too high: 5.94 cores at 23:04 with 0.55 at work, CPU
  30 °C; five screen-off episodes from 12-28 to 12-30 were false. **Busy cores = busy jiffies ÷ time
  awake (`uptimeMillis`)**, `CpuLoad.busyCores`/`parseStat`, used by the monitor and by `LoadWatch.Meter`;
  never bring the idle column back. A sleep of more than 0.5 s between two ticks restarts the 30 s of
  "without a break" (the tick is a `Handler` delay, which stands still in sleep, so samples come
  unevenly). New tokens of the `load` recording: `busyMs`/`awakeMs`/`sleptMs` (since the tick before;
  -1 = unknown) on every line with figures, `listFrom`/`listTo`/`listScreen` on `capture` — the list is measured
  after the tick, so its figures and `screen=` are older. Open: 11 of 235 screen-on captures up to +173
  show many more cores than their processes explain; compare them in recordings from +174 on.
- **+175 — the heavy-load notification: withdrawn, averaged, quiet in the car (白い熊, 2026-12-31).**
  (1) `ForkWatchService` cancels it when `LoadWatch.isOpen()` turns false, when the switch goes off and
  when the service starts or ends; four ticks without a shell also close an episode. (2) The names come
  from `LoadWatch.Window`: `ps -A -o PID,TIME+,ARGS` (40 ms) at every busy tick, the differences between
  consecutive samples added up over ≥ 30 s; `top` runs only for the recording. The load notification
  therefore comes one tick (15 s) later than before. New recording lines `notify` (`why= car= avgCores=
  avgS=`) and `avg pct= name=`. (3) In the car (`isCarSession`, plus 2 min after it was last seen) it
  needs `CAR_BUSY_CORES` 6.0 on average, or casing status ≥ 2; hot CPU clusters alone do not count.
  **The only sure sign of a car session is 地図's `NavigationCarAppService` in the foreground** — it
  started and stopped to the second with the session. `UiModeManager`'s car mode stays off under 白い熊 車,
  the `androidx.car.app.connection` provider is Android Auto's, and 地図's `CarAppService` virtual
  displays outlive the drive. Measured on four drives: 地図 1.0–1.45 cores, the music app 0.5–0.95,
  about 4 in all, single ticks up to 6.6. If 地図 renames that service, the car rule silently stops.
