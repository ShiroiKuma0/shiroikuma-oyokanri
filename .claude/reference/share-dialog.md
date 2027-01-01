# The share dialog (`share/`)

白い熊’s own share dialog (2026-12-31) in the place of the system’s sheet. Form and measures: the
black-yellow skill, section “Share dialog”; reference code: 記事, `sk/SkShare.java`.

- **A new place that shares calls `ShareActivity.show(context, send)`** with a bare `ACTION_SEND` or
  `ACTION_SEND_MULTIPLE`, never wrapped by `Intent.createChooser`. A notification takes
  `ShareActivity.intent(...)` for its `PendingIntent` (the crash report does).
- It is a see-through activity, so that notifications and contexts without an activity can open it. It takes
  configuration changes itself and lays the list anew, but not while the editor is open (`mStale`).
- `ShareTargets` holds apps, order, hidden apps and direct targets (`shiroikuma_share`, travels as
  Appearance). Its `shiroikuma.action.*` and `shiroikuma.extra.*` names are a wire format of the sister apps.
- For other direct targets a shared text (crash report, missing signatures) goes to it as a `.txt`
  written to `cache/share/`, cleared after a day.
- `ShareEditor` edits a pill (“Edit…”), a port of 書類管理’s `SkShareEditor`; `SharePill` puts a pill and its
  `ShareTargets.Edit` together. The glyph keys in `SharePill.GLYPHS` are stored and the same in every app.
- `SharePicture` makes the 96 × 96 px PNG of an app’s icon (`AppIconPicker`) or of a picture (file dialog); it is
  kept as text in the pill’s edit. `fonts/ColorPickerDialog` is shared with the UI page; given a `Preview` it
  shows the pill instead of a swatch and leaves the opacity to the hex field.
- **A protected destination is written only by “Add”** in the editor; nothing of it is kept before.
- An app gets a text as it is only when its `SEND_TO_DESTINATION` activity has the meta-data
  `shiroikuma.share.TEXT`; else as a file.
- `ShareScroll` draws fade, grip and count over the list; `ShareStyle` holds their colour roles. The pills
  wear the menu roles.
- **Not shares, so they stay as they are:** “edit picture” (`ACTION_EDIT`), the interceptor’s launch of
  whatever intent it caught, and `ShareBackupHandler`, which hands a backup to 魔法絨毯 directly.
