[English](../en/development.md) · **Deutsch**

# Entwicklung

## Aufbau des Repositorys

```
android/   Android-App (Kotlin, Jetpack Compose, Room, WorkManager)
server/    Server (Python, FastAPI, SQLite, Docker)
docs/      Dokumentation (de, en), Bilder, Markenzeichen
.github/   Workflows für Tests, Releases und das Server-Image
```

## App bauen

Voraussetzungen: Android Studio (Ladybug oder neuer) oder JDK 17+ mit Android SDK (Plattform 37.2).

```bash
cd android
./gradlew assembleFossDebug    # APK: app/build/outputs/apk/foss/debug/app-foss-debug.apk
./gradlew testFossDebugUnitTest    # Unit-, Datenbank- und UI-Tests (Robolectric)
```

Die Nextcloud-Tests laufen gegen eine echte Nextcloud und werden übersprungen, wenn keine erreichbar ist:

```bash
docker run -d --name nc -p 80:80 -e SQLITE_DATABASE=nc -e NEXTCLOUD_ADMIN_USER=admin \
  -e NEXTCLOUD_ADMIN_PASSWORD=admin-pass-123 -e NEXTCLOUD_TRUSTED_DOMAINS=localhost nextcloud:30-apache
NC_URL=http://localhost NC_USER=admin NC_PASSWORD=admin-pass-123 ./gradlew testFossDebugUnitTest
```

Die TMetric-Tests laufen nur mit `TMETRIC_TOKEN` (Token eines **Testkontos**, nie eines echten Kontos). Sie legen
abgeschlossene Einträge in einer festen Woche im November 2025 an und räumen danach auf. `TIKR_SKIP_LIVE_TIMERS=1`
überspringt die Tests, die in TMetric echte laufende Timer starten.

Installation aufs Handy: `adb install app/build/outputs/apk/foss/debug/app-foss-debug.apk` oder die APK aufs Gerät
kopieren und öffnen (Installation aus unbekannten Quellen erlauben).

Mindestversion: Android 8.0 (API 26).

## Build-Varianten und Premium

Es gibt zwei Varianten mit derselben Paket-ID `app.tikr`:

| Variante | Für | Unterschied |
|---|---|---|
| `foss` (Standard) | GitHub, F-Droid | Ko-fi und GitHub Sponsors unter „Über tikr“, Unterstützen-Hinweis; Premium immer frei |
| `play` | Google Play | ohne Links zu anderen Bezahlwegen; Premium erst nach Kauf (Kauf folgt später) |

Tests laufen gegen `foss` (`testFossDebugUnitTest`); die CI übersetzt zusätzlich `play`. Ein App Bundle für Google
Play baut `./gradlew bundlePlayRelease`.

**Premium-Sperre:** Premium-Funktionen in `app.tikr.premium.PremiumFeature` eintragen, in der Oberfläche mit
`PremiumLock { … }` umschließen und in der Logik mit `container.premium.has(feature)` prüfen. Der Premium-Status
bleibt auf dem Gerät und kommt nicht ins Backup. Einrichtung des Play-Store-Eintrags: [Google Play](play-store.md).

**Absturzberichte lesbar machen:** Release-Builds sind mit R8 verkürzt. An jedem Release hängt die passende
Zuordnung (`tikr-<version>-mapping.txt.gz` für die APK, `…-mapping-play.txt.gz` für Google Play). Entpacken und mit
`retrace` aus dem Android SDK anwenden: `$ANDROID_HOME/cmdline-tools/latest/bin/retrace mapping.txt stacktrace.txt`.

## Server entwickeln

```bash
cd server
python -m venv .venv && . .venv/bin/activate
pip install -r requirements-dev.txt
pytest
ZE_API_TOKEN=geheim uvicorn app.main:app --reload --port 8000
```

Die Weboberfläche liegt in `server/app/web/` (HTML, CSS, JavaScript ohne Build-Schritt).

## Aufbau der App

```
ui/           Compose-Bildschirme (Heute, Einträge, Berichte, Projekte, Optionen, Nextcloud)
data/         Room-Datenbank, TimeRepository (alle Änderungen + Outbox in einer Transaktion)
integration/  Ereignisformat, Vorlagen, Webhook-/Broadcast-Konnektoren, Zustellung, Befehlsempfänger
export/       CSV, JSON, iCal, PDF-Stundenzettel
domain/       Auswertungen, gesetzliche Pausen, Stundenzettel
timer/        Benachrichtigung, Homescreen-Widget, Schnellkachel
nextcloud/    Login-Flow, CalDAV-/WebDAV-Client, Kalender-Schnittstelle, Terminvorschläge, Backup & Abgleich
tmetric/      TMetric-Client, Übertragung, Timer- und Einträge-Übernahme
overview/     Projektübersicht: Liste laden, Zeiten senden
calendars/    Termine aus Geräte- und CalDAV-Kalendern
backup/       lokales Backup als Datei
health/       Hinweise auf Verbindungsprobleme
update/       Suche nach neuen Versionen (nur foss)
premium/      Premium-Sperre
sync/         Datenstand (Snapshot) und Zusammenführen mehrerer Geräte
i18n/         Sprachwahl und Übersetzungshilfen
```

Neue Schnittstellen-Typen (z. B. eine direkte Anbindung an ein bestimmtes Tool) implementieren das Interface
`Connector` (`integration/ConnectorApi.kt`) und werden in `ConnectorFactory` registriert.

## Übersetzungen

- **App:** `android/app/src/main/res/values/` ist Englisch und dient als Rückfall, `values-de/` Deutsch, dazu
  `values-es`, `-fr`, `-it`, `-nl`, `-pl`, `-pt`, `-tr`, `-uk`, `-b+zh+Hans` und `-b+zh+Hant`. Eine neue Sprache:
  Ordner `values-xx/` mit allen `strings*.xml` anlegen und die Sprache in `Lang.SUPPORTED`
  (`app/tikr/i18n/Lang.kt`), `res/xml/locales_config.xml` und der Namensliste in `SettingsScreen.kt` eintragen.
  `LanguagesTest` prüft, dass jede Sprache eigene Texte hat.
- **Server-Weboberfläche:** Wörterbuch `I18N` in `server/app/web/app.js` und die Auswahlliste in `index.html`.
- **Dokumentation:** je Sprache ein Ordner unter `docs/` mit denselben Dateinamen, dazu `README.<sprache>.md` im
  Hauptordner. Oben auf jeder Seite stehen Links zu den anderen Sprachen.

## Screenshots für die Doku

Die Bilder in `docs/images/<sprache>/` entstehen aus Tests mit Beispieldaten:

```bash
cd android
./gradlew testFossDebugUnitTest -PappVersion=0.6.0 --tests 'app.tikr.docs.*'
cd .. && python3 docs/tools/update-screenshots.py   # braucht Pillow
```

Die Bilder der Weboberfläche (`web.png`, `web-report.png`, 1200 px breit) werden von Hand aufgenommen und vor dem
Skript nach `android/app/build/docs-screenshots/<sprache>/` gelegt.

## Repositorys: Entwicklung und Veröffentlichung

tikr wird im privaten Repository `schrodt/tikr-dev` entwickelt. Das öffentliche Repository `schrodt/tikr`
bekommt den Code erst mit jeder Version, dann aber mit dem vollständigen Commit-Verlauf. Releases, APKs und das
Server-Image entstehen nur im öffentlichen Repository.

| | `schrodt/tikr-dev` (privat) | `schrodt/tikr` (öffentlich) |
|---|---|---|
| Inhalt | alle Branches, laufende Arbeit | `main` mit dem Stand der letzten Version |
| Workflows | Tests, „Veröffentlichen“ | Tests, Release (APK), Server-Image |
| Secrets | `PUBLIC_REPO_TOKEN` | Signaturschlüssel (`TIKR_KEYSTORE_…`) |
| Issues, Pull Requests | – | ja |

**Pull Requests aus dem öffentlichen Repository** werden dort angenommen und vor der nächsten Version ins
Entwicklungs-Repository geholt:

```bash
git remote add public https://github.com/schrodt/tikr.git   # einmalig
git pull public main && git push origin main
```

Ohne diesen Schritt bricht „Veröffentlichen“ ab, statt öffentliche Commits zu überschreiben.

**`PUBLIC_REPO_TOKEN` einrichten (einmalig):** Auf GitHub unter *Settings → Developer settings → Personal access
tokens → Fine-grained tokens* ein Token anlegen: Resource owner `schrodt`, nur Repository `schrodt/tikr`,
Berechtigungen **Contents: Read and write** und **Workflows: Read and write** (nötig, weil mit dem Code auch
Workflow-Dateien übertragen werden). Das Token in `schrodt/tikr-dev` unter *Settings → Secrets and variables →
Actions* als `PUBLIC_REPO_TOKEN` speichern. Läuft das Token ab, schlägt „Veröffentlichen“ mit einem Hinweis fehl.

## Branches und Pull Requests

`main` in `tikr-dev` ist das, was beim nächsten Release veröffentlicht wird, und soll deshalb jederzeit veröffentlichbar sein.

- **Größere Funktionen und Umbauten** entstehen auf einem eigenen Branch, z. B. `feature/<thema>`, und kommen per Pull Request nach `main`. Die Tests laufen bei jedem Pull Request, der App oder Server ändert (nicht bei reinen Doku- oder Store-Änderungen); zusammengeführt wird erst, wenn sie grün sind und die Änderung abgenommen ist.
- **Kleine Korrekturen** (Tippfehler, Doku, CI) dürfen direkt auf `main`.
- **Pull Requests immer gegen `main`**, nicht gegen einen anderen Feature-Branch. Hängt einer von einem anderen ab,
  steht das in der Beschreibung; nach dem Zusammenführen des ersten zeigt GitHub beim zweiten nur noch dessen
  eigene Änderungen. (Gestapelte Pull Requests landen sonst in ihrem Vorgänger-Branch statt in `main`.)

**Freiminuten sparen:** GitHub Actions kostet in privaten Repositories Freiminuten. Auf `main` laufen die Tests in
`tikr-dev` deshalb nur einmal pro Woche und nicht nach jedem Zusammenführen. Vor einem Release mit mehreren zusammengeführten
Pull Requests lohnt sich ein Lauf von Hand: *Actions → Tests → Run workflow*. Beim Veröffentlichen laufen sie im
öffentlichen Repository ohnehin noch einmal, bevor die APK gebaut wird. Testberichte gibt es nur bei Fehlern, für 3 Tage.

## Neue Version veröffentlichen

0. Hinweise „Neu in Version …“ für die App: in `app/src/main/res/values*/strings_whats_new.xml` ein Array
   `whats_new_X_Y_Z` mit ein paar kurzen Punkten anlegen (alle Sprachen) und in `WhatsNew.notes`
   (`ui/WhatsNew.kt`) eintragen. Nach einem Update erscheinen sie einmal beim ersten Start, nach einer
   Neuinstallation nicht; unter *Optionen → Über tikr* lassen sie sich erneut öffnen. Ohne Eintrag erscheint nichts.
1. Im Entwicklungs-Repository `schrodt/tikr-dev`: *Releases → Draft a new release*, Tag eintippen (z. B.
   `v0.7.0`, Ziel `main`), Release Notes einfügen, „Publish release“.
2. Der Workflow `.github/workflows/publish.yml` schiebt den Commit des Tags als `main` ins öffentliche Repository
   und legt dort das Release mit derselben Beschreibung an.
3. Im öffentlichen Repository baut `.github/workflows/release.yml` die APK mit dieser Versionsnummer und hängt
   `tikr-0.7.0.apk` samt Prüfsumme und Installationshinweis an; `server-image.yml` veröffentlicht das
   Server-Image.

Tags mit Bindestrich (`0.2.0-beta.1`, `v0.5.0-rc1`) werden als Vorabversion markiert. Ein Tag lässt sich unter
*Actions → Veröffentlichen → Run workflow* erneut veröffentlichen, ein vorhandener öffentlicher Tag unter
*Actions → Release → Run workflow* im öffentlichen Repository nachbauen.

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
