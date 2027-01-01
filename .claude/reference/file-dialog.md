# The file dialog (`filedialog/`)

白い熊’s one dialog for every save, open and choice of a directory (2026-12-31). The form — measures,
words, order of the parts — is the black-yellow skill, section “File dialog — one for every disk
operation”. **No measure is made larger without asking 白い熊.** A change of the form is made there first.

| Class | What it is |
|---|---|
| `FileDialog` | The only way in: contracts `Save`, `Open`, `OpenSeveral`, `Directory`, `DirectoryPath`. Shaped like AndroidX’s, so a place changes its contract and nothing else. Without all-files access the same contract asks Android’s picker. |
| `FileDialogActivity` | The dialog. A see-through activity, so that the answer reaches a caller that was rebuilt by a fold. `fit()` decides what steps aside in little room. |
| `FileDialogAdapter` | The list in five looks, `Lines` (thin lines), `Grip` (scroll grip). |
| `FileSearch` | Walks the tree once, filters in memory. Links are listed, not followed. |
| `TagNames` | The rules of names and searches: **a port of 書類管理’s `skui/SkTagNames.kt`**; never change them here alone. Tests: `TagNamesTest`. |
| `FileDialogStyle` | The colour roles (`fd_*`), shown in the UI page’s section “File dialog”. |
| `FileDialogPrefs` | `shiroikuma_file_dialog` (order, looks, hidden, tag list; travels as Appearance) and `shiroikuma_file_dialog_used` (directories used last; device-local, in `EXCLUDED_PREFS`). |

## Rules

- **A new place that saves, opens or chooses a directory uses one of the contracts**, with a purpose
  line of its own (`fd_for_*`, English and Japanese).
- **The answer is a `file:` address** (a `content:` one only from the picker). `Paths.get(uri)` and
  `ContentResolver.open*Stream` read both. `DocumentFile.fromTreeUri` does **not** read `file:` — use
  `FileDialog.createIn`. `getContentResolver().getType` is null for `file:`.
- The launcher belongs to a fragment or an activity field, never to a plain dialog: the settings
  Export/Import panel gets its launchers from `FontsPreferences`.
- The filters are `FilterHead` with the screen key `file_dialog`, `setCountInRow()` (no field of its own)
  and `FilterModel.stateLabel` (“Kind” in the place of “State”).

- **“All files access” is asked for at the start** (`utils/StoragePermission.askAtStart`, 白い熊, 2026-12-31): in
  `SplashActivity.handOff`, after sign-in and every other request; in `FmActivity` for the icon “Files”; in
  `MainActivity` only when the process never passed the splash screen (recent apps). Never from a share or an
  open request. `mStorageAnswered` keeps one start to one question when the phone is folded meanwhile.

## Two places stay with Android’s picker

`FmActivity` (“add location”) and `BackupRestorePreferences.mSafSelectBackupVolume` (“add backup volume”)
ask for access to *other document providers* (a cloud, a network share). Our dialog shows paths only and
cannot grant that.
