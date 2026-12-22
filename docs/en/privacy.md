**English** · [Deutsch](../de/privacy.md)

# Privacy policy for tikr

Last updated: 22 Dec 2026

tikr is a time tracking app for Android. This policy applies to the app from Google Play, GitHub and F-Droid. The
optional tikr server is operated by you and is not covered by this policy.

## Controller

Alexander Schrodt
Universitätsplatz 12, 34130 Kassel, Germany
Email: tikr@alexschrodt.de

## In short

- tikr needs **no account** and contains **no ads, no tracking and no analytics**.
- All data stays **on your device**. The developer does not receive any data from the app.
- Data only leaves your device for services **you set up yourself**, and only goes there.

## What data tikr processes

On your device, tikr stores:

- **Time entries:** start, end, breaks, project, note, tags, “billable”
- **Projects, clients and tags**, e.g. names, colors, hourly rates
- **Settings**, e.g. daily target, design, language
- **Credentials of the connections** you set up, e.g. Nextcloud app password, TMetric token, webhook addresses and
  keys
- **A random device ID** generated on first start. It is only used to tell entries from several devices apart when
  syncing and does not identify you or your device.

## Sharing with services you set up

Only when you set up a connection does tikr send data directly to that service:

| Connection | What is sent | Recipient |
|---|---|---|
| Nextcloud | time entries as calendar events, reports as files, backup and sync data; reading the selected calendars | your Nextcloud |
| Calendars (CalDAV) | reading the selected calendars only | your CalDAV provider |
| Project overview | time entries of shared projects with note and person identifier; reading the project list | the address you entered |
| TMetric | time entries and running timers; reading projects, entries and timers | TMetric (Devart) |
| Webhooks and own server | events about time entries including project, note, tags and device ID | the address you entered |

Processing by these services is governed by their own privacy policies. tikr transfers data encrypted (HTTPS)
unless you enter an unencrypted address (http://) yourself, e.g. for a server in your home network.

## Checking for new versions (GitHub APK only)

The APK from GitHub reads the public release list on GitHub (`api.github.com`) once a day. GitHub learns your IP
address and that the request comes from tikr; no data from the app is sent. You can turn the check off under
**Options → About tikr**. The Google Play version does not check itself.

## Permissions

- **Internet and network state:** for the connections above.
- **Notifications:** the running timer and, if turned on, hints about connection problems and reminders to clock
  in or out.
- **Run at startup:** to schedule enabled reminders again after a restart.
- **Read calendar:** only if you select device calendars for working time suggestions. tikr only reads the selected
  calendars and never changes them.
- **Vibration:** only if you turn it on under accessibility.

## Files, export and backup

tikr only creates PDF, CSV, JSON, iCal and backup files when you ask it to, and saves or shares them where you choose
in the Android dialog. Backups contain no credentials.

If Android backup is on, Android saves tikr's data to your Google account. Passwords, tokens, HMAC secrets and custom
headers are excluded; enter them again after a restore. Webhook addresses are included, even if they contain a key, as is the
token for commands from other apps, which is only valid on the device.

## Links to other sites

Under “About tikr”, links lead to GitHub (license, source code) and, in the GitHub and F-Droid version, to Ko-fi and
GitHub Sponsors. They only open in the browser when you tap them; the policies of those sites then apply.

## Retention and deletion

Data stays on your device until you delete it in the app or uninstall tikr. Data already sent to a service you set
up is deleted there.

## Your rights

Since the developer receives no data from the app, all data is under your control. For privacy questions, contact the
controller at the address above. You also have the right to lodge a complaint with a data protection supervisory
authority.

## Changes

If the way tikr handles data changes, this policy will be updated. The current version is always available at
https://github.com/schrodt/tikr/blob/main/docs/en/privacy.md.
