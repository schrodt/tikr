**English** · [Deutsch](../de/server.md)

# Server

The tikr server is optional. It receives the app's events, stores the entries in an SQLite database and
provides:

- a **web interface** with entries, totals and filters,
- a **printable report**, also as PDF,
- a **REST API** for your own analyses and other programs,
- a **CSV export**.

You still edit in the app; the server is a copy of your times.

<img src="../images/en/web.png" alt="The server's web interface">

## Installation with Docker

Every release publishes a ready-made image: `ghcr.io/schrodt/tikr-server:<version>`, for final versions
(not for pre-releases such as `0.8.0-rc1`) also as `:latest`,
for amd64 and arm64.

1. Generate a token, e.g. with `openssl rand -hex 32`.
2. Create a `docker-compose.yml`:

   ```yaml
   services:
     tikr:
       image: ghcr.io/schrodt/tikr-server:0.6.0   # fixed version recommended
       restart: unless-stopped
       ports:
         - "8000:8000"
       environment:
         ZE_API_TOKEN: "your-token"
         # ZE_HMAC_SECRET: ""   # optional, see below
       volumes:
         - ./data:/data
   ```

3. Start: `docker compose up -d`
4. Check: `http://<server>:8000/health` returns `{"status":"ok","version":"0.6.0",…}`.

The database is stored in the mounted folder (`./data/zeiterfassung.db`). For a backup, it is enough to back up
this file.

### TrueNAS Scale (24.10 and later)

1. Under *Datasets*, create a dataset, e.g. `tank/apps/tikr`.
2. *Apps → Discover Apps → ⋮ → Install via YAML*, name `tikr`, paste the block above and change the volume to
   `/mnt/tank/apps/tikr:/data`.
3. Save; TrueNAS starts the server.

The “Version 1.0.0” shown in TrueNAS is assigned by TrueNAS itself for custom apps. `/health` and the web
interface show the real version.

### Build it yourself

```bash
cd server
cp .env.example .env        # enter ZE_API_TOKEN
docker compose up -d --build
```

Without Docker (Python 3.12):

```bash
cd server
python -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
ZE_API_TOKEN=secret uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## Settings

| Variable | Meaning |
|---|---|
| `ZE_API_TOKEN` | **Required.** Token for the app, web interface and API |
| `ZE_HMAC_SECRET` | Optional. If set, the server only accepts events with a valid signature; the same secret goes into the app |
| `ZE_MAX_SKEW_S` | Allowed clock skew for signed events in seconds (default 300) |
| `ZE_DB_PATH` | Path of the database (in the image `/data/zeiterfassung.db`) |

## Connect the app

1. In the app, open *Options → Connections → Own server → Add server*.
2. **Address:** `http://<server>:8000` (or `https://…` behind a reverse proxy). The app adds the path `/api/v1/events` itself.
3. **Token:** the token from `ZE_API_TOKEN`.
4. Tap **Test connection**: the app checks that a tikr server answers at the address and accepts the token, and shows
   the server version. Nothing is stored in the process. Then tap **Save**.

You can add several servers, e.g. one for work and one for private use; each initially gets all
projects except private ones. You choose which ones on the server page or [per project](app.md#send-to).
**Open web interface** opens the server's page in the browser. Event filter, HMAC signature and custom headers of a
saved server are under **Edit as webhook**. Webhooks that already pointed to `…/api/v1/events` appear under
*Own server* automatically.

From now on, every change goes to the server. If it cannot be reached, the app waits and sends later.
The server does not automatically receive entries created before the setup; it only sees them once you
change them in the app.

## Web interface

Open `http://<server>:8000/` in your browser and sign in with the token.

- **Period:** this or last week, this or last month, or a custom range.
- **Filters:** client, project, billable only. They apply to everything on the page and to the CSV download.
- **Key figures:** working time, number of entries, billable amount and when the app last sent something.
- **Totals** by project, client, day or tag, **Entries** as a table and the most recently received
  **events**.
- **Language:** follows the browser, can be switched at the top right (12 languages). Light or dark follows the
  device.

The token stays in the browser, either for the session only or permanently with “Stay signed in”. “Sign out”
deletes it.

### Report

**Report** creates a timesheet for the selected period and filters: header with period and name,
key figures, projects with hours, rate and amount, daily overview, individual entries and
signature lines. You can deselect the daily overview, entries and signatures. **Print / save as PDF** opens
the print dialog; choose “Save as PDF” there. Running timers are not counted.

<img src="../images/en/web-report.png" alt="Report">

## API

All paths except `/health` require `Authorization: Bearer <ZE_API_TOKEN>`. At `http://<server>:8000/docs` you can
try out all requests in the browser.

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/health` | Health check and version |
| `POST` | `/api/v1/events` | Accept an event from the app (idempotent via `event_id`, “last state wins”) |
| `GET` | `/api/v1/entries?from=YYYY-MM-DD&to=…&project=…&client=…&billable=true\|false&include_deleted=false` | Entries |
| `GET` | `/api/v1/reports/summary?from=…&to=…&group_by=project\|client\|day\|tag` (+ `project`, `client`, `billable`) | Totals (finished entries only) |
| `GET` | `/api/v1/export.csv?from=…&to=…` (+ `project`, `client`, `billable`, `lang`) | CSV for Excel (`lang=de` German, otherwise English) |
| `GET` | `/api/v1/projects` | Projects and clients from the stored entries |
| `GET` | `/api/v1/events?limit=50` | Most recently received raw events (troubleshooting) |

Example:

```bash
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8000/api/v1/reports/summary?from=2026-12-01&to=2026-12-31&group_by=project"
```

The event format is described under [Integrations](interfaces.md#event-format-schema-version-1).

## Updates

- **Fixed version** (recommended): Change the version number in the YAML, e.g. `:0.6.0` → `:0.6.1`, and save.
  That way you always know what is running.
- **`latest`:** Docker does not download an image again just because there is a newer one on GitHub. Either run
  `docker pull ghcr.io/schrodt/tikr-server:latest` first, or add `pull_policy: always` to the YAML and restart the
  container.

After the update, `/health` shows the new version. Your data is kept.

## Security

- Without HTTPS, the token and your times travel across the network unencrypted. Only run the server on your own
  network, via a VPN (e.g. WireGuard or Tailscale) or behind a reverse proxy with HTTPS (e.g. Caddy or Traefik).
- Do not expose the port to the internet without protection.
- Use a long, random token.
- The server runs without root privileges: as the owner of the data folder or, if that is root, as user 10001. In that
  case it takes ownership of the folder and the database at startup. If this is not possible, it keeps running as root
  and logs a note.
