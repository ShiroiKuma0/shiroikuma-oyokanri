# The filter look — one head over every list that is narrowed (2026-12-15)

The rule is the section “Filters — one look for every list that is narrowed” of the
black-yellow-theme skill. Here is how 応用管理 carries it out.

## Pieces (`filterlook/`)

| File | What it is |
|---|---|
| `FilterHead` | The whole head: search row (field, count “found / total”, ✕ clearing every filter, end icons, ⋮), `ShareBarView`, the row (族, tokens, fold button with badge), the fold-under (one line per group, All/Less, Clear). `install(activity, key, list)` puts it over a list: before the list (or its container) in a vertical `LinearLayout`/`LinearLayoutCompat`, at the end of the `AppBarLayout` under a `CoordinatorLayout`, else it wraps the list in a column. `countOnly(...)` is the search-with-count head of the plain screens. |
| `FilterModel` | What a screen hands the head: states (exclusive, the share bar), groups of chips (`sort` groups are single-choice, `defaultChip` is “off”), 族, found/total, default pins. The head never knows what a chip means; the screen's listener does. |
| `FilterLookPrefs` | `shiroikuma_filters`, per screen key: open, wide, group order, chip order, pins. Classified APPEARANCE in `SettingsBackupManager`. **Screen keys are stored** — never rename: `main`, `monitor`, `battery`, `usage`, `debloater`, `screen`, `files`, `logs`, `prefs`, `language`, `classes`, `file_dialog`, `share_icon`, `details:<property>`. |
| `FilterStyle` | Colour roles (`filter_*` keys in `ColorPrefs`, defaults via `FilterStyle.defaultColor`) and measures; all on the UI page, section “Filters”. Never rename a key. |
| `FilterSearch` | A bare `AdvancedSearchView` for screens that keep Contains/Regex. |
| `SisterApps` | 族 on screens other than the main list: `AppDataContract.everSisterPackages` on a worker. |

## Per screen

- **Main list** — `main/MainFilterHead`. Share bar User/System; groups Condition, Has, Profiles (tri-state ∈/∉), View (the backups and 盗み見 lenses), Saved (saved views; `+save` captures the present view), Users (more than one only), Sort by. The shelf is gone; `ShelfPrefs` still stores the saved views.
- **Process monitor** — share bar User/System/Shell/Leak (`typeOf` is exclusive), Killability, Sort by (CPU, CPU since start, RAM). No 族: rows are processes.
- **Battery history** — search with count, Sort by. **App usage** — search with count, 族, Sort by.
- **App details** (components, app ops, uses-permissions, declared permissions) — in `AppDetailsFragment`; share bar not blocked/blocked, allowed/denied, granted/not granted (declared permissions: none); Sort by. The toolbar's shared search is hidden; the search text is one for all tabs, so a tab's field takes it over on resume.
- **Debloater** — List, Type, Filter groups from the old sheet, 族. List and Type say what is *let in*: all in is shown as no chip on; a tap narrows to that one; the last one off lets all in again.
- **Tracker screen** — search, 族, Sort by. **File manager** — search over the directory, Show (hidden files, directories first), Sort by (tap the chosen order to reverse). The old sheet stays in the menu for the per-directory sort switch.
- **Log viewer** — the search field moved into the head; Saved (text filters, on = the query is that filter), Lowest level (single choice). Not a share bar: the level is a threshold, not exclusive states.
- **Shared-prefs editor, class listing, language picker** — `countOnly`.

**A line that scrolls sideways** and is built in code is wrapped in `SideClip.of(...)` (`utils/`): it is clipped at
its own edge, so that no chip runs over the buttons beside it (白い熊, 2026-12-31).
