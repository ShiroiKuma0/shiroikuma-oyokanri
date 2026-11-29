# Naming — the app is 白い熊 応用管理, never “App Manager” (白い熊, +137, 2026-11-29)

- **No user-visible text says “App Manager”.** `values/strings.xml`, `values/disclaimer.xml`, `values-ja/*` and
  the visible code literals (crash-report subject, missing-signatures subject, the “(by …)” permission note,
  the screen-time widget placeholder) name the app 白い熊 応用管理. In Japanese the name is followed by a space
  before a particle (“白い熊 応用管理 の…”), as the fork's own strings already did.
- **After a rebase, re-check:** `grep -nE 'App ?Manager' app/src/main/res/values/strings.xml app/src/main/res/values-ja/*.xml | grep -v 'example="App Manager"'`
  must list only the items below. A new upstream string that names the app is reworded in the same sync.
- **Deliberately left, because they are not prose:** the `example="App Manager"` xliff attributes (stripped at
  build); the directory name `AppManager` on shared storage and the two strings that quote it
  (`profile_save_apk_msg`, `backup_volume_dialog_description` — it is the real directory, renaming it would
  orphan every backup); URLs; the certificate subject `CN=App Manager` and the ADB device name `AppManager`
  (identity of existing pairings and keys); `LEGACY_EXPORT_PREFIX`; the Java namespace.
- **+139 — the rest (白い熊, 2026-11-29).** All 40 other locales (725 places; their `source_code_links` /
  `community_links` overrides are deleted so the default applies), `res/raw/changelog.xml` (47), every
  `disclaimer_footer` and its view in `dialog_disclaimer.xml`. **Rebase cost, accepted:** upstream translation
  updates and each release's rewritten `changelog.xml` will conflict — take upstream's side, then re-run the
  replace (`App Manager` not preceded by `example="` → `白い熊 応用管理`). **Not caught:** locales that
  *translated* the name (hi “ऐप मैनेजर”, fa “مدیریت برنامه”, es-rES “Gestor de aplicaciones”).
  `assets/debloat.json` has one hit, “Facebook App Manager” — another vendor's product name, left.
- **The manual is gone:** `:docs` is no longer a dependency (`HelpActivity` copes — it checks for the `index`
  raw resource), the About row is removed and `action_instructions` is hidden with `android:visible="false"`
  (the id stays for `MenuPills` and the dispatch).
- **The upstream copyright notice lives in the licence row** (`license_message`: GPL link, then
  “© 2020–2026 Muntashir Al-Islam”, no link) — GPL-3 §5(d) wants the notice kept on display, so it is never
  simply dropped. `copyright_message` no longer exists.
- **About screen:** no upstream author line, no community row, no website row. *Source code* shows our
  repository and its releases (`source_code_links`), *Get help* opens our issues (`discussions_site`),
  `website_message` (still used by `HelpActivity`) is our repository. `values-ja` no longer overrides
  `source_code_links`/`community_links`. Upstream's funding notice is never shown (`MainPreferences`).
