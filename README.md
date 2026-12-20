<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/tikr-lockup-on-dark.svg">
  <img src="docs/brand/tikr-lockup.svg" alt="tikr" height="48">
</picture>

# tikr

Android-App zur Zeiterfassung mit frei konfigurierbaren Schnittstellen, plus ein kleiner selbst gehosteter
Server, der die Zeiten entgegennimmt.

```
android/   Android-App (Kotlin, Jetpack Compose, Room, WorkManager)
server/    Empfangs-Server (Python, FastAPI, SQLite, Docker)
docs/      Schnittstellen-Referenz
```

## Funktionen

- **Ein- und Ausstempeln**: „Kommen“, „Pause/Weiter“, „Gehen“ auf dem Heute-Bildschirm mit Fortschrittsring,
  Wochenübersicht und Saldo. Gesetzliche Mindestpausen (ArbZG § 4: 30 min ab 6 h, 45 min ab 9 h) werden beim
  Ausstempeln auf Wunsch ergänzt. Projekt und Notiz sind optional, Projektwechsel mit einem Tipp.
- **Benachrichtigung, Widget und Schnellkachel**: laufende Zeit mit „Pause“ und „Gehen“ in der Benachrichtigung,
  ein Homescreen-Widget und eine Kachel in den Schnelleinstellungen. Das Widget passt sich der Größe an:
  klein (Zeit und Kommen/Gehen), mittel (dazu Tagessoll und Pause), groß (dazu die zuletzt genutzten Projekte
  zum direkten Wechseln). Es folgt dem in der App gewählten Design (System/Hell/Dunkel, Systemfarben).
- **Sprachen**: Deutsch, Englisch, Spanisch, Französisch, Italienisch, Niederländisch, Polnisch, Portugiesisch,
  Türkisch, Ukrainisch sowie Chinesisch (vereinfacht und traditionell). Auswahl unter Optionen → Darstellung,
  ab Android 13 auch in den Android-Einstellungen; Datums- und Zahlenformate, PDF und Exporte folgen der Sprache.
  Neue Sprachen: Ordner `values-xx/` ergänzen und in `Lang.SUPPORTED` sowie `res/xml/locales_config.xml` eintragen.
- **Manuelle Einträge**: nachtragen und bearbeiten, Pausen, über Mitternacht
- **Projekte, Kunden, Tags**: Farben, Stundensätze, abrechenbar ja/nein, externe Kennung, Archivieren
- **Auswertungen**: Woche/Monat/Jahr, Ist/Soll/Überstundensaldo, Verteilung nach Projekt, Kunde oder Tag,
  Tagesbalken, abrechenbarer Betrag
- **PDF-Stundenzettel**: Monatsbericht mit Kommen/Gehen/Pause je Tag, Tagessaldo, Zusammenfassung und
  Unterschriftszeilen (Name in den Einstellungen)
- **Nextcloud** (Anmeldung im Browser per Login-Flow oder mit App-Passwort):
  - Kalender (CalDAV): jeder abgeschlossene Eintrag als Termin; Änderungen und Löschungen werden nachgezogen
  - Dateien (WebDAV): PDF- und CSV-Stundenzettel für den aktuellen und den Vormonat im Ordner `tikr/Berichte`
  - Termine als Arbeitszeit: vergangene Termine aus gewählten Kalendern erscheinen als Vorschläge auf dem
    Heute-Bildschirm; Projektzuordnung über Stichwort-Regeln und aus bestätigten Vorschlägen gelernt
  - Backup & Abgleich: alle Daten in `tikr/zeiterfassung-daten.json`; ein zweites Gerät übernimmt sie,
    Änderungen beider Geräte werden zusammengeführt (neueste Änderung gewinnt, Löschungen bleiben gelöscht)
- **TMetric**: Einträge landen in deinem TMetric-Konto (API-Token), mit Projektzuordnung und Tags; ein laufender Timer läuft dort mit, und in TMetric gestartete Timer kann tikr übernehmen;
  Änderungen und Löschungen werden nachgezogen. Projekte lassen sich von der Übertragung ausnehmen, einzelne
  Einträge abweichend ein- oder ausschließen. Projekte und Kunden lassen sich per Knopf aus TMetric übernehmen
- **Schnittstellen** (beliebig viele, mit Ereignisfilter):
  - Webhook/REST mit Bearer-Token, HMAC-Signatur, eigenen Headern und Body-Vorlagen
  - Android-Broadcasts für Tasker und Co.
  - Export als CSV (Excel), JSON, iCal oder PDF, über Teilen-Menü oder als Datei
  - Steuerung von außen: Timer starten/stoppen, Pause, Einträge anlegen per Intent
- **Offline zuerst**: Alles wird lokal gespeichert. Ereignisse gehen über einen Ausgang mit Wiederholung, es geht
  also nichts verloren, wenn gerade kein Netz da ist.

Details zu Formaten, Headern, Platzhaltern und Intents: [docs/SCHNITTSTELLEN.md](docs/SCHNITTSTELLEN.md)

## Neue Version veröffentlichen

Eine neue Version entsteht automatisch, sobald es auf GitHub einen Tag mit Versionsnummer gibt (`0.2.0` oder
`v0.2.0`). Am einfachsten: *Releases → Draft a new release*, Tag `0.2.0` eintippen, „Publish release“. Der
Workflow `.github/workflows/release.yml` führt die Tests aus, baut die APK mit dieser Versionsnummer und hängt
`tikr-0.2.0.apk` samt Prüfsumme an das Release. Tags mit Bindestrich (`0.2.0-beta.1`, `v0.5.0-rc1`) werden
als Vorabversion markiert. Ein vorhandener Tag lässt sich unter *Actions → Release → Run workflow* nachbauen.

Damit Updates sich über die vorige Version installieren lassen, muss jede APK mit demselben Schlüssel signiert
sein. Einmalig einen Schlüssel erzeugen und unter *Settings → Secrets and variables → Actions* hinterlegen:

```bash
keytool -genkeypair -keystore tikr.jks -alias tikr -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 tikr.jks   # Ausgabe als Secret TIKR_KEYSTORE_BASE64
```

Weitere Secrets: `TIKR_KEYSTORE_PASSWORD`, `TIKR_KEY_ALIAS` (hier `tikr`), optional `TIKR_KEY_PASSWORD`. Die Datei
`tikr.jks` und das Passwort sicher aufbewahren: Geht der Schlüssel verloren, lassen sich keine Updates mehr
installieren. Ohne Secrets wird mit einem Wegwerf-Schlüssel signiert; das Release weist dann darauf hin.

Lokal funktioniert dasselbe über Umgebungsvariablen (`TIKR_KEYSTORE_FILE` usw.) und `-PappVersion=0.2.0`.

## Gitea

Die Workflows unter `.github/workflows` laufen auch mit Gitea Actions (Gitea liest diesen Ordner, solange es
kein `.gitea/workflows` gibt). Server-Adresse und Token kommen aus dem Kontext des Laufs; fehlt dem Runner das
Android SDK, wird es installiert. Releases legt `.github/scripts/publish-release.sh` über die Gitea-API an.

**Spiegeln (GitHub bleibt Haupt-Repository):** In Gitea *Neue Migration → Git* bzw. *GitHub*, Adresse
`https://github.com/schrodt/tikr.git`, GitHub-Token mit Leserecht, „Dieses Repository wird ein Mirror“ anhaken.
Das Repository nutzt SHA-256; Gitea übernimmt das beim Spiegeln selbst. Gitea führt in gespiegelten Repositories
**keine Actions** aus – gebaut und veröffentlicht wird in dieser Phase weiter auf GitHub.

**Umstellen auf Gitea als Haupt-Repository:**
1. Spiegel in ein normales Repository umwandeln (*Einstellungen → Mirror-Einstellungen → In normales Repository
   umwandeln*) oder ein leeres Repository mit Objektformat **sha256** anlegen und `git push --mirror` ausführen.
2. Actions für das Repository einschalten (*Einstellungen → Einheiten → Actions*).
3. Secrets anlegen: `TIKR_KEYSTORE_BASE64`, `TIKR_KEYSTORE_PASSWORD`, `TIKR_KEY_ALIAS` (wie auf GitHub, derselbe
   Schlüssel, sonst lassen sich Updates nicht installieren). Darf das Token des Laufs keine Releases anlegen,
   zusätzlich `RELEASE_TOKEN` (persönliches Token mit Schreibrecht auf das Repository).
4. Der Runner braucht Docker (für den Nextcloud-Testdienst), etwa 4 GB RAM und Zugriff auf github.com (Actions),
   dl.google.com (Android SDK) und die Maven-/Gradle-Server.
5. Release anlegen wie gewohnt: Tag `v0.5.0` o. ä. → APK und Prüfsumme hängen nach dem Lauf am Release.

## App bauen

Voraussetzungen: Android Studio (Ladybug oder neuer) oder JDK 17+ mit Android SDK (Plattform 35).

```bash
cd android
./gradlew assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # Unit-, Datenbank- und UI-Tests (Robolectric)
```

Die Nextcloud-Tests laufen gegen eine echte Nextcloud und werden übersprungen, wenn keine erreichbar ist:

```bash
docker run -d --name nc -p 80:80 -e SQLITE_DATABASE=nc -e NEXTCLOUD_ADMIN_USER=admin \
  -e NEXTCLOUD_ADMIN_PASSWORD=admin-pass-123 -e NEXTCLOUD_TRUSTED_DOMAINS=localhost nextcloud:30-apache
NC_URL=http://localhost NC_USER=admin NC_PASSWORD=admin-pass-123 ./gradlew testDebugUnitTest
```

Installation aufs Handy: `adb install app/build/outputs/apk/debug/app-debug.apk` oder die APK aufs Gerät
kopieren und öffnen (Installation aus unbekannten Quellen erlauben).

Mindestversion: Android 8.0 (API 26).

## Server betreiben

Bei jeder neuen Version veröffentlicht der Workflow „Server-Image“ ein fertiges Image als
`ghcr.io/schrodt/tikr-server:<version>` und `:latest` (für amd64 und arm64). Nach dem ersten Lauf unter
github.com → Profil → *Packages* → `tikr-server` → *Package settings* die Sichtbarkeit auf „Public“ stellen,
sonst braucht jeder Host Zugangsdaten für ghcr.io.

Mit Docker Compose:

```yaml
services:
  tikr:
    image: ghcr.io/schrodt/tikr-server:latest
    restart: unless-stopped
    ports:
      - "8000:8000"
    environment:
      ZE_API_TOKEN: "geheimes-token"   # z. B. mit: openssl rand -hex 32
      # ZE_HMAC_SECRET: ""             # optional, Signatur der Webhooks
    volumes:
      - ./data:/data
```

Prüfen: `curl http://localhost:8000/health` – die Antwort enthält auch die laufende Server-Version (`"version": "0.5.4"`), die außerdem oben in der Weboberfläche und unter `/docs` steht. Die Datenbank liegt im eingebundenen Ordner (`/data`).

**TrueNAS Scale (ab 24.10):** Ein Dataset anlegen, z. B. `tank/apps/tikr`, dann *Apps → Discover Apps → ⋮ →
Install via YAML* und den Block oben einfügen, mit `/mnt/tank/apps/tikr:/data` als Volume. Die dort angezeigte „Version 1.0.0“ vergibt TrueNAS selbst für eigene Apps; die tatsächliche Version zeigen `/health` und die Weboberfläche.

Selbst bauen statt das fertige Image zu nehmen:

```bash
cd server
cp .env.example .env           # ZE_API_TOKEN setzen
docker compose up -d --build
```

Für den Betrieb im Internet einen Reverse-Proxy mit HTTPS davor setzen (z. B. Caddy oder Traefik), oder den
Server nur über VPN erreichbar machen.

In der App: *Optionen → Erweitert → Webhook / REST*, Vorlage „Eigener Server“ wählen, URL
`https://dein-server.de/api/v1/events` und das Token als Bearer-Token eintragen, optional das HMAC-Geheimnis,
dann „Test senden“.

**Weboberfläche:** Im Browser `http://<server>:8000/` öffnen und mit dem Token anmelden. Sie zeigt Einträge,
Summen nach Projekt, Kunde, Tag oder Schlagwort, den abrechenbaren Betrag und die zuletzt empfangenen
Ereignisse, mit Zeitraumwahl, Filtern (Kunde, Projekt, nur abrechenbar) und CSV-Download. „Bericht“ erzeugt
daraus einen druckfertigen Stundennachweis (Projekte mit Stunden und Betrag, Tagesübersicht, Einträge, optional
Name und Unterschriftszeilen), der sich über den Druckdialog als PDF speichern lässt. Sie ist nur zum Ansehen; bearbeitet wird in der App. Das Token
bleibt im Browser (nur für die Sitzung, oder mit „Angemeldet bleiben“ dauerhaft). Alle Abfragen lassen sich
außerdem unter `/docs` ausprobieren.

Ohne Docker:

```bash
cd server
python -m venv .venv && . .venv/bin/activate
pip install -r requirements-dev.txt
pytest
ZE_API_TOKEN=geheim uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## Architektur (App)

```
ui/           Compose-Bildschirme (Heute, Einträge, Berichte, Projekte, Optionen, Nextcloud)
data/         Room-Datenbank, TimeRepository (alle Änderungen + Outbox in einer Transaktion)
integration/  Ereignisformat, Vorlagen, Webhook-/Broadcast-Konnektoren, Zustellung, Befehlsempfänger
export/       CSV, JSON, iCal, PDF-Stundenzettel
domain/       Auswertungen, gesetzliche Pausen, Stundenzettel
timer/        Benachrichtigung, Homescreen-Widget, Schnellkachel
nextcloud/    Login-Flow, CalDAV-/WebDAV-Client, Kalender-Schnittstelle, Backup & Abgleich
sync/         Datenstand (Snapshot) und Zusammenführen mehrerer Geräte
```

Neue Schnittstellen-Typen (z. B. eine direkte Anbindung an ein bestimmtes Tool) implementieren das Interface
`Connector` (`integration/ConnectorApi.kt`) und werden in `ConnectorFactory` registriert.

## Lizenz

tikr steht unter der [Apache License 2.0](LICENSE). Hinweise zum Urheber stehen in [NOTICE](NOTICE).
Die Lizenz erlaubt nicht, Name und Logo „tikr“ als eigene Marke zu verwenden (Abschnitt 6 der Lizenz).
