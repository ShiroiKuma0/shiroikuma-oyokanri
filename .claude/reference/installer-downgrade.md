# Installer: downgrades, system-flagged apps, and the Android Auto test bench

What the platform on the Mate XT (EMUI, Android 12 base, `SDK_INT` 31) does with a downgrade, measured on
2026-11-30 on the Master and on a second Mate XT (serial `4DB0225415000340`), and what the installer does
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
