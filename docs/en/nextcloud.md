**English** · [Deutsch](../de/nextcloud.md)

# Nextcloud

tikr uses your Nextcloud for four things, which you turn on individually:

| Feature | What happens |
|---|---|
| **Write entries to calendar** | Every finished entry appears as an event; changes and deletions are applied too |
| **Save monthly reports** | PDF and CSV timesheets for the current and the previous month are saved to a folder |
| **Backup & sync** | All projects and entries are stored as a file in your Nextcloud; a second device picks them up |
| **Events as work time** | Past events from selected calendars appear in tikr as suggestions |

## Connect

1. Open *Options → Connections → Nextcloud* and enter the **Server address**, e.g. `https://cloud.example.de`.
2. Tap **Sign in with browser** and confirm the access in Nextcloud.
   Alternatively, tap **Enter app password instead**: username and an app password from
   *Nextcloud → Personal settings → Security → Create new app password*.

tikr stores only this app password. You can revoke it in Nextcloud at any time; it is not included in the
Android backup. Servers without HTTPS (`http://…`) also work, but you should only use them on your own network or
via VPN. The app warns you about this.

## Write entries to calendar

Under **Write entries to calendar**, choose a calendar or create a new one with **Create own calendar “Working
hours”**.

- Finished entries appear as events with project, client, note, tags and break in the description.
  Running entries only appear after you stop them.
- Changes and deletions in tikr are applied too. Changes to the event in Nextcloud do not flow back.
- **Transfer existing entries** (under *Advanced*) writes all existing entries at once.

## Monthly reports and backup

Both are stored in the **Folder** (default `tikr`, can be changed under *Advanced*):

- **Save monthly reports:** `<folder>/Reports/` with PDF and CSV timesheets for the current and the previous
  month, updated every 6 hours.
- **Backup & sync between devices:** all data in `<folder>/zeiterfassung-daten.json`.

### Backup and sync

- Sync runs every 6 hours, when the app starts and when you tap **Sync now**.
- tikr downloads the file, merges it with its own data and uploads the result. For each entry, project, client
  and tag, the most recent change wins. Deleted items stay deleted and do not come back from another device.
- **New phone:** Install tikr, connect it to the same Nextcloud and the same folder, turn on “Backup & sync between
  devices” and sync. All your data is back.
- **Not included in the backup** are settings: calendar selection, assignment rules, TMetric, webhooks, target
  hours and break rules need to be set up again on a new device. The [local backup](app.md#local-backup) includes
  rules, settings and TMetric links.

The file is readable JSON (`clients`, `projects`, `tags`, `entries`, `tombstones`) and is also suitable for your
own analyses.

## Events as work time

You choose which calendars suggest events under *Options → Connections →* [Calendars](app.md#calendars); on the
Nextcloud page, **Choose calendars** takes you there. It lists the Nextcloud calendars, including shared or
read-only ones, together with calendars on the device and from other CalDAV providers. Past events from them appear
as suggestions on the Today screen.

- **Accept** creates an entry with start, end and the title as note. **Dismiss** hides the event permanently.
  **Accept all with project** accepts all suggestions that already have a project assigned.
- If a suggestion overlaps an existing entry, tikr points this out.
- If an event that is still open changes, the suggestion adapts. If it is deleted or cancelled, it disappears.
  Accepted entries no longer change with the event.
- tikr recognizes events it has written to the calendar itself and does not suggest them again.

**Skipped** are all-day events, cancelled events, declined invitations, events marked as “free” and events with
an **exclusion keyword** in the title or as a category (default: `privat`, can be changed on the *Calendars* page).

**When events are fetched:**
- every time you open the app (at most once per minute),
- in the background at the interval set in **Fetch in background** (15 minutes to once a day, default 6 hours;
  Android may delay this in battery saver mode),
- when you open the suggestions, after you change the calendar selection and when you tap **Fetch**.

Events from the last 7, 14, 30 or 60 days are read (**Time range** on the *Calendars* page). Nextcloud delivers
recurring events as individual occurrences.

### Assignment rules

tikr automatically assigns a project to suggestions:

1. **Learned:** When you accept an event with a project, tikr remembers this for events with exactly that title.
2. **Your own rules** under **Assignment rules**: a keyword and a project. tikr searches the title, location,
   description and categories. If several rules match, the longest keyword wins.

The rules only apply on the device where you set them up.

## Technical details

| Feature | Protocol | Target |
|---|---|---|
| Calendar | CalDAV `PUT`/`DELETE` | `/remote.php/dav/calendars/<user>/<calendar>/<entry-id>.ics`, UID `<entry-id>@zeiterfassung` |
| Monthly reports | WebDAV `PUT` | `<folder>/Reports/Timesheet YYYY-MM.pdf` and `.csv` |
| Backup & sync | WebDAV `GET`/`PUT` with `If-Match` | `<folder>/zeiterfassung-daten.json` |
| Events as work time | CalDAV `REPORT` (calendar-query with `expand`) | selected calendars, read-only |

- Internally, the calendar is an integration just like a webhook: same queue, retries and status display.
- During sync, tikr only uploads if the file has not changed since it was read (`If-Match`); otherwise tikr reads
  it again and merges again.
- tikr recognizes declined invitations by an attendee with your Nextcloud email address and
  `PARTSTAT=DECLINED`, cancelled ones by `STATUS:CANCELLED`, and “free” by `TRANSP:TRANSPARENT`.
