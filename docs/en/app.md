**English** · [Deutsch](../de/app.md)

# Using the app

The app has five sections at the bottom: **Today**, **Entries**, **Reports**, **Projects** and **Options**.

In landscape and on tablets the sections sit on the left instead of at the bottom. *Today* then shows two columns: the clock and clocking in on the left, quick start, week and projects on the right.

<p>
  <img src="../images/en/today.png" width="240" alt="Today">
  <img src="../images/en/entries.png" width="240" alt="Entries">
  <img src="../images/en/reports.png" width="240" alt="Reports">
</p>

## Today

The home screen for your working day.

- **Ring and time:** the day's working time compared with the daily target. Once you reach the target, the ring
  turns green. On days without a target, it says “Day off”.
- **Status:** e.g. “Since 12:45 · 2:25 h” shows the start and duration of the current segment; during a break it
  shows “Break since …”.
- **Clock in, Break/Resume, Clock out:** clock you in and out. Before clocking in, you can set both via “Add project
  or note”. To edit the running entry, tap the pencil next to the project.
- **Quick start / Switch project:** your most recently used projects. One tap starts the timer with that project
  or switches the project: the current segment ends and a new entry starts from now.
  - **Other project** opens a search across all projects.
  - **New project** creates a project and starts or switches right away.
- **This week:** time worked per day and the balance for the week.
- **Projects today:** total time per project you used today; the running one counts live.
- **Suggestions from the calendar:** If you have set up [events as work time](nextcloud.md#events-as-work-time),
  past events appear here for you to accept.
- **“Do you like tikr?”:** No earlier than 30 days after the first start, a hint to support development appears
  at the bottom. *Support* opens Ko-fi, *Remind me later* hides it for 90 days, *Don’t show again* hides it for
  good. tikr does not ask beyond that.

**Short entries:** Timer entries shorter than the configured minimum duration (default 1 minute, net without
breaks) are discarded when you stop or switch projects. You set the minimum duration under *Options →
Working time*; 0 turns this off. Entries you create by hand are never affected.

**Day without target:** For public holidays, vacation or sickness – tikr does not ask for the reason. Mark days
under *Options → Working time → Days without target* (also in advance) or under *Entries* in the day view. On these
days the daily target is zero, logged time counts as extra, and there is no clock-in reminder. The days are part of
backup and device sync; nothing is sent to any connection.

## Entries

All tracked times as a list, by **Day**, **Week** or **Month**. Use the arrows to page through.

- **+** adds an entry afterwards: date, start, end, break, project, note, tags and “billable”.
  Entries across midnight are possible.
- **Tap** an entry to edit or delete it. Below the break you see the stamped breaks with their times. If you make
  the break longer, they are kept; if you make it shorter, the times are discarded.
- A cloud icon marks entries that are not sent to TMetric (see [TMetric](tmetric.md#what-gets-sent)).

## Reports

Analysis by **Week**, **Month** or **Year**:

- **Actual, Target, Balance to date** and the **billable amount** (hours × the projects' hourly rates).
- **Breakdown** by projects, clients or tags.
- **Per day** as bars.
- **Export this period** as CSV (for Excel), JSON, iCal or PDF timesheet. “Share” sends the file to another app,
  “Save” stores it in a folder.

The **PDF timesheet** contains clock-in, clock-out, break and working time with projects for each day, plus a
summary with target, actual and balance, and signature lines. You set the name on it under
*Options → Data & export*.

## Projects

<img src="../images/en/projects.png" width="240" align="right" alt="Projects">

Three tabs:

- **Projects:** name, color, client, hourly rate, billable yes/no and an optional **external ID**
  (e.g. ticket number or cost center, sent along to integrations). You can **archive** projects you no longer
  use; they disappear from the selection, their entries stay. When you **delete** a project, its entries are kept
  but lose the project. If TMetric is connected, there is also the field **TMetric project**.
- **Clients:** are assigned to projects and summarized in reports.
- **Tags:** are created automatically when you enter them on entries (comma-separated).

Each list has a **search field** at the top. For projects it searches the name, client and external ID, otherwise
the name. Case and accents don't matter ("muller" finds "Müller"), and with several words all of them must match.
Switching tabs clears the search.

<br clear="right">

### Send to

Once connections are set up (TMetric, own server, webhook, broadcast, Nextcloud calendar), the project dialog shows
**Send to** with one checkbox per enabled connection. Unless you change it, your own server, calendars, webhooks
and broadcasts get all projects except private ones.

- **Deselecting:** If entries may already be there, tikr asks: **Remove there** or **Keep there**. tikr no longer
  touches kept entries there. Webhooks and broadcasts cannot delete anything; tikr only reports to them that the
  entries were deleted.
- **Selecting:** **Future ones only** or **Existing ones too**.
- **Per connection** (on its settings page): which projects it gets without a checkbox of their own – projects
  created in tikr, projects from TMetric, private ones (off by default) and entries without a project. For TMetric
  itself: whether new projects are sent.
- **TMetric:** A newly set up connection sends only projects that also exist in TMetric, plus entries without a
  project. Existing connections stay as they are.
- **Per entry:** When editing, you can override the project default.

Backup and device sync are not affected and always contain everything.

### Private projects

<img src="../images/en/today-private.png" width="240" align="right" alt="Today with private time">

The **Private** switch in the project dialog makes a project private, e.g. for house, garden or volunteering.

- Private time does **not** count towards the daily target, overtime or legal breaks.
- **Today** shows it as a thin inner ring and a line below. While it runs, the big number stays your work time.
- **Reports, PDF and exports** show work time only. Under *Reports* you can include private time; target and balance
  stay work time. Exporting all data under *Options* always contains everything.
- Private projects are **never sent to TMetric**. Other connections only get them if you switch that on for the
  connection or the project.
- When a project becomes private, its previous checkboxes are dropped. If entries are already at a destination, tikr
  asks: **Remove there** or **Keep there**.

<br clear="right">

## Widget, quick settings tile and notification

<img src="../images/en/widget-large.png" width="300" alt="Widget">

- **Widget:** Place the tikr widget on your home screen. It adapts to its size:
  - **small** (1 row high): time, project and a button for clock in/clock out
  - **medium** (2 rows): plus daily target and break; the line “Today … of …” appears if there is enough height
  - **large** (3 rows or 4×2): plus your most recently used projects to switch directly, two rows if there is
    enough height

  Buttons and project fields are at least 48 dp high. Private time is shown as a second, dark green bar below the
  working time. It follows the theme chosen in the app and the system colors.
- **Quick settings tile “Clock in/out”:** Add it in the Android quick settings via “Edit”. One tap clocks you in
  or out.
- **Notification:** shows the running time with the buttons “Break” and “Clock out”. You can turn it off under
  *Options → Appearance*.

## Options

The overview shows one line per section with its current state.

| Section | Contents |
|---|---|
| **Working time** | Target hours per week, workdays, add statutory breaks (German Working Hours Act (ArbZG § 4)), minimum duration for timer entries, reminders, days without target |
| **Connections** | Nextcloud, TMetric, calendars, own server, project overview, webhooks and broadcasts, control by other apps, “Add connection”, notification about lasting problems |
| **Appearance** | Theme (System, Light, Dark), system colors, language, notification for the running timer, decimal hours, accessibility |
| **Data & export** | Export all data (CSV, JSON, iCal, PDF), name on reports, [local backup](#local-backup) |
| **About tikr** | “Support tikr” (Ko-fi, GitHub Sponsors), “New in version …”, license, source code, privacy policy, report a problem (e-mail with diagnostic report, fully visible beforehand), version and device ID, [update check](#updates) |

**Connections** lists every link to another service:

| Item | Contents |
|---|---|
| **Nextcloud** | Connection, calendar, monthly reports, backup, events as work time → [Nextcloud](nextcloud.md) |
| **TMetric** | Connection, project mapping, import timers and entries → [TMetric](tmetric.md) |
| **Calendars** | Events as work time from device calendars, CalDAV accounts and Nextcloud → [Calendars](#calendars) |
| **Own server** | One or more [tikr servers](server.md) with address and token, connection test, open web interface |
| **Project overview** | Load shared projects and send their time, one at most → [Project overview](overview.md) |
| **Webhooks and broadcasts** | Each integration with its switch and status, resend failed transfers → [Integrations](interfaces.md) |
| **Control by other apps** | Command list and token for Tasker and similar apps → [Integrations](interfaces.md#command-intents-in) |
| **Add connection** | Choice of Nextcloud, TMetric, calendars, own server, Webhook / REST, Android broadcast, project overview |

Nextcloud and TMetric each have a collapsed **Advanced** section for rarely used settings.

<img src="../images/en/connections.png" width="240" alt="Connections page">

**Issues:** When a connection isn't working, a card at the top of Options lists all open problems, and a red
number on the “Options” tab shows how many there are. Tapping a line opens the affected connection directly.
These count as problems:

- transfers that failed permanently or could not be delivered for more than 24 hours
- an invalid sign-in, e.g. an expired TMetric token or a revoked Nextcloud app password
- Nextcloud sync or calendar fetch failing for more than a day
- TMetric projects without a counterpart
- an app crash (see below)

Short network outages and transfers that are still being retried don't count. Once a problem is fixed, it
disappears on its own.

<img src="../images/en/options-issues.png" width="240" alt="Options with issues card and number on the tab">

**Notify about lasting problems** (under *Connections*, off by default): tikr checks every three hours and shows
an Android notification when a connection problem has lasted more than a day. You get only one notification per
problem; tapping it opens Options.

**Decimal hours:** Under *Options → Appearance* you can show times as 1.75 h instead of 1:45 h (off by default).
This applies to Today, entries, reports, widget, quick settings tile and PDF. Totals are calculated from the exact
times and rounded afterwards, so rounded single values do not always add up exactly to the total. The running clock
and time input stay unchanged. CSV always contains decimal hours.

**Reminders:** Under *Options → Working time*, all off by default:

- *Still clocked in after a long time:* after 4 to 16 hours of presence (breaks and project switches count).
- *Forgot to clock out:* at a set time if you are still clocked in. If you clock in after that time, you are
  reminded the next day.
- *Forgot to clock in:* on workdays at a set time if nothing has been tracked that day. There is no reminder on
  [days without target](#today).

The notification offers *Clock out* and *Continue* (remind again in one hour), or *Clock in*. It has its own channel
in the Android settings. Android may delay reminders by a few minutes, longer in battery saver mode.

**Language:** tikr is available in German, English, Spanish, French, Italian, Dutch, Polish, Portuguese, Turkish,
Ukrainian and Chinese (Simplified and Traditional). “System default” follows the system language. On Android 13
and later, you can also choose the language in the app's Android settings. Date and number formats, PDF and
exports follow the selected language.

**Theme:** “System” follows the device's light or dark mode. On Android 12 and later, “System colors” uses the
colors from your wallpaper instead of the tikr colors.

<img src="../images/en/today-dark.png" width="240" alt="Dark theme">

**Accessibility:** Under *Options → Appearance → Accessibility*, free of charge:

- **Color vision:** “Standard”, “Red-green safe” or “Blue-yellow safe”. The safe variants replace the colors for
  “reached”/“plus”, errors and pause with colors that remain distinguishable with that color vision deficiency
  (e.g. blue instead of green, orange instead of red). This also applies to the stop button in the widget.
  New projects then get colors from a color-safe palette; existing projects keep their color.
- **Large text:** tikr follows the Android font size up to 200 %. From 130 % on, buttons and tiles are stacked.
  In the widget, text only grows as far as its size allows (130 % at most).
- **High contrast:** pure black and white, stronger text and outlines around cards and buttons; also in the widget.
- **Vibration:** short vibration when you clock in (one short), clock out (two short), start a break (one long), end a break (long, then short) and switch projects (three very short) – in the app, the widget, the notification and the quick tile. Off by default. If touch vibration is turned off in Android, tikr does not vibrate either. Tasker commands and timers taken over from TMetric never vibrate.
- **Symbols:** Regardless of these settings, tikr always shows the meaning as a symbol as well, e.g. ✓ in the
  ring when the daily target is reached and ▲/▼ for the balance.

These settings are included in the local backup.

**Screen reader (TalkBack):** tikr reads times as words (“7 hours 5 minutes” instead of “7:05 h”), reads rows as
one sentence (e.g. project, time range, note and duration of an entry), marks headings for quick navigation and
labels all icon buttons, including in the widget. The ring on Today is read as one sentence; the running clock is
not announced every second.

**Animations:** If “Remove animations” is turned on in Android settings, tikr skips its own animations (ring,
transitions between pages and buttons).

### Calendars

Under *Options → Connections → Calendars* you choose which calendars have their events
[suggested as work time](nextcloud.md#events-as-work-time). This is the only place where calendars are selected;
several sources can be combined:

- **Nextcloud:** the calendars of your connected Nextcloud, including shared or read-only ones. If Nextcloud is not
  connected, a tap takes you to the sign-in.
- **Calendars on this device:** every calendar set up on the phone, e.g. Google, Outlook/Exchange or via DAVx⁵.
  tikr asks once for the “Calendar” permission and only reads. If a device calendar is the same as a Nextcloud
  calendar (e.g. via DAVx⁵), it is greyed out here with “Fetched via Nextcloud”, so no event appears twice.
- **CalDAV accounts:** e.g. iCloud (`https://caldav.icloud.com` with an app-specific password), mailbox.org
  (`https://dav.mailbox.org`), Posteo (`https://posteo.de:8443`), Fastmail (`https://caldav.fastmail.com`), Synology,
  Radicale or Baïkal. Enter server address, user name and password, tap **Find calendars**, select calendars and
  **Save**. The calendars are discovered automatically from the server address.

**For all calendars** the same period, exclusion keywords and fetch interval apply. If one source
fails, e.g. because a server is unreachable, the suggestions from the others still arrive; the error shows up in
the issues card. Each suggestion shows which calendar it comes from.

The selection of device calendars stays on the device. CalDAV accounts including the password are only added to the
local backup if you ask for it, and then [encrypted](#connections-in-the-backup).

<img src="../images/en/calendars.png" width="240" alt="Calendars page">

**Crash report:** If the app has crashed, the report appears in the issues card at the top of Options. With
“Share report” you can send it, e.g. to the developers.

## Local backup

Under *Options → Data & export* you save everything important to a file, without Nextcloud. Use it to take your data
to a new phone or to switch between the GitHub version and a later Play Store version.

- **Create backup:** Choose a location in the Android file dialog, e.g. Downloads, Google Drive or the Nextcloud app.
  The file is called e.g. `tikr-backup-2026-12-20.json`.
- **Restore backup:** Choose the file. tikr first shows when and with which version the backup was created, how many
  entries, projects and clients it contains and which period it covers. Then you choose:
  - **Merge:** The backup is combined with the data on the device; the newer change wins. Existing entries are kept.
  - **Replace:** Entries, projects, clients and assignment rules on the device are deleted first (with a
    confirmation). A timer that is currently running is kept. If [Nextcloud sync](nextcloud.md#backup-and-sync) is
    on, deleted data may come back from there.
  - **Apply settings** (checkbox, on by default): target hours, workdays, break rules, minimum duration,
    reminders, appearance including accessibility, language, update check and name on reports.

| In the backup | Not in the backup |
|---|---|
| Clients, projects, tags, entries, deletions, days without target | Device calendars: the selection only applies to the phone it was made on |
| Assignment rules, accepted and dismissed event suggestions | A running timer – the backup might be restored weeks later |
| Settings (see above) | Device ID, delivery queue |
| Links to TMetric and the TMetric project mapping | |
| **If you like, encrypted:** [connections and credentials](#connections-in-the-backup) | |

**No duplicate entries:** Restored entries are not sent to TMetric, webhooks or the calendar. tikr also remembers
which TMetric entry belongs to which tikr entry. As soon as you connect the same TMetric account in the new app –
before or after restoring – these links and any missing project mappings are applied. If you later edit an old
entry, the existing TMetric entry is updated instead of a new one being created. Calendar events and webhooks
recognize their entries by the entry ID anyway.

**Versions:** A backup from a newer tikr version can be restored as long as the file format has not changed
fundamentally; data the older version does not know yet is skipped, and the preview tells you so. If the format
cannot be read, tikr rejects the file with a message instead of reading it halfway.

### Connections in the backup

With **Include connections and credentials** (off by default, visible once a connection is set up), the file also
contains Nextcloud, TMetric, the project overview, own servers, webhooks, broadcasts, CalDAV accounts and the token for
commands from other apps, including passwords and tokens.

- **Create:** You choose a password with at least 12 characters. **tikr does not store it.** Without the password, the
  connections cannot be restored; the other data can.
- **Restore:** Enter the password and tap **Decrypt**. tikr shows each connection with its address. Check them, because
  this is where your times are sent, and uncheck what you do not need. Connections that already exist on the device
  stay unchanged.
- **Still using the old device:** Both then send with the same credentials. Revoking them affects both.

The encryption is AES-256-GCM; the key is derived from the password (PBKDF2-HMAC-SHA256, 600,000 rounds). Anyone who has
the file can guess as often as they like, so use a long password that you do not use anywhere else.

**Everything else in the file is not encrypted**, including clients, projects and notes. Keep it as safe as other
personal data.

## Updates

F-Droid and Google Play report new versions themselves. If you installed the APK from GitHub, tikr looks for a new
release once a day. If there is one, a hint appears on **Today** with **Download** (opens the release page in the
browser) and **Hide** (applies to this version only). If notifications for hints are on, you also get a notification.

Under **Options → About tikr** you can see the result of the last check, check right away, turn the check off or
also report pre-releases. tikr only reads the public release list on GitHub. GitHub sees your IP address, but no data
from tikr. tikr does not download or install the APK itself.

If tikr was installed by a store or by [Obtainium](https://github.com/ImranR98/Obtainium), it does not check itself.

## Offline first

tikr stores everything in a database on your phone and needs no account. Every change is put in a queue for the
connected services and delivered as soon as there is a network connection. The app shows failed transfers; you can
resend them under *Options → Connections*.
