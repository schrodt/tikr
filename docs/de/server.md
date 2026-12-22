[English](../en/server.md) · **Deutsch**

# Server

Der tikr-Server ist optional. Er nimmt die Ereignisse der App entgegen, speichert die Einträge in einer
SQLite-Datenbank und bietet:

- eine **Weboberfläche** mit Einträgen, Summen und Filtern,
- einen **Bericht zum Drucken** bzw. als PDF,
- eine **REST-API** für eigene Auswertungen und andere Programme,
- einen **CSV-Export**.

Bearbeitet wird weiterhin in der App; der Server ist eine Kopie deiner Zeiten.

<img src="../images/de/web.png" alt="Weboberfläche des Servers">

## Installation mit Docker

Bei jedem Release wird ein fertiges Image veröffentlicht: `ghcr.io/schrodt/tikr-server:<version>`, für fertige Versionen
(nicht für Vorabversionen wie `0.8.0-rc1`) auch als `:latest`, für amd64 und arm64.

1. Ein Token erzeugen, z. B. mit `openssl rand -hex 32`.
2. Eine `docker-compose.yml` anlegen:

   ```yaml
   services:
     tikr:
       image: ghcr.io/schrodt/tikr-server:0.6.0   # feste Version empfohlen
       restart: unless-stopped
       ports:
         - "8000:8000"
       environment:
         ZE_API_TOKEN: "dein-token"
         # ZE_HMAC_SECRET: ""   # optional, siehe unten
       volumes:
         - ./data:/data
   ```

3. Starten: `docker compose up -d`
4. Prüfen: `http://<server>:8000/health` liefert `{"status":"ok","version":"0.6.0",…}`.

Die Datenbank liegt im eingebundenen Ordner (`./data/zeiterfassung.db`). Für ein Backup reicht es, diese Datei zu
sichern.

### TrueNAS Scale (ab 24.10)

1. Unter *Datasets* ein Dataset anlegen, z. B. `tank/apps/tikr`.
2. *Apps → Discover Apps → ⋮ → Install via YAML*, Name `tikr`, den Block oben einfügen und das Volume auf
   `/mnt/tank/apps/tikr:/data` ändern.
3. Speichern; TrueNAS startet den Server.

Die in TrueNAS angezeigte „Version 1.0.0“ vergibt TrueNAS selbst für eigene Apps. Die echte Version zeigen `/health`
und die Weboberfläche.

### Selbst bauen

```bash
cd server
cp .env.example .env        # ZE_API_TOKEN eintragen
docker compose up -d --build
```

Ohne Docker (Python 3.12):

```bash
cd server
python -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
ZE_API_TOKEN=geheim uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## Einstellungen

| Variable | Bedeutung |
|---|---|
| `ZE_API_TOKEN` | **Pflicht.** Token für App, Weboberfläche und API |
| `ZE_HMAC_SECRET` | Optional. Ist es gesetzt, nimmt der Server nur Ereignisse mit gültiger Signatur an; dasselbe Geheimnis gehört in die App |
| `ZE_MAX_SKEW_S` | Erlaubte Zeitabweichung für signierte Ereignisse in Sekunden (Standard 300) |
| `ZE_DB_PATH` | Pfad der Datenbank (im Image `/data/zeiterfassung.db`) |

## App verbinden

1. In der App *Optionen → Verbindungen → Eigener Server → Server hinzufügen* öffnen.
2. **Adresse:** `http://<server>:8000` (bzw. `https://…` hinter einem Reverse-Proxy). Den Pfad `/api/v1/events` ergänzt die App selbst.
3. **Token:** das Token aus `ZE_API_TOKEN`.
4. **Verbindung testen** tippen: Die App prüft, ob unter der Adresse ein tikr-Server antwortet und ob er das Token annimmt,
   und zeigt die Server-Version. Dabei wird nichts gespeichert. Dann **Speichern**.

Du kannst mehrere Server eintragen, z. B. einen für die Arbeit und einen privaten; jeder bekommt zunächst alle Projekte außer den
privaten. Welche es sein sollen, wählst du beim Server oder [je Projekt](app.md#übertragen-an).
**Weboberfläche öffnen** öffnet die Seite des Servers im Browser. Ereignisfilter, HMAC-Signatur und eigene Header
stellst du bei einem gespeicherten Server unter **Als Webhook bearbeiten** ein. Webhooks, die schon vorher auf
`…/api/v1/events` zeigten, erscheinen automatisch unter *Eigener Server*.

Ab jetzt geht jede Änderung an den Server. Ist er nicht erreichbar, wartet die App und sendet später.
Einträge, die vor der Einrichtung entstanden sind, bekommt der Server nicht automatisch; er sieht sie erst, wenn du
sie in der App änderst.

## Weboberfläche

Im Browser `http://<server>:8000/` öffnen und mit dem Token anmelden.

- **Zeitraum:** diese oder letzte Woche, dieser oder letzter Monat oder frei wählbar.
- **Filter:** Kunde, Projekt, nur abrechenbar. Sie gelten für alles auf der Seite und für den CSV-Download.
- **Kennzahlen:** Arbeitszeit, Anzahl der Einträge, abrechenbarer Betrag und wann die App zuletzt etwas geschickt hat.
- **Summen** nach Projekt, Kunde, Datum oder Tag, **Einträge** als Tabelle und die zuletzt empfangenen
  **Ereignisse**.
- **Sprache:** folgt dem Browser, oben rechts umschaltbar (12 Sprachen). Hell oder dunkel folgt dem Gerät.

Das Token bleibt im Browser, nur für die Sitzung oder mit „Angemeldet bleiben“ dauerhaft. „Abmelden“ löscht es.

### Bericht

**Bericht** erzeugt einen Stundennachweis für den gewählten Zeitraum und die Filter: Kopf mit Zeitraum und Name,
Kennzahlen, Projekte mit Stunden, Stundensatz und Betrag, Tagesübersicht, einzelne Einträge und
Unterschriftszeilen. Tagesübersicht, Einträge und Unterschriften lassen sich abwählen. **Drucken / als PDF** öffnet
den Druckdialog; dort „Als PDF speichern“ wählen. Laufende Timer zählen nicht mit.

<img src="../images/de/web-report.png" alt="Bericht">

## API

Alle Pfade außer `/health` brauchen `Authorization: Bearer <ZE_API_TOKEN>`. Unter `http://<server>:8000/docs` lassen
sich alle Abfragen im Browser ausprobieren.

| Methode | Pfad | Zweck |
|---|---|---|
| `GET` | `/health` | Lebenszeichen und Version |
| `POST` | `/api/v1/events` | Ereignis der App annehmen (idempotent über `event_id`, „letzter Stand gewinnt“) |
| `GET` | `/api/v1/entries?from=YYYY-MM-DD&to=…&project=…&client=…&billable=true\|false&include_deleted=false` | Einträge |
| `GET` | `/api/v1/reports/summary?from=…&to=…&group_by=project\|client\|day\|tag` (+ `project`, `client`, `billable`) | Summen (nur abgeschlossene Einträge) |
| `GET` | `/api/v1/export.csv?from=…&to=…` (+ `project`, `client`, `billable`, `lang`) | CSV für Excel (`lang=de` deutsch, sonst englisch) |
| `GET` | `/api/v1/projects` | Projekte und Kunden aus den gespeicherten Einträgen |
| `GET` | `/api/v1/events?limit=50` | Zuletzt empfangene Rohereignisse (Fehlersuche) |

Beispiel:

```bash
curl -H "Authorization: Bearer <token>" \
  "http://localhost:8000/api/v1/reports/summary?from=2026-12-01&to=2026-12-31&group_by=project"
```

Das Format der Ereignisse steht unter [Schnittstellen](interfaces.md#ereignisformat-schema-version-1).

## Updates

- **Feste Version** (empfohlen): Im YAML die Versionsnummer ändern, z. B. `:0.6.0` → `:0.6.1`, und speichern.
  So weißt du immer, was läuft.
- **`latest`:** Docker lädt ein Image nicht neu, nur weil es auf GitHub ein neueres gibt. Entweder vorher
  `docker pull ghcr.io/schrodt/tikr-server:latest` ausführen oder im YAML `pull_policy: always` ergänzen und den
  Container neu starten.

Nach dem Update zeigt `/health` die neue Version. Die Daten bleiben erhalten.

## Sicherheit

- Ohne HTTPS gehen Token und Zeiten unverschlüsselt durchs Netz. Betreibe den Server nur im eigenen Netz, über ein
  VPN (z. B. WireGuard oder Tailscale) oder hinter einem Reverse-Proxy mit HTTPS (z. B. Caddy oder Traefik).
- Öffne den Port nicht ungeschützt ins Internet.
- Ein langes, zufälliges Token verwenden.
- Der Server läuft ohne root-Rechte: als Besitzer des Datenordners oder, wenn dieser root gehört, als Benutzer 10001.
  In diesem Fall übereignet er sich Ordner und Datenbank beim Start selbst. Geht das nicht, läuft er als root weiter
  und schreibt einen Hinweis ins Protokoll.
