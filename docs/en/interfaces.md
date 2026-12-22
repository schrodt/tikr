**English** · [Deutsch](../de/interfaces.md)

# Integrations

The app has three ways out and one way in:

| Direction | Channel | What for |
|---|---|---|
| out | **Webhook / REST** | Every event via HTTP to a URL: your own server, n8n, Make, Zapier, Home Assistant, tool APIs |
| out | **Android broadcast** | Events to apps on the device (Tasker, Automate, MacroDroid) |
| out | **Nextcloud, TMetric, project overview** | separate pages: [Nextcloud](nextcloud.md), [TMetric](tmetric.md), [project overview](overview.md) |
| out | **Export** | CSV, JSON or iCal via the share menu or as a file |
| in | **Command intents** | Other apps start or stop the timer or create entries |

You set up webhooks and broadcasts under *Options → Connections → Add connection*. Any number of them can be active at the same time,
each with its own event filter and its own [choice of projects](app.md#send-to). Set up the [tikr server](server.md) under *Options → Connections → Own server*.

## Reliability

Every change to an entry writes an event to an outbox in the same database transaction. A background job
(WorkManager) delivers it:

- Per integration, in the order the events were created. If one event gets stuck, the later ones wait behind it.
- Temporary errors (network, HTTP 408/425/429/5xx) are retried with increasing delays
  (30 s, 1 min, 2 min … at most 6 h). If the receiver cannot be reached, the event waits as long as needed.
  If it keeps answering with a server error such as 500, tikr gives up after 25 attempts.
- Redirects: with 301 and 302, only an empty request would reach the target. tikr reports this as a permanent error and
  names the new address (exception: Google Apps Script). 307 and 308 work.
- Permanent errors (other 4xx, e.g. 400/401/404) are marked as *failed* and can be resent in
  the settings.
- Every event has a fixed `event_id` (also sent as the `Idempotency-Key` header). Receivers should use it to
  detect duplicate deliveries; the included server does that.

## Event format (schema version 1)

```json
{
  "schema_version": 1,
  "event_id": "5b0c7c2e-…",
  "event": "entry.created",
  "occurred_at": "2026-12-01T10:00:00+01:00",
  "device_id": "a3f1…",
  "app_version": "1.0.0",
  "entry": {
    "id": "e1",
    "start": "2026-12-01T08:00:00+01:00",
    "end": "2026-12-01T10:00:00+01:00",
    "timezone": "Europe/Berlin",
    "local_date": "2026-12-01",
    "break_seconds": 600,
    "breaks": [{ "start": "2026-12-01T09:00:00+01:00", "end": "2026-12-01T09:10:00+01:00" }],
    "duration_seconds": 6600,
    "running": false,
    "paused": false,
    "billable": true,
    "note": "Home page concept",
    "tags": ["Meeting", "Remote"],
    "project": {
      "id": "p1",
      "name": "Website",
      "color": "#1F5F8B",
      "client": { "id": "c1", "name": "Client A" },
      "hourly_rate": 90.0,
      "external_ref": "JIRA-42"
    },
    "created_at": "2026-12-01T08:00:00+01:00",
    "updated_at": "2026-12-01T10:00:00+01:00",
    "send_to_tmetric": null
  }
}
```

- `event`: `timer.started` (clock in), `timer.stopped` (clock out), `pause.started`, `pause.ended`,
  `entry.created`, `entry.updated`, `entry.deleted`, `test` (only via “Send test”).
- `paused` is `true` while a break is running; `break_seconds` contains the breaks so far
  (topped up to the statutory minimum break when clocking out, if enabled).
- `breaks` lists the stamped breaks with start and end. Breaks without a time (entered by hand or topped up to the
  statutory minimum) only count in `break_seconds`, so the list can be shorter or empty.
- For `entry.deleted`, `entry` contains the last state before deletion. The event is also sent if the entry still
  exists in tikr but should no longer go to this destination; project, note and tags are then missing.
- `duration_seconds` is the net time (without breaks); `null` while the timer is running (`end` is then `null`).
- `updated_at` is suitable for “last state wins” in case events arrive in a different order.
- `project.external_ref` is a free-form field per project, e.g. ticket number, cost center or the
  project ID in the target system.

## Webhook

By default, the complete event is sent as JSON via `POST`. Headers sent along:

| Header | Content |
|---|---|
| `X-ZE-Event` | Event type |
| `X-ZE-Event-Id`, `Idempotency-Key` | `event_id` |
| `Authorization` | `Bearer <token>`, if a token is set |
| `X-ZE-Timestamp`, `X-ZE-Signature` | if an HMAC secret is set (see below) |
| custom | any additional headers, e.g. `X-Api-Key: …` (values may contain placeholders) |

### Verifying the signature

`X-ZE-Signature = "sha256=" + hex(HMAC_SHA256(secret, X-ZE-Timestamp + "." + body))`

```python
import hmac, hashlib, time
def valid(secret: bytes, ts: str, sig: str, body: bytes) -> bool:
    if abs(time.time() - int(ts)) > 300:
        return False
    mac = hmac.new(secret, ts.encode() + b"." + body, hashlib.sha256).hexdigest()
    return hmac.compare_digest("sha256=" + mac, sig)
```

### Custom templates (for other tools)

If a target system expects a different format, you can enter a template with placeholders for URL, headers and
body. For common cases, the app has ready-made templates (compact JSON, chat message,
form).

| Placeholder | Example |
|---|---|
| `{{event}}`, `{{event_id}}`, `{{device_id}}` | `entry.created` |
| `{{entry.id}}`, `{{entry.note}}`, `{{entry.start}}`, `{{entry.end}}` | any field by its path |
| `{{entry.project.name}}`, `{{entry.project.client.name}}`, `{{entry.project.external_ref}}` | nested |
| `{{entry.tags}}` | `Meeting, Remote` |
| `{{entry.duration_minutes}}`, `{{entry.duration_hours}}` | `110`, `1.83` |
| `{{entry.start_date}}`, `{{entry.start_time}}`, `{{entry.end_time}}`, `{{entry.start_epoch}}` | `2026-12-01`, `08:00` |
| `{{entry.project_name}}`, `{{entry.client_name}}` | empty instead of missing if there is no project |
| `{{json:path}}` | value as a JSON literal: number, `null`, `"text"`, `["a","b"]` |
| `{{payload}}` | complete event as JSON |

Values are escaped to suit where they are used: JSON-safe in a JSON body (for the part between
quotes), URL-encoded in a form body and in the URL. Unknown placeholders become empty.

Example for a system that expects minutes and a reference:

```json
{
  "ticket": {{json:entry.project.external_ref}},
  "date": "{{entry.start_date}}",
  "minutes": {{json:entry.duration_minutes}},
  "comment": "{{entry.note}}"
}
```

## Android broadcast (out)

Action (configurable): `app.tikr.EVENT`. Optionally only to one package.

Extras: `event`, `event_id`, `entry_id`, `start`, `end`, `running` (boolean), `duration_seconds`,
`duration_minutes` (both long, `-1` while running), `project`, `project_id`, `client`, `note`, `tags`
(comma-separated), `payload` (complete event as JSON).

**Tasker:** Profile → Event → System → *Intent Received* → Action `app.tikr.EVENT`.
The extras are then available as `%event`, `%project`, `%duration_minutes` and so on.

## Command intents (in)

Send them as a **broadcast** with the package `app.tikr` (since Android 8, implicit broadcasts are not delivered
to manifest receivers; without a package set, the command does not arrive).

| Action | Effect |
|---|---|
| `app.tikr.action.START_TIMER` | Starts a timer (a running one is stopped first) |
| `app.tikr.action.STOP_TIMER` | Stops the running timer |
| `app.tikr.action.TOGGLE_TIMER` | Stops if one is running, otherwise starts |
| `app.tikr.action.TOGGLE_PAUSE` | Starts or ends a break in the running entry |
| `app.tikr.action.ADD_ENTRY` | Creates a finished entry |

| Extra | Type | Meaning |
|---|---|---|
| `project` | String | Project name or ID; unknown names are created as a project |
| `note` | String | Note |
| `tags` | String | comma-separated |
| `billable` | Boolean/String | overrides the project default |
| `token` | String | Required if a token is set in the settings |
| `start`, `end` | String | `ADD_ENTRY` only: ISO 8601 (`2026-12-01T08:00`, with or without offset), `HH:mm` (today) or epoch ms |
| `break_minutes` | String/Int | `ADD_ENTRY` only |

**Tasker:** Action *System → Send Intent*: Action `app.tikr.action.START_TIMER`, Extra
`project:Website`, Package `app.tikr`, Target *Broadcast Receiver*.

**adb (for testing):**

```bash
adb shell am broadcast -a app.tikr.action.START_TIMER -p app.tikr --es project "Website" --es note "Daily"
adb shell am broadcast -a app.tikr.action.STOP_TIMER -p app.tikr
adb shell am broadcast -a app.tikr.action.ADD_ENTRY -p app.tikr \
  --es start 09:00 --es end 12:30 --es break_minutes 15 --es project "Website"
```

You set the token for commands under *Options → Connections → Control by other apps* (“Generate token”).
If it is empty, tikr accepts commands from any app on the device, so a token is recommended.
If it is missing after a restore from the Android backup, tikr rejects commands until you enter it again.

## Export

Under *Reports → Export this period* and *Options → Data & export* you get:

| Format | Contents |
|---|---|
| CSV | one row per entry, semicolon-separated, for Excel; column names in the app language |
| JSON | entries with projects, clients and tags |
| iCal | each entry as an event, e.g. for importing into a calendar |
| PDF | timesheet with daily overview, summary and signature lines |
