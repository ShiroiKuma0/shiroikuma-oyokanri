# VirusTotal scan-and-report (`scanner/vt/`) — the APK-vetting chain (白い熊, +080, 2026-11-14)

> Moved verbatim out of `CLAUDE.md` (2026-11-15) to keep that file under the size limit. `CLAUDE.md` holds the index; add new knowledge about this area **here**, not there.


This app is the **scan and report home** of a three-app chain: tap an APK in 白い熊 書類管理
(`shiroikuma.shoruikanri`) → full VirusTotal scan here → report with a verdict → **Install** pill
hands the file to 白い熊 汎用設置 (`shiroikuma.universalinstaller`). Built from
`~/.claude/plans/apk-vetting-oyokanri.md` (master `nifty-herding-valley.md`). The other two apps are
built by their own chats; **the shared contract names are identical across all three and must never
be renamed on one side** — they live in `scanner/vt/VtContract.java`.

- **The contract.** Scan request → this app's `VtReportActivity` (new, **exported**, always-enabled —
  a separate component from `VtHistoryActivity`, which `FeatureController` toggles, so a scan request
  works whatever the feature switches say): action `shiroikuma.oyokanri.action.VT_SCAN`, a
  `content://` data URI (MIME + `FLAG_GRANT_READ_URI_PERMISSION`), extra `shiroikuma.extra.REAL_PATH`
  (absolute path when known — preferred over the URI, all three apps hold all-files access). Install
  hand-off → `shiroikuma.universalinstaller` / `…presentation.install.DialogInstallActivity`,
  `ACTION_VIEW`, our own `FmProvider` content URI over the real path, extras `REAL_PATH`,
  `shiroikuma.extra.VT_REVIEWED` (true) and `shiroikuma.extra.VT_SHA256` (lowercase hex). The extra
  names carry the family's `shiroikuma.extra.*` namespace, **not** this app's applicationId, because
  they travel between apps.
- **LANDMINE — the Install hand-off is identity-sensitive (installer chat, 2026-11-14).** On the
  phone (API 31) the installer trusts only the system-recorded caller: `Activity.getReferrer()` below
  API 34. So `VtReportActivity.installFile(...)` MUST be a plain `startActivity` from the Activity
  (not a chooser, PendingIntent or trampoline) and MUST NOT set `EXTRA_REFERRER`/`EXTRA_REFERRER_NAME`
  (those override the system value and the reviewed hand-off is then ignored). It resolves the
  installer by explicit component and **falls back to this app's own `PackageInstallerActivity`** when
  it does not resolve.
- **The store is a real store now, not a scratch cache.** `VtScanRepository.MAX_FILES` is 5 000 (was
  100). Files are keyed by SHA-256; the raw report JSON is kept per file (`vt_file.latest_report_json`)
  and per attempt. The whole existing pipeline (client `VirusTotal`, foreground `VtScanService`, Room
  `vt_file`/`vt_file_source`/`vt_scan_attempt`, `VtHistoryActivity`) is upstream 4.1.1 code the fork
  extended; the report destination is now `VtReportActivity` (it **replaced `VirusTotalDialog`** from
  the scanner card, the history rows and the scan notification, merging the duplicated
  `ScannerFragment.publishVirusTotalReport` + `VtHistoryActivity.displayReport`).
- **The verdict is `VtVerdict.java` — all thresholds in one place, computed from the stored JSON** so
  a file can be re-judged without a rescan (白い熊 tunes it on real files). One vote per engine family
  (Avast+AVG, BitDefender+licensees, McAfee+Skyhigh, K7+K7GW); each label is noise (riskware/patcher/
  PUA/adware/generic) or severe (banker/spy/stealer/RAT/ransom/SMS/dropper/named family); reads
  `popular_threat_classification` + `sandbox_verdicts`. Levels NOT_ANALYSED/INCOMPLETE/CLEAN(_
  PROVISIONAL)/RISKWARE/SUSPICIOUS/MALICIOUS. **A crack's riskware-only labels are RISKWARE, never
  Malicious**; a report with zero engine results is NOT_ANALYSED, never Clean. Never rely on
  `VtAvEngineStats.getTotal()`/`getDetected()` (they omit timeouts and count malicious only).
- **Reliable big uploads (`VirusTotal.uploadAnyFile`).** `setFixedLengthStreamingMode(total)` so a
  300–650 MB body is streamed, not buffered; a counting copy feeds `UploadProgressListener` (the live
  % is published per attempt via `VtScanService.getUploadPercent`, which the report screen reads — the
  DB only carries the coarse status); connect/read timeouts on every connection; plain
  `filename="…"` (never RFC 5987 `filename*`, which VirusTotal rejects) and **no**
  `Content-Transfer-Encoding: chunked` part header. Upload is from the original path when readable
  (`resolveSource`/`observeUri` only stage a `content://` whose grant may lapse), and the file is
  hashed once.
- **Attempts park rather than fail (`VtScanService`).** Statuses `pending_key` (no/invalid key — item
  10) and the `next_attempt_at` back-off (quota — item 2) are in the active set, so the service's
  dispatcher skips them until runnable and re-dispatches via `mScheduler`. A **minute** quota
  (≤ 5 min) keeps the service alive; a **daily** quota (parsed from the message → next UTC midnight)
  parks and lets the service stop, resuming on the next start. A 401 parks `pending_key` (a
  notification/the report screen reopens the key dialog; `resumeKeyParkedAttempts` + a key save resume
  it). Quota is never reported as a bad key. Over 650 MB → `TooLarge` fail (local analysis only, no
  upload — item 9).
- **The key (`VtApiKeyStore` + `VtApiKeyDialog`).** Stored **encrypted** with an Android Keystore
  AES/GCM key (`enc:v1:iv:ct`); `Prefs.VirusTotal.getApiKey()` decrypts and migrates a legacy plain
  value in place; Settings shows it **masked to the last four**. `VtApiKeyDialog.prompt(...)` is the
  shared "ask before the scan" dialog (field, Get-a-key link, validate with one cheap authenticated
  call `VirusTotal.checkApiKey()`); a save **enables the feature switches the check requires**
  (`FEAT_INTERNET`, `FEAT_VIRUS_TOTAL`) and resumes the parked scan, so the same file continues with
  nothing re-tapped.
- **Bundles (`VtBundle`).** A `.apks`/`.xapk`/`.apkm` is unpacked locally; each code-bearing APK
  (base, ABI split, feature splits — language/density splits skipped) is observed by its own hash
  (`vt_file.bundle_of` = the container's SHA-256) and scanned; the container (`vt_file.is_bundle`) is
  never uploaded and the report shows the parts with the worst part's verdict on top. OBB code
  (`.dex`/`.so`/`.apk`/`.jar`) is listed locally only.
- **The report is a framed DIALOG, and it must name every outcome (白い熊, +081).** `VtReportActivity`
  runs under `AppTheme.YellowOnBlack.Floating` (translucent + dimmed; set in the manifest AND in
  `AppearanceUtils`, which overrides the manifest theme) and draws one almost page-big panel with a
  rounded frame in the fork's ink. **LANDMINE — `ColorCodes.getListItemDefaultIndicatorColor` is a
  SURFACE colour**, near-black on this page: used as the "muted" ink it drew the *Report unavailable*
  card, every muted line and the Cancel pill invisibly, which is why a failed scan showed a blank
  gap and nothing else. The quiet ink is `ColorPrefs.SETTINGS_DESCRIPTION`. A scan that ended with
  no report shows the **last attempt's own error** (`VtScanRepository.getLatestAttempt`) with Retry;
  a parked attempt shows *why* (`setNextAttemptAt(id, at, reason)` stores the reason in
  `error_message` under `CODE_WAITING`, cleared by `setAttemptStatus`). The view model polls every
  second, so `render` rebuilds only when `signatureOf(state)` moves and otherwise touches just the
  live widgets (`updateLive`) — or the `VtGaugeView` ring restarts its sweep every second.
  **Two service faults fixed with it:** a lookup that found the file *known but not yet analysed*
  (HTTP 200, `last_analysis_date` 0 — the state after an upload whose polling timed out) fell
  through to `error(response)` with no error, i.e. "VirusTotal request failed."; it now waits for
  the report. And the analysis poll gave up after 10 min, which a large APK routinely exceeds —
  `MAX_ANALYSIS_POLLS` is 60 (30 min). *Open on VirusTotal* is a footnote of the details card and
  exists only once a report does.
- **The install happens HERE; the hand-off to the universal installer is retired (白い熊, +083).**
  The report dialog's foot holds every decision (`setActions`: the state's actions in one row, main
  action last, a full-width Cancel beneath — no ✕, no second pop-up for the upload question), an
  app card on top shows icon · label · package · installed → new version and which of new install /
  update / same version / downgrade it is (`VtReportViewModel.AppFacts`), and the install button
  (labelled Install/Update/Reinstall/Downgrade) calls `VtReportActivity.installFile(…, confirmed)` →
  `PackageInstallerActivity.getConfirmedInstance`, which skips the what's-new and confirmation
  steps but still asks about splits, an uninstall-first downgrade and a signature mismatch. **The
  version code alone never says "same version" (+142):** equal codes with *different version names*
  are `AppFacts.KIND_OTHER_BUILD` — an orange "Different build — same version code" pill, "↓" not
  "=", a dim note that Android cannot tell the two apart, and the button reads Update. 火狐
  161.0+011 and 161.0.1+001 shipped with one code (2016200514) and the card called the newer build
  "already installed". Green `KIND_SAME` needs code **and** name equal. **The
  "confirmed" mark is an in-process static (`sConfirmedUri`), never an intent extra** — the installer
  activity is exported, and an extra would let any app start an install with the confirmation off.
  Installing here is also what makes the per-app install source (+055) apply. The Package installer
  feature is switched back on once by `FeatureController.migrateInstallerBackOn` (run before
  `reassertDisabledComponents`, guarded in the device-local `shiroikuma_migration` prefs). The
  `INSTALL_CONFIRMED` extra added in +082 and honoured by universal installer 1.18.0+004 is no
  longer sent by anything here; the contract names stay reserved.
- **DB — `M_12_13` (version 13).** Adds `vt_scan_attempt.next_attempt_at`, `vt_file.auto_refresh_at`
  (the one-shot post-upload refresh ~4 days on — item 7), `vt_file.is_bundle`, `vt_file.bundle_of`.
  Follows the fork rule: **never renumber a live migration**, and each `@ColumnInfo(defaultValue)` must
  match the `ALTER … DEFAULT` exactly or Room refuses to open the DB at start (see the battery
  `M_8_9` note). Settings (upload-automatically default **on** = prompt-before-upload default off;
  Wi-Fi-only; rescan-age days) are on the 白い熊 応用管理 UI page.

- **+111 — a confirmed install sometimes ended in a notification instead of the dialog (白い熊, 2026-11-17).**
  `PackageInstallerActivity.launchInstallerService` treated `mService == null` as “install in the background”:
  it dropped the listener and closed the window, so `PackageInstallerService.finishInstallation` found no
  listener and posted “… installed”. The connection from `bindService` in `onCreate` is asynchronous; with the
  +083 confirmed path nothing stands between opening and installing, so on a busy phone the install could be
  submitted first. Now that case sets `mAwaitingService`, shows the progress and lets `onServiceConnected`
  attach the listener — **without asking `hasOperation()`**, because the operation may not have reached the
  service's `onStartCommand` yet and would be reported as aborted. Diagnosed from the code, not reproduced.
- **+113 — the “Set up VirusTotal” state has the install button too (白い熊, 2026-11-17).** With no API key the
  dialog offered only Set up / Cancel, so a phone without a key (the rooted Samsung) could not install from the
  vetting dialog at all. `STATUS_PENDING_KEY` now passes `install` to `setActions` like the consent state does.
- **+114 — the install button is always the last (right, main) action (白い熊, 2026-11-17).** In the no-key,
  upload-question and not-scanned/failed/cancelled states it was first and the scan action was the main one;
  under a report it was already last. `setActions` makes the last action the thick one, so install is now the
  main action in every state that has it.
- **+115 — “Waiting for upload consent” notifications stayed after the install (白い熊, 2026-11-17).**
  `ScanProgress` is a **sub**-handler of `NotificationProgressHandler`; its `onDetach(null)` removes
  nothing — only `onResult(…)` cancels the progress entry. A scan that ended without a result
  (`parked(…)`: consent, quota, Wi-Fi) therefore left its ongoing entry behind for good. `detach()`
  now calls `onResult(null)` first. A consent park goes through `needsConsent()`: nothing while the
  report dialog or the history is visible, else one auto-cancel notice that opens the dialog. And the
  install button in the consent state calls `rejectUpload` first — installing without uploading is
  the answer “no”; before, the attempt stayed `pending_consent` for ever.
- **+116 — a plain APK open goes through the report dialog too (白い熊, 2026-11-17).** The dialog
  depended on the sender knowing `ACTION_VT_SCAN`: an old 書類管理 (1.7.4+24, on a second phone) sent
  `ACTION_VIEW` straight to `PackageInstallerActivity` and got the bare installer.
  `PackageInstallerActivity.handOverToVetting` now forwards an external `VIEW`/`INSTALL_PACKAGE` to
  `VtReportActivity` as a scan request and finishes. **Only with a real readable path** (the
  `REAL_PATH` extra, a `file://` URI, or `readlink /proc/self/fd/N` of the opened content URI) —
  without one the dialog has no install button, so the installer is shown as before. **Never
  redirected:** the confirmed mark (`sConfirmedUri`) and every in-app launch (those carry no action),
  which is what keeps the dialog's own install from looping. A later intent to the already running
  singleInstance installer (`onNewIntent`, the queue) is not redirected either.
- **+117 — a cancelled scan kept a notification and looked alive (白い熊, 2026-11-18).** Three causes.
  (1) `ScanProgress.cancelled()` posted a **result** entry — file name, “Cancel scan”, with a Cancel
  scan button, not auto-cancel — whenever no VirusTotal screen was visible, which is exactly the case
  after cancel → install; it now posts nothing. (2) The progress entry was withdrawn only when the
  scan thread returned, and a thread inside an `HttpURLConnection` call does not notice an interrupt:
  `VtScanService.cancelAttempt` now withdraws it at once through `mProgressByAttempt`, and
  `update/complete/failed` are no-ops after that. (3) A report arriving after the cancel overwrote
  `STATUS_CANCELLED` with completed and announced a result: `completeAttempt`/`failAttempt` leave a
  cancelled attempt alone and `execute` re-reads the status before completing. **+118:** the service's own
  foreground entry (“VirusTotal — running”) goes with the cancel as well — `stopForeground(REMOVE)` when
  every running scan is in `mCancelledIds`; the service lives on without an entry until the thread
  returns, and `mForeground` makes the next `ACTION_RUN` or dispatched scan call `startForeground` again.
- **+119 — the cancelled state (白い熊, 2026-11-19).** No cross: `addStateHero` has an overload with a
  ring colour and an icon; “Scan cancelled” draws a blue ring (`CANCELLED_RING`, `#2979FF` — the update
  pill's `#0D47A1` ink is too dark on black) around the app's icon from `state.app.icon`, and falls
  back to the cross only when the file has no readable icon. Frame and headline keep the dim colour.
- **+123 — four network switches (白い熊, 2026-11-21), on the UI screen's VirusTotal section.** *Look up on
  VirusTotal* (on), *Look up while roaming* (off), *Upload to VirusTotal* (on), *Upload while roaming* (off);
  `Prefs.VirusTotal.lookupEnabled/lookupWhileRoaming/uploadEnabled/uploadWhileRoaming`. In `VtScanService`:
  `requireLookupAllowed()` guards the hash look-up and a rescan request; `uploadAndPoll` guards every upload, an
  approved one too. **Off** ends the attempt as failed with `CODE_SWITCHED_OFF` — which `VtReportActivity` shows
  as the quiet *Not checked* state with its reason, never the red "!" — and Install stays offered. **Roaming**
  parks through `VtDeferException` (which now carries its own words, Wi-Fi or roaming) and retries like the Wi-Fi
  wait. Look-up off + upload on: an unknown-status file goes straight to the upload path (asking first when
  uploads are not automatic). Polling for the result of an upload already made is not gated. `isRoaming()` asks
  the active network for `NOT_ROAMING`; behind a VPN it asks the mobile networks directly (roaming when one is
  and no Wi-Fi is up); unknown reads as not roaming.
- **+125 — every upload over 32 MB failed with a bare HTTP 405 (白い熊, 2026-11-23).** `VirusTotal.uploadLargeFile`
  asked for the one-time upload URL with **POST**; `/files/upload_url` is a **GET** endpoint and answers a POST
  with 405 and no JSON body — hence the report's “null: VtError{httpErrorCode=405, code='null', message='null'}”.
  Files up to 32 MB go straight to `POST /files` and never met it. The POST of the file itself to the returned
  URL was always right.
- **+135 — a fresh install could not vet or install anything (白い熊, 2026-11-29, Galaxy Z Fold6).** Nothing under
  `scanner/vt/` asked for the all-files access; the contract merely assumed it. Without it the dialog stayed an
  empty frame with the toast “Could not open file for reading: file:///storage/emulated/0/tmp/….apk” (thrown by
  `PathImpl.openInputStream`). `VtReportActivity.startWithStorageAccess` now runs the request through
  `StoragePermission` (a **field**, the launcher must be registered before start) before `mViewModel.start`, in
  `onAuthenticated` and `onNewIntent`; refused → toast `vt_storage_access_needed` and `finish()`. Gated only for
  a request that names a path (`REAL_PATH` extra or a `file://` data URI) — a stored report (file id, attempt
  id, hash) and a bare `content://` grant need no access and are not held up.
- **+136 — “Don't show again” on the key dialog (白い熊, 2026-11-29).** On a phone that is meant to stay without
  a key the dialog opened over every vetting screen. `VtApiKeyDialog.promptUnasked` is the prompt a screen opens
  **by itself** (`VtReportActivity.maybeShowKeyDialog`): it shows the builder's checkbox, Cancel with it ticked
  sets `Prefs.VirusTotal.keyPromptSuppressed` (`PREF_VIRUS_TOTAL_KEY_PROMPT_SUPPRESSED_BOOL`), and from then on
  it returns without showing. **A prompt the user asks for always opens** — the *Set up VirusTotal* pill, the
  history's retry and Settings go through `prompt(...)`, which has no box and ignores the flag — and saving a key
  clears the flag. The scan attempt still parks `pending_key`; only the pop-up is silenced.
- **Sister apps stay off VirusTotal by default (白い熊, 2026-12-22).** Two more switches in the UI
  screen's VirusTotal section, both **off**: *Look up sister apps* and *Upload sister apps*
  (`Prefs.VirusTotal.sisterLookupEnabled/sisterUploadEnabled`). They **narrow** the general ones:
  `VtScanService.lookupOn(file)`/`uploadOn(file)` = general switch AND (twin on OR not a sister
  app) — every gate of +123 goes through these two, never `Prefs` directly. Held back by a twin,
  the attempt ends `CODE_SWITCHED_OFF` with `vt_sister_switched_off`/`vt_sister_not_known_upload_off`
  (the quiet *Not checked* state; Install stays). **What a sister app is: `VtSisterFile.isSister`** —
  the archive's package is in `AppDataContract.everSisterPackages`, or the archive's own manifest
  declares the contract (the not-yet-installed case). **LANDMINE — the exemption must not become a
  way round the check:** name and meta-data can be claimed by anybody, so when the package is
  installed the file must carry the installed app's signing certificate
  (`PackageUtils.isSignatureDifferent`), else it is a stranger and is checked; anything unreadable
  (a `content://` source, a parse failure) reads as not-a-sister. A file whose package is **not
  installed** has nothing to be held against and is believed. The answer is cached per file id for
  the life of the service (`mSisterByFile`), and the file is opened only while a twin is off.
- **+161 — the switches are asked BEFORE an attempt is queued, and a sister app is a good state
  (白い熊, 2026-12-22).** The service reached its switched-off verdict only after it had started and
  `VtSisterFile.isSister` had opened the archive — about a second in which the report dialog drew
  “Queued — Starting…” with the whole ladder for a scan that was never going to run.
  `VtScanService.heldBack(context, source, rescan)` (static) gives the same verdict up front;
  `VtReportViewModel.mayRun(attempt)` — used by `beginScan`, `rescan` and `rescanBundle` — ends a
  held-back attempt itself (`failAttempt` + `markAttemptRead`) and does **not** start the service,
  so the dialog opens on the final state. The service keeps its own gates (history retries,
  `VtBundle.scan`, the scanner card still go through it) — **the two must agree; change them
  together.** New error code **`CODE_SISTER_APP` (“SisterApp”)** for “held back because it is a
  sister app” (look-up general on, twin off, sister); `CODE_SWITCHED_OFF` stays for the general
  switches and for the upload-only case (`vt_sister_not_known_upload_off`). `VtReportActivity`
  shows `CODE_SISTER_APP` as a green ✓ hero, “No virus scan needed” (`vt_state_sister` +
  `vt_state_sister_hint`, not the stored message) with **no Retry** (it would end in the same
  state; reopening the file makes a fresh attempt after a switch change). `appendAttempt` puts the
  error code into the render signature.
- **+162 — a sister app without the data contract counts too (白い熊, 2026-12-23).** 白い熊 文字
  0.1.1+000 was looked up and offered for upload: it declares no `shiroikuma.automation.*`
  meta-data, which was the only thing `VtSisterFile.isSister` went by. A package named
  `shiroikuma.*` now counts as well, **only when it is installed and the certificate matches** —
  a first install of a contract-less sister app is still checked, because the name alone can be
  claimed by anybody and the sister apps have separate signing keys (no common certificate to
  hold it against). `AppDataContract.everSisterPackages` is unchanged: it answers for backups
  and the Sister apps lens, where the contract is the right question.
- **+163 — the report dialog stood empty right after an app start (白い熊, 2026-12-23).** Since +161
  `mayRun` asks `VtSisterFile.isSister` BEFORE the first state is published, and for an archive
  without contract meta-data that called `AppDataContract.everSisterPackages` →
  `AppDb.getAllBackups()` → `sLock`, which the first-load `updateApplications` holds while it
  measures every app. Seen 20 s after +162 was installed (an update restarts the app, so vetting
  the next APK straight away always meets it). `isSister` now asks the package manager about the
  one package and, only when it is not installed, `getAllBackupsNoLock(pkg)`. **Nothing on the
  path to the dialog's first state may take `sLock`.** Diagnosed from the code, not from a trace.
- **+164 — the dialog says “Reading the file…” before it hashes (白い熊, 2026-12-23).** A 210 MB APK
  (白い熊 走査) stood as an empty frame for about five seconds: `resolve()` published nothing until
  `observePath` had hashed the file (five digests, three of them stored), `isSister` had read the
  signing certificates (the platform verifies the signature — a second pass over the file) and
  `resolveSourceFacts` had parsed the archive again. Now: `beginScan` calls `publishReading`
  first (a `State` with `reading = true` and a stand-in `VtFile` that has **no id and no hash** —
  anything that renders a state must return early on `reading`), then parses the archive ONCE
  through `VtSisterFile.archiveOf` (a one-entry cache keyed by path, length and modification
  time; signing certificates only when `VtScanService.sisterCheckWanted`) and republishes with
  the app card; `observePath` computes MD5, SHA-1 and SHA-256 only
  (`DigestUtils.getDigests(path, algorithms…)`). A failure while reading is shown in the dialog
  (`State.readError`) instead of a toast over an empty frame. Diagnosed from the code; the
  timings were not measured on the phone.
