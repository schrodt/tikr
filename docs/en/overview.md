# Project overview

A project overview provides a team's **shared projects** and collects **only their time**. It never learns about your
own or private projects.

## Setting it up

*Options → Connections → Add connection → Project overview*

| Field | Meaning |
|---|---|
| Address | base address, `https://` only |
| Access token | one per person |
| Person | identifier sent with every entry, e.g. the Nextcloud user name (suggested). Without it nothing is sent; entries wait. |

## What the app does with it

- Shared projects appear without typing and are marked “Shared …”. Name and client cannot be changed on the phone,
  the color can. Inactive projects can no longer be selected; old entries stay.
- Per entry you choose the **order line** (already set if exactly one is active) and the **type of time**.
- Types allowed without a project (e.g. *internal*) can also be given to entries without a project.
- Shared projects go to **TMetric** only if you tick it under *Send to* in the project.
- The list is loaded on setup and then every 6 hours, and keeps working offline.

## Interface definition

All requests carry `Authorization: Bearer <access token>`.

### `GET {address}/projects`

```json
{
  "projects": [
    {
      "number": "26P9999",
      "name": "Example project",
      "client": "Example customer",
      "active": true,
      "defaultType": "sales",
      "lines": [ { "id": "26P9999-1", "name": "Consulting", "active": true } ]
    }
  ],
  "types": [
    { "id": "customer", "labels": { "de": "Kunde", "en": "Customer" }, "withoutProject": false },
    { "id": "sales",    "labels": { "de": "Vertrieb", "en": "Sales" } },
    { "id": "internal", "labels": { "de": "Intern", "en": "Internal" }, "withoutProject": true },
    { "id": "travel",   "labels": { "de": "Reise", "en": "Travel" } }
  ],
  "defaultType": "customer",
  "daysOff": [ "2027-01-01" ]
}
```

| Field | Required | Meaning |
|---|---|---|
| `projects` | yes | If missing, tikr keeps the last list. An empty list `[]` archives all shared projects. |
| `projects[].number`, `name` | yes | The number is the stable identifier. |
| `projects[].client`, `active`, `lines`, `defaultType` | no | `active` defaults to `true`. `defaultType` overrides for this project. |
| `types[]` | no | `labels` per language (`de`, `en` …); otherwise English, otherwise the `id`. |
| `defaultType` | no | common default |
| `daysOff` | no | this person's [days without target](app.md#today), date only. A choice made by hand wins. |

A project missing from a later list counts as inactive. Unknown fields are ignored.

### `POST {address}/events`

One event per request, `Content-Type: application/json`, with `Idempotency-Key` set to the event ID.

```json
{
  "event": "entry.created",
  "id": "8c0f…",
  "person": "alex",
  "project": "26P9999",
  "line": "26P9999-1",
  "type": "customer",
  "start": "2027-01-04T09:00:00+01:00",
  "end": "2027-01-04T10:55:00+01:00",
  "breakSeconds": 600,
  "note": "Weekly meeting",
  "updatedAt": "2027-01-04T10:56:12+01:00"
}
```

- `event`: `entry.created`, `entry.updated` or `entry.deleted`.
- `project` and `line` can be `null`: `project` for time without a project, `line` if none is chosen.
- A deletion carries only `event`, `id`, `person` and `updatedAt`.
- Running timers and breaks are not sent, only finished entries. Hourly rates are never sent.

**Rules for the receiver**

- `id` stays the same for an entry. **`entry.updated` with an unknown `id` must create the entry**; `entry.deleted`
  with an unknown `id` is ignored.
- The same event may arrive again (same `id` and `updatedAt`).
- `2xx` counts as delivered. On `408`, `425`, `429`, `5xx` and without network, tikr retries later, in the original
  order. Other errors (e.g. `401`) are permanent; later events continue.
- tikr does not follow redirects (`3xx`) but reports them as an error.
