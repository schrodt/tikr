**English** · [Deutsch](../de/README.md)

# tikr – Documentation

tikr consists of two parts:

- **Android app:** tracks working hours, stores everything on your phone and passes the times on to other services.
- **Server (optional):** receives the times from the app, stores them in a database and shows them in a web
  interface with a printable report. The app also works without it.

## Contents

| Page | What it covers |
|---|---|
| [Getting started](getting-started.md) | Install the app, set your working time, track your first time, updates |
| [Using the app](app.md) | Today, Entries, Reports, Projects, widget, Options, export and PDF |
| [Nextcloud](nextcloud.md) | Calendar, monthly reports, backup and sync, events as work time |
| [Project overview](overview.md) | Load shared projects, send only their time, interface definition |
| [TMetric](tmetric.md) | Send times to TMetric, import timers and entries from TMetric |
| [Integrations](interfaces.md) | Webhooks, Android broadcasts, control via intent, event format |
| [Server](server.md) | Installation with Docker or TrueNAS, web interface, report, API |
| [FAQ](troubleshooting.md) | Common problems and how to solve them |
| [Development](development.md) | Building, testing, releases, Gitea, code structure, translations |
| [Privacy](privacy.md) | Privacy policy of the app |

## Where your data lives

```mermaid
flowchart LR
    App["Android app<br/>local database, works offline"]
    App --> NC["Nextcloud<br/>calendar, files, backup, events"]
    App --> TM["TMetric<br/>time entries"]
    App <--> OV["Project overview<br/>shared team projects"]
    App --> WH["Webhooks and broadcasts<br/>n8n, Home Assistant, Tasker …"]
    App --> SRV["tikr server<br/>database, web interface, report"]
```

All connections start from the app. If a service is down or the phone is offline, the change waits in a queue and
is delivered later.
