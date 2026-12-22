**English** · [Deutsch](../de/tmetric.md)

# TMetric

tikr can send times to [TMetric](https://tmetric.com) and import them from there:

- send finished entries with project, note, tags and “billable”, including changes and deletions
- run a matching timer in TMetric
- import projects and clients as well as finished entries from TMetric (at the push of a button)
- optionally pick up timers started in TMetric automatically

## Connect

1. In TMetric, create a token under *My profile → Get new API token*. It is valid for one year; a new one
   invalidates the old one.
2. In tikr, open *Options → Connections → TMetric*, enter the token and tap **Connect**. tikr loads your account, time zone and
   projects.
3. Tap **Save**.

It does not matter how you sign in on the TMetric website (including company SSO, e.g. with Microsoft). If you
have access to several TMetric accounts, choose the right one under *Advanced*.

> **Tip:** Try tikr with a separate test account first before you connect your company account.

## Import projects

**Import projects from TMetric** shows your active TMetric projects with their client. You choose which ones tikr
should create:

- tikr creates missing clients and recognizes existing ones by name.
- Each new project is mapped to its TMetric project right away; “billable” is taken over.
- Projects that already exist are grayed out (same name and same or no client, or already mapped).

The import only runs when you tap the button. Later changes in TMetric are not applied; you fetch new projects
with the same button.

## Project mapping

Each tikr project is mapped to a TMetric project, in this order:

1. the fixed mapping in **Project mapping** (or in the project's **TMetric project** field),
2. the project's external ID, if it contains a TMetric project ID (optionally with the prefix `tmetric:`),
3. a TMetric project with the same name (if there are several, the one with a client of the same name wins).

tikr shows **projects without a TMetric project** in the TMetric settings and in the Options overview. Under
*Advanced* you decide what happens to their entries:

- **send without project** (default for connections set up before 0.8.0): the project name is put at the start of the
  note, or
- **don't send** until the project is mapped (default for new connections). tikr still sends single projects if you check them in the project under
  [Send to](app.md#send-to).

**Projects archived in TMetric:** If a mapped project is archived in TMetric, TMetric rejects all entries on it.
tikr therefore checks whether the mapped projects can still be booked once a day in the background, when sending
(at most every six hours) and when you open the TMetric settings. If one is archived, a notice appears in the Options overview, and the TMetric
settings show a card with two options:

- **Archive in tikr:** the project also disappears from the selection in tikr.
- **Remove mapping:** the setting for projects without a TMetric project then applies to it.

If a transfer still fails, the message reads "Project "…" is archived in TMetric". tikr does not take the start
and end dates of TMetric projects into account; TMetric accepts entries outside that period.

tikr does not create projects or clients in TMetric. In many company accounts, only admins are allowed to do that.

## What gets sent

- Entries with note, tags (TMetric creates missing tags) and “billable”.
- Which projects go to TMetric is set per project under [Send to](app.md#send-to), or in the project mapping with
  **Don't send**.
- [Private projects](app.md#private-projects) never go to TMetric, shared projects from the
  [project overview](overview.md) only if you check them.
- When you edit an entry, **Send to TMetric** overrides this. If the switch is set back to the project default,
  the entry follows the default again. Entries that are not sent show a cloud icon in the lists.
- **Afterwards:** If you exclude a single entry (or move it into a deselected project), tikr deletes it in TMetric.
  If you deselect or select a whole project, tikr asks first.
- tikr never deletes entries imported from TMetric there when you deselect a project.
- **Send entries from the last 30 days** (under *Advanced*) sends existing entries afterwards.

**Times:** TMetric stores times to the minute in the time zone of your TMetric profile; tikr converts them. TMetric
has no breaks within an entry, so tikr splits the entry at stamped breaks: 8:00–17:00 with a break from 12:00 to 12:30
becomes 8:00–12:00 and 12:30–17:00. Breaks without a time (entered by hand or topped up to the statutory minimum) are
subtracted from the end. Entries across midnight are split.

## Running timer

When you start a timer in tikr, a timer runs in TMetric as well.

- Changes to the project or note are applied too.
- A break stops the timer in TMetric; after the break, a new one starts there.
- When you stop, the finished entry replaces these pieces.
- Safety rule: tikr only starts the timer in TMetric if the event is at most 15 minutes old and the timer has been
  running for at most 24 hours. Otherwise, e.g. after a longer time offline, only the finished entry is sent.

## Import from TMetric

### Follow timers from TMetric

A switch, off by default. tikr regularly asks TMetric for a running timer: every minute while the app is open,
otherwise about every 15 minutes.

- **Started in TMetric:** tikr starts a timer with the start time, note, tags and “billable” from TMetric. A
  running tikr timer ends at that time. If the matching project is missing, tikr creates it.
- **Project or note changed in TMetric:** is applied in tikr.
- **Stopped or deleted in TMetric:** tikr stops as well. A break in TMetric also ends the timer in tikr.

### Import entries from TMetric

**Import entries from TMetric** loads the finished entries of a period (this or last week, this or last month,
last 30 days). You choose which ones tikr creates.

- Entries that tikr already knows are not offered.
- Overlaps with existing tikr entries are marked red and not preselected.
- Imported entries stay linked to TMetric: if you change or delete them in tikr, exactly that entry is changed or
  deleted in TMetric.

Otherwise, tikr does not automatically pick up entries you track directly in TMetric.

## Important: overlaps

TMetric does not allow overlapping entries. If tikr sends a time that overlaps an existing TMetric entry, TMetric
shortens or replaces the existing entry. A timer from tikr stops a timer running in TMetric, e.g. from the browser
extension. So track any period of time in one place only.

## Technical details

- API: `https://app.tmetric.com/api/v3`, `Authorization: Bearer <token>`.
- When changing or deleting, tikr only removes those entries in TMetric that lie completely within the time
  segments tikr itself created for this entry. Other entries of the day are left untouched.
- The TMetric integration always receives all events; there is no event selection for it.
- In the event, a per-entry override is stored in `entry.send_to_tmetric` (`true`/`false`, `null` = default).
