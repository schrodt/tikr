<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/tikr-lockup-on-dark.svg">
  <img src="docs/brand/tikr-lockup.svg" alt="tikr" height="48">
</picture>

**English** · [Deutsch](README.de.md)

# tikr

**Time tracking for Android that takes your data where you need it.**

[![Version](https://img.shields.io/github/v/release/schrodt/tikr?include_prereleases&label=Version&color=5FFF00&labelColor=141414)](https://github.com/schrodt/tikr/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-5FFF00?labelColor=141414)](LICENSE)
[![Sponsor](https://img.shields.io/badge/Sponsor-%E2%9D%A4-5FFF00?logo=githubsponsors&logoColor=white&labelColor=141414)](https://github.com/sponsors/schrodt)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-%E2%98%95-5FFF00?logo=kofi&logoColor=white&labelColor=141414)](https://ko-fi.com/schrodt)

tikr tracks working hours with a single tap, works completely offline and passes your times on to other services:
to your Nextcloud, to TMetric, via webhook to any tool, or to a small server of your own with a web interface.

<img src="docs/images/en/overview.png" alt="Today, Entries, Reports and Options">

## Features

- **Clock in and out** with breaks, daily target, weekly balance and statutory minimum breaks
- **Projects, clients and tags** with hourly rates; switch projects with one tap
- **Private projects and days without target:** don't count towards the daily target; **reminders** to clock in and out
- **Add and edit entries** afterwards, **reports** per week, month or year
- **PDF timesheets** and export as CSV, JSON or iCal; **local backup** as a file
- **Widget** in three sizes, **quick settings tile** and a notification with the running time
- **Nextcloud:** entries in your calendar, monthly reports as files, backup and sync between devices, events
  suggested as work time
- **Calendars:** suggest events from device calendars (Google, Outlook, DAVx⁵) and CalDAV accounts (e.g. iCloud,
  mailbox.org) as work time
- **TMetric:** send entries and running timers, import projects, entries and timers
- **Project overview:** load a team's shared projects and send back only their time
- **Choose per project where times are sent**, with exceptions for single entries
- **Integrations:** webhooks with custom templates and signatures, Android broadcasts, control via Tasker
- **Issues in one place:** connection problems at the top of Options and as a number on the tab, optionally as a
  notification
- **Server (optional):** web interface with filters, printable report, REST API, Docker image
- **12 languages**, light and dark theme, system colors, colors for color vision deficiency, high contrast, TalkBack
- **Offline first:** no sign-up, all data on your phone, transfers are caught up later

## Quick start

### App

1. Go to [Releases](https://github.com/schrodt/tikr/releases) and download `tikr-<version>.apk` from the latest release on your phone.
2. Open it and allow the installation (Android 8.0 or newer).
3. Set your target hours under *Options → Working time*, then start on **Today** with **Clock in**.

tikr tells you on **Today** when a new release is out. For automatic updates, add
`https://github.com/schrodt/tikr` in [Obtainium](https://github.com/ImranR98/Obtainium).

More: [Getting started](docs/en/getting-started.md)

### Server (optional)

```yaml
# docker-compose.yml
services:
  tikr:
    image: ghcr.io/schrodt/tikr-server:latest
    restart: unless-stopped
    ports:
      - "8000:8000"
    environment:
      ZE_API_TOKEN: "long-random-token"   # e.g. openssl rand -hex 32
    volumes:
      - ./data:/data
```

Run `docker compose up -d`, then open `http://<server>:8000/` and sign in with the token. In the app, enter address and token
under *Options → Connections → Own server → Add server*.

More, including TrueNAS: [Server](docs/en/server.md)

## Documentation

| | |
|---|---|
| [Getting started](docs/en/getting-started.md) | Installation, setup, updates |
| [Using the app](docs/en/app.md) | All screens, widget and options |
| [Nextcloud](docs/en/nextcloud.md) | Calendar, reports, backup, events as work time |
| [TMetric](docs/en/tmetric.md) | Sending, project mapping, importing |
| [Project overview](docs/en/overview.md) | Shared team projects, interface definition |
| [Integrations](docs/en/interfaces.md) | Webhooks, broadcasts, intents, event format |
| [Server](docs/en/server.md) | Installation, web interface, report, API |
| [FAQ](docs/en/troubleshooting.md) | Common problems and solutions |
| [Development](docs/en/development.md) | Building, testing, releases, translations |
| [Privacy](docs/en/privacy.md) | What data tikr processes and where it goes |

## Contributing

Bug reports and ideas are welcome as issues, improvements as pull requests. Development happens in a private
repository; merged pull requests appear here with the next version. How to build and test the app and the server is described under
[Development](docs/en/development.md). The app's translations were machine-generated; improvements from native
speakers are especially welcome.

## Support

tikr is free and has no ads. If you like the app, you can support its development through
[GitHub Sponsors](https://github.com/sponsors/schrodt) or [Ko-fi](https://ko-fi.com/schrodt).

## License

tikr is licensed under the [MIT License](LICENSE).
The name and logo “tikr” are not part of it: please do not use them for your own product.
