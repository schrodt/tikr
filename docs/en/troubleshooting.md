**English** · [Deutsch](../de/troubleshooting.md)

# FAQ

## App

**A short entry has disappeared.**
Timer entries below the minimum duration (default 1 minute) are discarded when you stop or switch projects. You
set the duration under *Options → Working time*; 0 turns this off.

**The update cannot be installed (“App not installed”).**
- From 0.4.1 or older: These versions had a different package ID. New versions are installed next to them,
  see [Getting started](getting-started.md#updates).
- APKs you build yourself are signed with a different key than the release APKs. Android then rejects the update.
  Either uninstall the self-built app (back up your data first with a [local backup](app.md#local-backup) or the Nextcloud backup) or stick to one
  variant.

**The app crashed.**
At the top of *Options* there is a card with the crash report. With “Share report” you can send it, e.g.
as an issue in the repository.

**Error “CLEARTEXT communication … not permitted”.**
Older versions did not allow connections without HTTPS. Since 0.5.1, `http://` addresses work; update the
app.

**After moving to a new phone, the connections no longer send anything.**
For security reasons, credentials are not in the Android backup, and only in the local backup if you
[included them encrypted](app.md#connections-in-the-backup). Otherwise, enter the tokens, HMAC secrets and custom
headers of your connections again and sign in to Nextcloud again.

**After moving to a new phone, tikr rejects commands from Tasker.**
The token for commands is not in the Android backup. So that not every app can send commands afterwards, tikr rejects them
until you enter a token again under *Options → Connections → Control by other apps* or choose “Allow without token”.

**A webhook reports a redirect.**
The address redirects, and your times would get lost on the way. Enter the new address from the message – often only
`https://` is missing – and resend the failed transfers.

**A project's times do not reach a connection.**
Check the boxes under [Send to](app.md#send-to) in the project. Private projects never go to TMetric, and to other
connections only if you switch that on.

## Nextcloud

**No suggestions come from the calendar.**
- Is a calendar selected under *Events as work time*?
- Only **past** events within the configured time range are suggested (default 14 days).
- All-day, cancelled, declined and “free” events and events with an exclusion keyword are
  skipped.
- Dismissed suggestions do not come back.
- Android may delay fetching in the background. Opening the app and tapping “Fetch” fetch immediately.

**A calendar is missing from the selection.**
tikr shows all calendars your Nextcloud account can see, including shared ones. If one is missing, check in
Nextcloud whether it is shared with your account, then disconnect and reconnect Nextcloud in tikr.

## TMetric

**An entry in TMetric was shortened or has disappeared.**
TMetric does not allow overlaps. If tikr sent a time that overlaps an existing entry, TMetric shortens or
replaces it. Track any period of time in one place only.

**No timer is running in TMetric, even though one is running in tikr.**
- Is the project excluded from sending, or does it have no match in TMetric?
- Was the phone offline at the start? tikr only starts the timer in TMetric if the start event is at most 15
  minutes old. The finished entry is still sent after you stop.

**A timer started in TMetric does not appear in tikr.**
The switch “Follow timers from TMetric” must be turned on. When the app is closed, tikr only checks about every
15 minutes.

## Server

**`http://<server>:8000/` shows “Not Found”.**
An image older than 0.5.3 is running. See [Updates](server.md#updates).

**TrueNAS always shows version 1.0.0.**
TrueNAS assigns this number to custom apps. `/health` and the web interface show the actual version.

**`latest` does not bring a new version.**
`latest` only points to final versions, not to pre-releases. Docker also does not download an existing image again. Use a fixed version or set `pull_policy: always`, see
[Updates](server.md#updates).

**The image cannot be downloaded (“denied” or “unauthorized”).**
The package on ghcr.io is private. In the GitHub repository, set the visibility to “Public” under
*Packages → tikr-server → Package settings*, or store credentials for `ghcr.io`.

**The app reports an error when sending to the server.**
- `401`: The token in the app and `ZE_API_TOKEN` do not match.
- No connection: Can the phone reach the server (same network, VPN)? Open `http://<server>:8000/health` in the
  phone's browser.
- Under *Options → Connections*, each integration shows the last error and the number of pending or
  failed transfers.
