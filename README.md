<!-- SPDX-License-Identifier: GPL-3.0-or-later OR CC-BY-SA-4.0 -->

<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="120" alt="白い熊 応用管理 app icon" />

# 白い熊 応用管理

**Android app manager & control panel — themed and tooled to taste.**

A fork of [AppManager](https://github.com/MuntashirAkon/AppManager) with **major additions**: a
**Shizuku mode of operation** that needs no listening `adbd`, a per-app
**battery history** that survives the charge cycle Android wipes it on, a per-app
**anti-snooping page** that can cut an app off the network entirely and **names every tracker**
inside an app, a **migration kit** that rebuilds this app on a wiped phone, **app-data backup without
root** through a contract the sister apps implement — and which this app now implements for
**its own** settings — a **full-page batch operation log**, a **configurable pill shelf** whose
**lenses** re-dress the app list itself, a **sort menu** of its own,
**per-app backup and restore tables**, the ability to **hand a backup to another device**,
**device-policy locks** that
Settings cannot undo, a **freeze whose four gates are four switches**, each operable on its own, shown on every row and **applicable to a whole selection as one rung**, a configurable
**yellow-on-black UI** with a deep customization page, a hard-blocking **protected profile**, a
from-scratch **process monitor / reaper**, a **pausable batch-op dialog**, one-tap **main-list quick
actions**, readable **per-app backups**, a **remote-triggerable settings export**, a per-row
**battery-exemption toggle** and an **EMUI startup-manager hand-off** to the automation sister app,
and the **AM Debug** toolset unlocked in a normal release build.

**📥 Latest release: [`4.1.1+2026-11-03.19-47.gdc4154f4+177`](https://github.com/ShiroiKuma0/shiroikuma-oyokanri/releases/latest)** — [all releases & APK downloads »](https://github.com/ShiroiKuma0/shiroikuma-oyokanri/releases)

<sub>Version reads as **upstream `4.1.1`**, rebased onto upstream commit **`dc4154f4` of 2026-11-03 19:47 UTC**, fork build **177**.</sub>

</div>

---

## Installs side-by-side with official App Manager

This fork ships as **`shiroikuma.oyokanri`** (label **白い熊 応用管理**), so it installs **right next to**
the official `io.github.muntashirakon.AppManager` from F-Droid — two apps, no conflict. It's signed
with its own key, so it never installs *over* official App Manager (Android refuses mismatched keys);
grab the APK from the [releases page](https://github.com/ShiroiKuma0/shiroikuma-oyokanri/releases) and
install it as its own app. (The package was renamed from the earlier `shiroikuma.appmanager`, so it's
a fresh install rather than an update.)

Built for **arm64-v8a**. App Manager itself is unchanged underneath — same component browser, same
root/ADB/Shizuku backends, same backup engine — this fork adds a thick layer of personalization plus a
few control-panel tools on top.

## 🕵️ Anti-snooping page (盗み見)

Every app-details page opens on the **Snooping** tab — first in the strip, because it is what this
fork is opened for — gathering the privacy-invasive capabilities that are otherwise scattered across
the App Ops and Permissions tabs — among hundreds of rows that mostly cannot be moved — into ten
groups ordered by **consequence, not by subsystem**:
sending data out, accessibility & notifications, watching the screen, location, microphone & camera,
messages & calls, personal data, files & media, nearby, running in the background.

**Network first, because nothing an app collects can hurt you until it can leave the phone.**
`INTERNET` is not a permission anyone can revoke — it is baked into the app's uid at install — so the
row is a firewall instead: allowed, *no background mobile data* (the per-uid network policy, with the
row naming the exact policy it got so it never claims more than it does), or **blocked on every
interface, foreground included**, using the same per-uid firewall chains a root firewall uses.

**App-ops are only half of it.** The capabilities that matter most on a modern phone are gated
somewhere else entirely, so a row drives whichever mechanism actually governs it: an app-op, a runtime
permission, or a **lever** — the `Settings.Secure` list that really decides whether an accessibility
service or a notification listener is running, the assistant role holder, the doze whitelist. The
accessibility and notification-listener rows switch off the two most invasive things an unprivileged
app can hold: one sees every window and keystroke, the other the content of every notification.

**The page shows only what is snooping, or what can be made to.** A row survives four questions: can
this phone move it, can the write land on *this* app, could the app ever use it, and is it still worth
showing? Ops that don't exist here are dropped; ops the platform redirects to a *different*
controlling op are dropped (they have no slot of their own and can never change — not for this app,
not for `adb`, not for root); permission-only rows are dropped where the platform would silently
re-grant what you revoked; and capabilities the app's own manifest rules out are dropped too — no
`RECORD_AUDIO`, no in-call microphone; no service bound with `BIND_VPN_SERVICE`, no VPN. A
zero-permission app goes from sixteen rows to **four**. Nothing is learned from a failed attempt here:
it is read from the manifest on every load, so an update that adds the missing permission or service
brings the row straight back.

**Rows report the system, not our bookkeeping.** They show the mode Android *actually enforces*, so a
switch never claims *Allowed* for something already being denied; every write goes to **both** the uid
and the package slot, because a block can live in either and clearing only one silently leaves it
standing; and a decision is recorded **only after the phone is asked whether it took**. If a
capability refuses to turn on at all, it is permanently safe — the row says so and leaves the page.

**Colour tells the story at a glance.** Red means the app can do this *right now*. A thick frame marks
a state you chose — red where you opened something the platform keeps shut, yellow where you closed
something it leaves open. Grey means off, and off is simply what a fresh install gives you.

**Every row says when it was last used — and when it was last refused.** *Used 3 hours ago · Denied
under a minute ago*, with **in the background** called out, because an app reaching for the microphone
while it is not on screen is a different fact from one doing it while you watch. A recorded denial is
the plainest proof a block is doing work, so it is the one thing on the row drawn in the theme colour;
a capability last touched four months ago is the argument for turning it off. And because a blank line
would read as *clean*, there are no blanks: each half says a time, or **never** — the system keeps that
record and it is empty — or **not recorded**, naming which of three reasons applies. The subtle one is
worth knowing: a denial is only counted when the app-op itself refuses, so where blocking works by
revoking a permission the refusal happens one layer earlier and can never be counted, however often the
app tries. The row says exactly that instead of claiming the app never tried.

It also lists what an app can reach **without asking for anything** — screen capture, clipboard reads,
assistant screen reads, VPN, accessibility, background activity — because "never requested" is not the
same as "cannot use". Behind *Show all capabilities* sit everything filtered out, usable as
**pre-sets**: block the microphone today on an app that has none, and the block lands the day an
update starts asking for one. And because a hand-written catalogue of platform constants rots quietly,
⋮ → *Ops not in the catalogue* asks the phone itself what it has that the page does not yet cover.

**Decisions are remembered, not just applied** — and only the ones that mean something. A setting that
matches the platform default is not stored at all, so set-then-unset leaves nothing behind. What is
stored is keyed by package name, so it outlives uninstalling the app, rides along in a settings export,
and is re-applied automatically when that package appears on another phone — on install, on update, and
on every startup once privileges are up. Set an app up once; it stays that way, everywhere.

**And when a decision stops holding, the page says so.** A remembered setting can be undone from
outside — by Settings, by the app asking again, by a write the platform accepted and later dropped —
and a switch that simply reports the live state hides exactly that. So a drifted row draws its box in
**red** and the pill spells out *what you asked for* beside what the system is doing; one tap puts it
back. ⋮ → *What the marks mean* is the legend for all of it, and it reads like a reference card
rather than a wall of text.

## 🎯 Trackers, named and counted

The anti-snooping page opens with **how many trackers are inside the app**, at headline size, and a
pill for every one of them by name — Firebase Analytics, AppLovin, Adjust, Facebook Ads, whatever the
app actually ships.

- **The colour is a measured severity, not a category.** A tracker that owns a service or a receiver
  can be started by the system with no help from you, so it draws **red**: that is the one reporting
  from your pocket. A content provider runs whenever the app runs (**theme yellow**), and an
  activity-only hit needs you to open a screen it owns (**grey**). A second-degree tracker — a
  library that carries somebody else's — is faded rather than renamed.
- **Two depths, and the page says which it used.** The instant count reads the app's own manifest and
  is honest that it is a floor; a **deep scan** walks every class in the APK for the true number, per
  app, on demand, cached until the app updates.
- **A tracker leads somewhere.** Tapping one shows the components it owns *in this app*, then **every
  other app on the phone carrying the same tracker** — the question a name alone cannot answer — and
  the Exodus report last.
- **No fake Block button.** Component blocking needs root or the Intent Firewall; the shell cannot do
  it, and this page says so plainly instead of offering a switch that does nothing. What does work is
  right underneath: cut the app's network, or stop it running in the background.

## 🔒 Device-policy locks — decisions Settings cannot undo

Everything above is **soft**: an app-op written or a permission revoked can be put back by Settings,
by another tool, and sometimes by the app itself. Make the sister app
[白い熊 雫](https://github.com/ShiroiKuma0/shiroikuma-shizuku) Device Owner and authorise this one, and
a decision here becomes **hard** instead.

A **padlock beside each switch** — hollow where a lock can land, filled where one does. Tap to lock,
tap again to release. A locked permission is fixed by device policy: the app cannot request it, its
switch in Settings is greyed out, and the lock **outlives this app** — uninstalling 白い熊 応用管理 does
not release it. A card above the capabilities says whether the powers are live and, when they are not,
*why*: no Device Owner on this phone, versus authorised in 雫 but not for us.

Every switch on that card names the **capability**, never the lock — *Can be uninstalled*, *Can be
force-stopped*, *Accessibility can be enabled* — so it reads exactly like the capability rows below
it: flipped right and red while the phone is still open to this, flipped left and yellow with a thick
frame once policy has shut it. None of them asks for confirmation; what a dialog would have said is
the box's own description, where it can be read before the tap instead of dismissed after it. Beside
them sit **suspension** — a harder freeze than hiding, where the app cannot be opened at all and the
system shows a stub in its place — and **clear all locks**, the way back that works even if this app
is gone.

The card also carries the two **ordinary** verdicts on the whole app, as pills that need no Device
Owner at all: **Freeze** — the same freeze as the main list's snowflake, grey while the app runs,
yellow and reading *Unfreeze* once it is shut — and **Uninstall**, red because it is the one thing on
the page that the control which did it cannot undo. Both refuse an app in the protected `必要`
profile, and an **i** in each pill explains it in full rather than spending three lines of the card
on prose you read once.

A lock can also be **remembered**: a ring around the padlock means it is put back if the platform
ever loses it. A hard lock cannot drift the way an app-op can — Settings will not lift it and the app
cannot — but it dies with a full uninstall, and everything the Device Owner holds dies with it. When
that happens the ring turns **red on a hollow padlock**: remembered, and gone. Nothing else on the
page could have told you.

Only what the platform will actually enforce is offered. Device policy's per-app lever is
`setPermissionGrantState`, which takes **dangerous runtime permissions and nothing else**, so
app-op-only rows (clipboard, screen capture, background running) show no padlock rather than a switch
that would be refused. That is the page's standing rule, applied here too.

**⋮ → What the marks mean** explains the whole vocabulary: card frame, remember box, padlock, status
pill, and what locking actually does to an app.

## 🎨 Configurable yellow-on-black UI

The fork's signature look: pure-black backgrounds with a bright `#FFFF00` foreground, applied across
the main list, app-details, profiles, settings, app usage, Finder, overflow menu, the installer banner,
**every** dialog (yellow border, yellow-outlined buttons), and the launcher / file-manager / TV-banner
icons. Toasts
are restyled as a black box with yellow text and border, and even the splash screen renders the app
name, status and version in yellow.

None of it is hard-coded. A dedicated **白い熊 応用管理 UI** page (long-press the toolbar overflow, or open
it from Settings) lets you tune, per element:

- **Fonts** — family, weight and size for the app label, package id, version, app-type, dates, UID,
  SDK, signature and the app-details header, with **`.ttf` / `.otf` import** from storage.
- **Colours** — per-element text/fill/border colours for labels, indicators, chips, the running box,
  the selected-card frame, separators and the process-monitor rows.
- **Main-list layout** — adaptive or a fixed **1 / 2 / 3 / 4-column** grid (one column gives the app
  name the whole row's surplus, with version and backup sized to their text at the card's edge), an **edge-to-edge separator
  grid** (configurable widths and colours), the **running-app box** (border width/roundness, yellow
  for user apps / orange for system), the **selected-card frame**, and the **app-icon size and
  roundness** (square → circle).

**One layout per screen shape.** The main list, the process monitor and the battery history each
remember their column layout **separately for every geometry** — folded, unfolded, portrait,
landscape, half a split screen — so the shape you are in shows what you last chose for it, across
restarts. A fold is recognised by measuring the window's shorter side rather than by asking a vendor
API, so a phone with three panels or none gets sensible slots for free.

The **top bar scrolls sideways** instead of hiding what will not fit — on the main list and on the
process monitor alike. Search field, process monitor, battery history, app usage, clear-filters, the
filter funnel and the layout picker all stay on the bar at full size on a folded panel; whatever runs
past the screen edge is reached by dragging the bar. Widen the screen and it goes back to filling the
width, with the search field stretching across the space the icons leave.

Changes apply live the moment you leave the screen, and a reference **legend** explains what every
colour and style means. A four-state main list — installed, frozen (snowflake + cool film), stopped,
uninstalled (dimmed + mauve film) — reads at a glance, with type-coloured italic labels.

**Menus and switches follow the same rule as buttons.** Every row of every menu — popup, long-press,
submenu, the toolbar overflow — that does something is a full-width outlined pill with its icon
inside and a › when it opens something; a destructive row takes the warning colour; a toggle row
carries an outlined switch, never a checkbox. Every switch is an outline with one solid dot, bright
when on and a darker yellow when off — nothing is ever filled.

**Every screen, and every colour a setting.** The look now covers all screens of the app, upstream's
included. Text, background, top bar, buttons, dialogs, menus, bottom sheets, switches, headings and
the icon colours are each a role with its own swatch; a role left alone follows the two base
colours, and from Android 11 the parts the theme itself draws follow the settings too. Buttons are
outlined pills throughout — the main action thick and bold, a deleting one red — and menu icons are
coloured by what a row does. **In a dialog that destroys or overwrites something, the thick button is
always the safe one** — Cancel — while the dangerous choice beside it is thin and red, or orange
where a backup is restored. The UI page is a screen of its own: an *App settings* pill, a chip
index that jumps to a section and reorders by dragging, and sections that fold.

## 🧊 A freeze that closes every gate — and four switches to choose how many

Stock freezes an app one way and stops there. This one applies **every gate the phone allows, at
once** — force-stop, suspend, disable, hide — because each closes a different hole, and measurement
rather than documentation decided which:

- **Suspension** is far stronger than its documentation admits: it blocks the launch, the launcher
  path, and even an explicit broadcast to a receiver that still resolves. It is also the one flag the
  vendor does **not** restore at boot — so it is what makes a freeze outlive a restart.
- **Disabling** is the only gate that removes the app's components from *resolution*, so nothing can
  find them at all. The cleanest tell is a content provider: suspended, it answers *"not exported"*;
  disabled, it answers *"could not find provider"*.
- **Hiding** reports the package as not installed for this user. The shell cannot do it on this phone
  — it holds no `MANAGE_USERS` — so it goes through the Device Owner delegation instead, which is why
  the stock *Hide* method had been silently degrading to *Disable* all along.
- The suspension is written in the **owner's slot** rather than the shell's, so `adb shell pm
  unsuspend` cannot lift it. Unfreezing clears all four, whichever applied.

The app keeps its row and its snowflake throughout, and that is enforced rather than assumed: a
hidden app is invisible to any query that does not explicitly ask for it, and a freeze you cannot
reverse from the row would be a trap — so the hide is **reverted automatically** if the app would not
still get a row.

One honest limit: these gates stop an app being *started*. A **persistent system app** that the OS
brought up at boot keeps running through all four, and the app does not pretend otherwise.

### Each gate is its own switch

All four at once is right for a snowflake and wrong for a question that comes up constantly: *which*
gate does some other app trip over? Android Auto, for instance, refuses to run against a totally
frozen Google Maps and runs perfectly against the same Maps carrying only the disable gate — because
disabling leaves the package **installed** while hiding reports it as gone, and Auto's check for Maps
is a check that it exists.

So the app's 盗み見 page carries a **Freeze box**: a master switch that applies or releases the whole
ladder, and the four gates beneath it as numbered steps, each with its own switch and its own plain
account of what it does. A step this phone cannot operate keeps its number, its name and its
explanation and loses only its switch — the ladder is also the explanation of what a freeze *is*, and
one with a rung silently missing explains nothing.

Each write is **measured, not assumed**: the platform is re-read afterwards and the switch moves only
if it actually moved, because several of these APIs accept a write and quietly discard it. Step 1
needed a release that did not previously exist anywhere — a force-stop leaves the app *stopped* with
no ordinary way back but launching it — so the app clears that flag directly.

### A rung is also an action — on one app or on hundreds

The level an app is frozen at is the one thing about a phone that is written down **nowhere**: it is
read live off the package every time a row is drawn, the gates themselves persist nothing, and the
settings export carries preferences, profiles and fonts — no platform state. An app backup does carry
a freeze *rule*, but restoring it only remembers which method to use later; it never freezes
anything. So a restored phone comes up entirely thawed.

The answer is to make a rung something you can **tap**: **Freeze ① stop**, **② suspend**,
**③ disable**, **④ hide**, on the multi-select bar and in the single-app pane. Put the apps that
belong at one depth into a profile, filter the list to that profile, select all, tap the rung —
profiles *do* travel in the export, so a profile plus a rung is the record the level never was.

A rung is exact: gates 1‥N applied and **every gate above released**. Tapping ③ on a totally frozen
app brings it *up* to 3; tapping it on a running one takes it down to 3. Releasing runs first and
from the top, because a hidden package is reported as not installed and nothing below that gate can
be touched while it stands. What it reached is then **re-read and compared**, so a rung this phone
cannot manage is reported rather than claimed.

In the single-app pane the rung the app is **standing on has a thick light-blue frame**, from the same
number the row's badge shows, and tapping that lit rung releases it — one pill is both the way in and the way
out.

---

### The row says how deep it goes

Every rung has a colour, a ladder from the fork's yellow at step 1 through cornflower and orchid to
magenta-violet at step 4. An app's row on the main list is **shaded in the deepest rung standing**,
its snowflake takes the same colour, and that number sits in a ring beside the snowflake — so *how
hard is this app shut* is legible without opening anything. Every colour is settable.

Step 1 is deliberately not treated as a freeze: an app that is only force-stopped resumes the moment
anything opens it, so its row stays an ordinary row and only the badge reports it. That badge is
worth having on its own — force-stopped is otherwise an invisible state.

---

## 🛡️ Protected profile (`必要`)

Put any app into an apps-profile named **`必要`** ("necessary") and it becomes **hard-blocked from
being frozen or uninstalled**. Enforcement sits at the two lowest-level chokepoints (freeze and
uninstall), so **no** UI path — single-app, batch, profile-apply, or anything added later — can bypass
it. Attempts are refused with a clear message that names the protected apps. It's the safety net that
lets you batch-freeze aggressively without ever clobbering something you depend on.

## 🔋 Battery history (電池)

Android keeps **ten days of daily discharge *rates* and zero days of per-app attribution** — every
counter that could name a culprit is wiped at the next full charge. So nothing on the phone can
answer "which app drained the battery last night". This screen can.

- **It samples in the background and keeps the history itself.** `BATTERY_STATS` is
  `signature|privileged|development` — the same level as `DUMP` — so the app grants it to *itself*
  the way it already grants `DUMP`. The platform persists that grant, so the counters are read
  **in-process** and sampling **survives reboots with no shell alive at all**. Readings are stored as
  *differences*, so the charge-cycle reset ends one bucket and starts the next instead of erasing
  everything.
- **It costs nothing to run.** A persisted periodic job every 15 minutes: no wakelock, no foreground
  service, no exact alarm. The counters are cumulative, so a Doze-deferred reading loses nothing — a
  monitor that woke the phone to measure why the phone was awake would be its own worst finding.
- **It refuses to invent numbers.** Where the device's `power_profile.xml` is stubbed — this phone
  reports a 5.00 mAh battery — no mAh is shown at all; the ranking comes from measured counters and
  is called *impact*, never power. Where the profile is real, mAh appears and can be sorted on. The
  drainer columns show **real battery percentage points**, not a share of whatever happened to be
  measured.
- **It tells you which lever to pull.** Each app's dominant counter maps to the control that
  addresses it — packets to the network lever, held wakelocks to `WAKE_LOCK`, background CPU to
  `RUN_ANY_IN_BACKGROUND`, sensor time to location — with freeze offered last, and only once
  something already scored high. A map app burning GPS needs a location lever, not removal.
- **Charts you can actually read**: a device battery/charging trace (charging stretches in red) and a
  per-app timeline, both placing bars by *real time* rather than index, so Doze gaps stay visibly
  empty. Pinch to zoom, drag to pan, tap to read, labelled axes.
- Optional **alerts** when an app crosses a threshold while you're not looking, a **before/after**
  comparison against the previous equal window, and a **screen-off-only** view for what happens in
  your pocket.

## 📊 Process monitor / reaper

A from-scratch replacement for the legacy "Running apps" screen, built for actually reaping memory:

- **PSS-ranked** memory (not RSS — PSS reflects what killing a process actually frees) and CPU
  sampled from `/proc` ticks, **ranked by a 30-second average** so the order holds still long
  enough to read (“48.2% CPU · now 50.5%”). It **opens sorted by CPU**; the sort button adds
  **long-term CPU** — each process’s CPU time over its age, what has been busy all along — and RAM.
  The monitor’s own processes sink to the bottom, and its own cost is shown apart.
- **Why is the phone slow?** at a glance: a **verdict** on top names the most urgent thing and
  what to do (“Storage 93% full — free some space”, “Busy: <app> at 55%”, or “All calm.”), above
  **colour-coded tiles** — green fine, yellow watch, orange act — for the busy cores, the **CPU
  speed** (Huawei’s standing limit, judged over 30 seconds, told apart from real heat throttling),
  heat with the sensor nearest to throttling, storage, memory, paging and, when the compositor is
  busy, the **live wallpaper** and the apps holding **overlay windows**. The fine tiles fold away,
  so a healthy phone shows one line; a short burst or the charging animation does not raise
  “Busy”. A tap on the Heat tile lists every sensor with where it starts to throttle.
- A **heavy-load watch** that catches the burst nobody was looking at: when cores stay busy or the
  phone gets hot, it records the busiest processes and threads and names them in a notification — a WebView by the app it works for.
  Load is measured against the time awake, so a sleeping phone raises no false alarm.
- A **smart kill router** — app packages get force-stopped, orphaned shell processes get a signal —
  with a built-in denylist (Shizuku, the privilege chain, IMEs, the launcher…) plus a **user-editable
  protected set** (tap to Protect/Allow, long-press to override even the built-ins).
- **Leak detection & grouping** — clusters of identical orphaned shells collapse into one "comm ×N"
  row with a configurable threshold and optional minimum age; multi-process apps collapse by package.
- **Actively-in-use protection** so you can't one-tap kill the foreground app or something playing
  media, a **per-process detail page** (memory / CPU / scheduling / lifecycle / security / app
  metadata), a **faceted filter** (killability × type) and a **toolbar search**.
- A **system-health header** for what a per-process ranking can never show: uptime, free memory,
  the paging rates (refaults, major faults), thermal state and the graphics allocator — and the apps
  **leaking destroyed screens or GPU memory**, the real reason a phone crawls while every CPU and RAM
  figure looks fine. A leaking app is drawn as an ordinary row pinned at the top, killable (and
  **restartable** even when protected); every figure in the header is a **tappable pill** that
  explains itself in a dialog.
- A **process-start watch** for the failure no memory figure shows: after weeks of uptime the kernel
  runs out of room for the security filter every new process needs, and apps die the moment they
  start while gigabytes are free. The monitor probes it with two real test processes, records each
  burst with what led up to it, raises an alert with a one-tap **Free memory** that ends cached apps
  until starts work again, and measures the **filter-program room** itself — a page of its own with
  a chart, the bursts shaded on it, a second curve to hold against it, the trend per day and the days
  left before a restart is due.

## ⏯️ A full page for a running batch, and a log that survives it

A long batch operation opens a **page**, not a pop-up: a live log that keeps every app, every stage
and every file it wrote, scrollable back to the beginning, with **Pause · Leave running · Cancel**
underneath. Leaving is not stopping — the work is a foreground service — and the list itself says so
now, with a pinned bar on the app list that leads back into a running or finished batch.

What it shows is the point. A counter alone moves once per app, and one app with six gigabytes of
data holds it still for twenty minutes, which is indistinguishable from a hung operation. So:

- **Every app in flight gets a line** — a backup runs one app per CPU core, so "the current app"
  never existed — with its label, its destination directory and its stage, plus the elapsed time
  that moves even when nothing else does.
- **Every stage says which of how many it is**, in its own colour, repeated on *every* progress line
  rather than only on the heading — because thousands of lines scroll that heading out of reach.
  The count comes from a plan built before the run, so it never walks upward as you watch.
- **The passes nobody used to see are stages too** — storing the archive, encrypting it,
  checksumming it, each with the size it is about to walk.
- **Cancel reaches inside one app**, not merely between them: stage boundaries, a cancellable copy,
  and a hook inside the sister-app transfer that tells the app to stop.

- **A restore says what it is doing to the app**, not just to the files: the version it is putting
  on — *Installing*, *Reinstalling*, *Upgrading*, **Downgrading** — so a roll-back to an old archive
  is never silent; what the sister app itself reported; and, when the app says so, the path it
  actually wrote to.
- **Save log asks where to put it.** A log is saved in order to be read afterwards, so the action
  opens a directory browser instead of choosing a folder for you and naming it in a toast.

On completion the main list **snaps to its final state in one pass** instead of repainting row-by-row
over several seconds.

---

## 🔎 One filter look on every list, and lenses instead of separate pages

Every list that can be narrowed — the app list, the process monitor, battery history, app usage,
the app-details tabs, the debloater, the file manager, the log viewer and the smaller pickers —
carries **the same head**: the search field with **“found / total”** and a ✕ that clears every
filter at once, a **share bar** showing how the list splits into its exclusive states (User /
System, User / System / Shell / Leak, allowed / denied…), one row with **族** (sister apps only)
and the filters that are on as tokens, and a fold button that opens **every filter in place**, one
line per group, with “Sort by” last. It stays open until you fold it.

Chips are dragged to rearrange a line, and dragged up into the row to pin them there; the phone
ticks once when a held chip is ready to move. A lit chip of a pair flips on tap — Frozen ↔
Unfrozen, Running ↔ Stopped, profile ∈ ↔ ∉ — and only its ✕ switches it off. Every colour and
size of the look is a role on the UI page.

A **lens** is not a page either. It is **the app list itself, re-dressed**: it changes what some
row elements show and which apps are on the page, and nothing else — the filters, the search, the
selection, the batch operations and the unrolling pane stay. The lenses sit in the filter line
“View”, saved views in the line “Saved” (a tap applies the whole view):

- **保存一覧** — every package that has backups, *including ones no longer installed*, with what is
  inside each, how stale it is, and how much disk it holds.
- **盗み見一覧** — every app ranked by what it is allowed to do right now, through the same resolver
  the per-app page uses, so the two can never disagree, with its tracker count beside it.

**Battery** and **Process** remain real screens, because their rows are not apps at all — one is
per-uid with its own history chart, the other per-pid with process grouping and leak clusters.

And a tap on a row **unrolls a pane inside the list** instead of leaving it, with the facts the row
has no space for and configurable action pills — Save APK (into a directory you pick) and Share APK
among them.

## 🗂️ One file dialog and one share dialog

**Saving, opening and choosing a directory happen in our own dialog** — the same one as in the sister
apps — instead of Android’s picker: a list in five looks and four orders, storages, the bookmarks of
the file manager, the directories used last, a typed path, a new directory, and a second question
before a file is replaced. It **searches names and tags** in the open directory and everything below
it: by name, by tags (`sumo -- 相撲`) or by regular expression, with filters by kind, code, year and tag.
The access to all files that it needs is requested right at the start, with a plain “Not now”.

**Whatever is shared goes through our own share dialog**: every app is a pill that can be moved, hidden
or given another name, icon and colour, and **direct targets** — one paired device, one chat — stand
beside the apps.

## ❌ Main-list quick actions

The app list does more without a trip into details:

- A one-tap **force-stop ✕** on every running app (next to the freeze snowflake under the icon).
- **Uninstall asks right there**, in a warning dialog over the list, and the pane's action pills carry
  icons coloured by what they do — anything that destroys is red all over.
- A tap on the **app icon** opens that app's Snooping page; the rest of the icon column stays a
  freeze/unfreeze toggle, with an at-a-glance snowflake indicator.
- **Suspended apps read apart from merely frozen ones** at a glance: a violet padlock in place of the
  snowflake, the app's name struck through, and a heavier film over the row.
- **Freezing closes every gate at once, and survives a restart.** The default freezing method is
  **Total freeze** — force-stop, suspend, disable and hide together (see above) — rather than stock's
  *Disable*, which on EMUI quietly comes undone at boot because the vendor restores the disabled flag
  for its own system packages while leaving the per-user suspension flag alone. And the snowflake
  honours the method **remembered for that app** in App info before falling back to the global
  default. The two used to disagree, so remembering "suspend" for one package changed nothing about
  what its row icon did; the battery panel's snowflake and plain batch freeze resolve it the same way
  now.
- Free-text **per-app notes**, shown on the row as a pill carrying the note's **first line** — you
  read the note without opening it. The app name keeps its full width and the note takes whatever is
  left, so it says as much as the row can fit. A **“With notes” filter** summons exactly the apps
  carrying one, and the same condition is available to Finder and filter profiles with
  contains/regex matching over the note text. Also in app-details, and included in settings
  export/import.
- Per-row **profile pills**, right-aligned against the note's own edge — tap to filter, long-press to
  remove, "+" to add to a profile. More pills than fit scroll sideways instead of costing the row a
  second line.
- The **kernel UID leads the app ID** rather than trailing the install date, so the number reads as
  part of the identity it belongs to — and turns orange the moment a package shares a user ID with
  another.
- A **copy-all-displayed-IDs** toolbar action, a **multi-profile include/exclude filter** with a
  tri-state picker, and a fully **customisable bottom selection toolbar** (reorder/hide actions;
  long-press any button to open the editor).

## 📦 App data backup without root

An APK is the easy half. What a non-rooted phone cannot reach is each app's **own data** —
`/data/data` is closed to the shell, and the platform's backup transport refuses release builds — so
a clean-phone restore has always come back with the apps but not what was in them.

So the app **asks each app for its data instead of taking it**. A sister app that implements the
contract exposes a small door; 応用管理 hands it a file descriptor, and it writes its own export
straight into the backup. Nothing is handed a path: a descriptor is a capability that expires when it
is closed, and the archive is folded in through the ordinary path, so it is checksummed and encrypted
with everything else — and **verified before it is ever handed back** at restore.

- **Discovery costs nothing.** Support is declared in the manifest, so the list can be built across
  every installed app without waking any of them — including the frozen ones, which cannot be asked
  anything.
- **The awkward parts are handled here, not by forty-two apps.** A frozen app is thawed for the
  export and re-frozen exactly as it was; a battery-optimisation exemption is granted around the call
  so the export cannot be refused as a background start; and the app is force-stopped the instant it
  reports a successful import — otherwise it writes its cached settings back out on the way down and
  silently undoes the restore.
- **The app can say where it put things.** The contract carries an optional location on the reply,
  and the restore log prints it. It exists because the channel carries *content* and never
  *location*: an app whose data lives outside its private directories imports into whatever path its
  own settings name, and only it knows what that is — so one of them reported success three times
  over while writing somewhere that was not its data, and no log could have shown it.
- **Pick what goes in, per app.** The **App data categories** button on the row asks that app what it
  can export and shows its own categories, nested and pre-ticked as it recommends. The choice is
  remembered per package, so a **bulk backup applies it silently** — per-app control inside a batch,
  with no batch UI to wade through. Untouched apps simply export what they recommend.

## 📤 Send a backup to another phone

A backup is not much use if it only exists on the phone that made it. **Share backup** — on the app
pane, on the selection pane, beside Restore in the backup dialog, and as **Send backup** on the
progress bar the moment a backup finishes — hands the backup's **whole directory** to 白い熊 魔法絨毯,
which carries it to another device over its own hotspot or your network.

Sending from the finished bar is the shortest path of the four: that page already knows which apps
the run covered, so backing up one app sends it straight across, while a batch asks which of its
backups to carry.

The directory travels rather than its files, and that distinction is the feature: a backup is only
restorable inside its own folder, and the folder's name is the timestamp that tells two backups of
one app apart. Sending the files loose would produce a pile that looks like a backup and restores as
nothing.

---

## 💾 Backups & settings portability

- **Readable per-app backup folders** instead of the opaque `backups/<uuid>` layout, plus a **Backup
  directory** option that points the engine at a fast filesystem path (bypassing slow SAF volumes).
- Inline backup details in the main list (version / date / time). A **tap opens app info** like the
  rest of the row; a **long-press opens one dialog holding every backup action** — the app's backups
  as a tick list, with Restore, Delete, freeze/unfreeze and *Back up* all on it, so nothing drills
  down into a second screen.
- **A “Backup older than app” filter** on the main list, so re-backing up is a two-tap job: it lists
  exactly the installed apps whose every backup predates the version now installed. An app that
  already holds a current backup stays out of the way, however many stale ones sit beside it.
- **Restored external data is readable by the app it belongs to.** On a phone where
  `Android/data` is a real partition rather than the emulated view — Huawei's, among others — a
  restore put the files back with the modes they were archived with, which an app is not allowed to
  read from there, so it came up and crashed on a directory it could not open. The restore now widens
  those modes as its last step, and only for external storage: an app's private internal data is
  never opened up.
- **Category-based settings Export/Import** at the top of the UI page: pick a directory once, see the
  latest export at a glance, then export or restore any mix of seven categories (general settings,
  colours & fonts, monitor, toolbar & filters, notes, anti-snooping settings, profiles) — so a new install comes up looking
  and behaving exactly like the old one.

## 🛡️ VirusTotal scan-and-report — vet an APK before it is installed

Tap an APK in the file manager and it opens here, in one framed dialog that says what the file
**is** before anything is uploaded: the app's icon and name, the version already installed against
the version in the file, and a filled pill naming it a new install, an update, the same version, or
a **downgrade** in red. Then the scan: a hash lookup first (nothing is uploaded for a file
VirusTotal already knows), an upload with live progress only when it does not and you agree, and a
verdict that tells a crack's riskware labels from a real threat — one vote per engine family, with
a ring of flagged-against-total engines.

Tap the verdict or any count tile for the **full report** in colour: every engine with its label,
version and signature date behind a filter strip, plus the threat classification, sandbox verdicts,
signing certificate and permissions VirusTotal extracted. A failed scan names its reason and offers
Retry. The install button is the decision — the app's own installer carries on without asking the
same question twice, and still stops for a signature mismatch or a data-losing downgrade.

Four switches decide what may leave the phone: look up on VirusTotal, look up while roaming, upload
to VirusTotal, upload while roaming — the two roaming ones off by default. A request a switch
forbids is shown as *Not checked* with its reason, and a roaming one waits and retries.

A 白い熊 sister app stays off VirusTotal altogether: by default it is neither looked up nor
uploaded, with a switch for each. A file that only claims to be an installed sister app — signed
with another certificate — is checked like any other.

## 🏪 Per-app install source — restore a banking app that refuses to run

A RASP-hardened app (a bank's, say) refuses to start unless it can see that it was installed from a
store, and a plain restore installs it from nowhere — so a restored banking app shows a security
warning and closes. Set an **install source** for that one app on its App info page (Play Store,
App Gallery or any installed store), and the restore installs it owning the session **as that store**,
exactly as `pm install -i` or Aurora would, and the app runs. It is **per-app and opt-in** — every
other restore still looks like a restore — and the choice travels **inside the backup**, so it
applies on whatever phone the backup lands on.

## 🧳 Migration kit — a wiped phone becomes this phone

Restoring this app from its own backup is circular: it needs privileges, which need
[白い熊 雫](https://github.com/ShiroiKuma0/shiroikuma-shizuku), which needs the app configured, which
needs the restore. So the kit does not ride on the backups at all.

After every backup run it refreshes four files at the **root of the backup directory**: this app's
APK, 雫's APK, a **full settings archive**, and a marker naming the versions and the steps. On the new
phone you install 雫 from a file manager and make it Device Owner, install this app, open it — and it
**finds the kit by itself**, scanning the storage root two levels deep — and restores every profile,
note, anti-snooping decision, colour and toolbar **with no privileges set up yet**, including the
backup directory, so the other apps are one screen away.

The report afterwards counts what landed, and names the number that matters: how many anti-snooping
decisions are waiting for **apps that are not installed yet** — they apply by themselves as each app
arrives.

## ↩️ It reopens where you left it

Leave the app on a list screen or on an app's own page, and the launcher brings you back to *that*,
not to the app list. It survives the phone killing the process and the task being cleared, because
the screen is written down rather than hoped for — and the app list underneath is not loaded while it
is covered, so nothing is paid for a screen nobody is looking at.

## 🤖 Remote-triggerable export

The same export runs **headlessly** on request, so an automation app can back this app up without any
UI: a token-gated broadcast lists the exportable categories, then writes **exactly one** archive to a
requested directory and reports back its real path and byte size. Progress arrives as **real counts,
never a percentage**. The gate is an **Automation export** switch — **on by default**, so a freshly restored phone answers
the batch with nothing paired — plus an optional **Use an authorization token?** switch, off by
default, behind which sits a 24-byte token compared constant-time and deliberately kept **out of every
backup archive**. A token sent to an app that is not asking for one is ignored rather than refused.

The category listing states **which items start ticked**, so the caller's picker takes its default
from this app rather than guessing. And a running export can be **cancelled from outside**: the
archive is written under a `.part` name and renamed only on success, so a cancelled run leaves the
backup directory exactly as it found it — no short archive that looks complete, no stray partial —
and the original request is answered `ERROR:cancelled` rather than quietly finishing.

## 🔌 Shizuku mode of operation

Upstream offers root and ADB-over-TCP. This fork adds a third: **take the privileges from a running
Shizuku server instead.** The capabilities are identical — uid 2000 either way, same app-ops
behaviour, same per-uid firewall access — but nothing has to listen on a TCP port for them. No
`adbd` in TCP mode, no port scan, no pairing keys, and the `INTERNET` permission leaves the privilege
path entirely.

It prefers 白い熊's own Shizuku fork, **白い熊 雫** (`shiroikuma.shizuku`), and falls back to stock
Shizuku when that isn't installed. Auto-detection **hunts for it ahead of ADB** — it waits for the
server's binder and asks for authorisation, so a *fresh install* lands in Shizuku mode by itself
instead of falling into ADB, which is the thing this mode exists to avoid. A refusal is remembered by
the server, not re-asked. If no server serves us this time the preference stays on auto rather than
locking itself into ADB, so starting the server later is enough — no trip into settings. Choosing the
mode explicitly shuts the ADB path down, because leaving a TCP listener up would defeat the point.

When it can't connect it says which of the three things is actually wrong — *not installed*, *not
running*, *not authorised* — since those send you to three different places.

**It also survives the server going away.** Updating or restarting a Shizuku server takes the
privileged session with it, and an app manager that quietly drops to no-root is worse than one that
never had privileges: every operation still looks like it worked. So the fork listens for the server
leaving *and* coming back, and rebinds by itself — authorisation is held by the server and survives
the restart, so there is nothing to approve. When it can't be recovered — a server that stays down, a
revoked authorisation — a **red bar** appears across the top of the app list saying the mode of
operation is no longer Shizuku, and tapping it retries.

---

## 🔧 AM Debug features in a release build

The fork exposes App Manager's debug-only toolset in a normal signed release: **Finder** (find app
components/permissions across all apps), the **Crazy Logger**, the scanner's **missing-classes** view,
**historical operations**, and the **Unfrozen** filter — and it **neuters the upstream build-expiry
checker**, so the release never "expires".

## 🇯🇵 Japanese label & de-brand

The app is labelled **白い熊 応用管理** with Japanese strings for the freeze/unfreeze/stopped surfaces, and
it's fully de-branded to this fork — package, label, launcher icon, and the new-issue/report links all
point here rather than at upstream.

---

## Built on App Manager

This is a downstream personalization of [App Manager](https://github.com/MuntashirAkon/AppManager) by
Muntashir Al-Islam. All credit for App Manager — the component browser, the backup engine, the
root and ADB backends and the rest — goes to its author and contributors (the Shizuku
backend is this fork’s own addition; upstream deliberately does not ship one). Like upstream, this fork
is licensed under the **GNU General Public License v3.0** (see [`COPYING`](COPYING)).
