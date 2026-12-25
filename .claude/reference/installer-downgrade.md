# Installer: downgrades, system-flagged apps, signature spoofing, and the Android Auto test bench

What the platform on the Mate XT (EMUI, Android 12 base, `SDK_INT` 31) does with a downgrade, measured on
2026-11-30 on the Master and on a second Mate XT, and what the installer does
about it since +140.

## Downgrade rules, as measured

| Case | Result |
|---|---|
| **Ordinary release app, shell uid, downgrade flags** | **Works, in place, data kept.** Firefox 160.0.1 → 159.0 with `pm install -r -d`: Success, `firstInstallTime` unchanged, the app's settings survived. Same uid and flags as `PackageInstallerCompat.getInstallFlags` (`INSTALL_REQUEST_DOWNGRADE \| INSTALL_ALLOW_DOWNGRADE_API29`), so the installer dialog's "Downgrade" and `RestoreOp` do this too (a Restore rolled 白い熊 暗記 back this way on 2026-09-27). The claim "shell may downgrade debuggable apps only" is true for newer Android, **not for this phone**. |
| Ordinary app, no `-d` | `INSTALL_FAILED_VERSION_DOWNGRADE`. |
| **App flagged `SYSTEM`** (Android Auto, `com.google.android.projection.gearhead`) | **Refused whatever the flags**: `INSTALL_FAILED_VERSION_DOWNGRADE: Package Verification Result`. A system app may not go below its preinstalled version; with no hidden preinstalled copy underneath, the installed version itself is that floor. Reproduced on both phones. |
| Keep-data uninstall (`pm uninstall -k`) then older version | **Does not help.** The kept package record keeps the `versionCode`; an ordinary app still needs `-d` afterwards (and with `-d` did not need the uninstall in the first place), a system-flagged one is refused again. |
| Full uninstall, clean install of the older version | Works for both. Data is lost (for Android Auto: the car has to be paired again). |

- **Huawei gives the marks by package name.** Android Auto carries `SYSTEM`, `PRIVILEGED` and
  `hwflags=[PARSE_IS_REMOVABLE_PREINSTALLED_APK]` although its code is in `/data/app`, and gets all three back
  after a complete uninstall and clean install. The shell cannot change them (no root on the phone).
- **`pm uninstall -k` leaves a half-removed state**: gone from `pm list packages`, present in
  `pm list packages -u`, record with version and data directory kept. A store that queries with
  `MATCH_UNINSTALLED_PACKAGES` shows it as installed (白い熊 店 offered "Uninstall" and no "Install").
- Our uninstall asks for `DELETE_SYSTEM_APP` when the app is system-flagged and one user is targeted
  (`getDeleteFlags`), which at most marks it uninstalled for that user — the record and its version stay.

## What the installer does (+140)

- `PackageInstallerService.isDowngradeRefused(status, statusMessage)` — the session reports a refused downgrade
  as `STATUS_FAILURE_INVALID`, the status of a broken APK; only the raw message tells them apart. The headline is
  then `installer_error_downgrade_refused` in the dialog, the notification and app details, no longer
  "Invalid APK files selected".
- `PackageInstallerActivity.getSystemDowngradeFloor` — before a downgrade of a system-flagged, non-debuggable app
  below its floor (the factory copy via `MATCH_FACTORY_ONLY` when it is an updated system app, else the installed
  version) the dialog warns (`installer_system_downgrade_warning`) and offers "Try anyway". It was written as a
  warning because the rule was then untested; two devices have confirmed it since.
- **Not done:** `RestoreOp` installs over the top and only logs the downgrade (`reportVersionChange`); it shows
  no such warning beforehand. Without root a backup holds no internal app data, so a restore after a full
  uninstall does not bring Android Auto's pairing back.

## Signature spoofing: the platform's certificate is not always the real one (+165)

- **Symptom** (白い熊, 2026-12-25, +164): microG 0.3.18 "-hw" → 0.3.19 "-hw" (`com.google.android.gms`,
  `com.android.vending`) raised the "different signature" dialog, whose "Yes" uninstalls the app
  with its data. The certificates were identical (SHA-256 `9bd06727…d14165`, O=NOGAPPS Project).
- **Cause.** microG "-hw" declares a service for the action `com.huawei.signature.diff`
  (`com.huawei.signature.diff.SignatureService`, in gms and vending — `cmd package query-services
  -a com.huawei.signature.diff` lists both). EMUI asks it per caller (`querySignature(packageName,
  suggested)`) whether to answer `getPackageInfo` with Google's certificate. **Measured:** the
  shell uid gets the real certificate under both `GET_SIGNATURES` and `GET_SIGNING_CERTIFICATES`.
  **Inferred, not observed:** our own uid gets Google's. The installer asked through
  `application.getPackageManager()`.
- **Fix, all in `PackageUtils`:**
  - `maySpoofSignature(PackageInfo)` — the package answers the Huawei action (one
    `queryIntentServices`, cached 30 s, with the rule-5 flags), or requests
    `android.permission.FAKE_PACKAGE_SIGNATURE`, or carries `fake-signature` meta-data (the
    microG patch on other ROMs; the last two only when the given `PackageInfo` carries them).
  - `getInstalledFileSignerInfo(PackageInfo)` — apksig over `applicationInfo.sourceDir`, cached
    per path + length + modification time. It verifies the whole file (seconds for the 95 MB of
    microG): **worker thread only**. `null` when there is no readable file or no signer; the
    caller keeps the platform's answer.
  - `getSignerInfo(info, false)` returns the file's signer for a spoofer, so every reader (details,
    `SignatureOption`, `ListExporter`, `ApkWhatsNewFinder`, `SsaidSettings`, `BackupOp`/`RestoreOp`
    checksums, `App.fromPackageInfo`) sees the real one under any uid or mode.
  - `isSignatureDifferent` never answers "different" on the platform's word: it asks the file
    first, whatever `maySpoofSignature` says. Lineage is kept — `SignerInfo(ApkVerifier.Result)`
    reads the rotation block. `VtSisterFile.isSister` goes through it too.
- `AppDb.updateApplications` fetches the file signer of spoofers **before** `sLock`, because
  `App.fromPackageInfo` (issuer, algorithm) asks for it inside the lock (rule 4).
- **Not touched:** `AutomationCallers` (`hasSigningCertificate` on a sister app's pin — a sister
  app does not spoof). A hidden (frozen) spoofer is still found by the service query only because
  of `MATCH_UNINSTALLED_PACKAGES`; if it is not, the `isSignatureDifferent` re-check still holds.
- **Not yet seen on the phone when written:** the 0.3.19 "-hw" APKs opened over 0.3.18 with +165.

## Android Auto 18.2: the blue frame, and the test bench

- **Symptom** (白い熊's car, 2026-11-30): after the update from 18.1 to 18.2 the whole interface sat in a floating
  rounded card on a blue background. Not a fault of the build: 18.2 paints its wallpaper into the area a car
  reserves with **content insets**; 18.1 left that area black.
- **Reproduced on the PC** with Google's Desktop Head Unit and a configuration that reports insets
  (`contentinsets = 30,30,30,30`, `stablecontentinsets = 30,30,30,30`). Without insets 18.2 shows the old look.
  The 30 px are a guess; the car's real values are unknown and larger.
- **Fix found on the second phone:** Android Auto's own setting "Use phone's wallpaper" (its Settings, on the car
  screen) turns the frame black — also with the Matrix live wallpaper set. On this phone the toggle fell back to
  off silently, because the wallpaper read is checked against the app-op `READ_MEDIA_IMAGES`, whose uid mode was
  `ignore`: 18.2 holds all-files access but no longer requests the old storage permission, and the Android 12
  base does not accept all-files access for the wallpaper. Lifted with
  `appops set --uid com.google.android.projection.gearhead READ_MEDIA_IMAGES allow`.
  The setting survived a restart of the phone and a reinstall of 18.2 over itself. **Not yet tried:** the Master,
  the real car, an update to a different version.
- **The fix as a pill (+141):** `details/info/KnownFixes.java` is a table of one-tap fixes for a named app
  (package, op name, wanted mode, label, description, icon); Android Auto's `READ_MEDIA_IMAGES` → allow is its
  first entry. `AppInfoFragment.getHorizontalActions` adds a pill per entry for that package only, and only while
  `SelfPermissions.canModifyAppOpMode()`: dim gold (`ActionItem.setDim`) while the op does not answer with the
  wanted mode, bright once it does. Tap = `setModeBothLevels`, re-read, toast with what landed,
  `AppDetailsViewModel.notifyStateChangedElsewhere()` so the App ops / 盗み見 tabs reload; long press = what it is
  for. Nothing re-applies it by itself after an update. Not yet seen running on a phone when it was pushed.
- **The bench:** `~/android-sdk/extras/google/auto-2.1/` (head unit 2.1, December 2022, the newest Google ships;
  the 2.0 install beside it in `auto/` is untouched and knows the same settings). Start with
  `DHU_SERIAL=<serial> ./dhu.sh -c config/car-insets.ini` after "Start head unit server" in Android Auto's
  developer settings on the phone. The head unit exits when its console input closes, so a script must keep stdin
  open (a FIFO also lets it be sent `screenshot <file>` and `quit`). A reconnect straight after a session ended is
  sometimes dropped once ("Failed to read from transport"); try again.
- A Samsung is no test device for this: it has Google's wallpaper and colour machinery, and none of the Huawei
  marks. The second Mate XT is.
