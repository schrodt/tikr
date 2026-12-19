# Zeiterfassung

Android-App zur Zeiterfassung mit frei konfigurierbaren Schnittstellen, plus ein kleiner selbst gehosteter
Server, der die Zeiten entgegennimmt.

```
android/   Android-App (Kotlin, Jetpack Compose, Room, WorkManager)
server/    Empfangs-Server (Python, FastAPI, SQLite, Docker)
docs/      Schnittstellen-Referenz
```

## Funktionen

- **Timer** mit Start/Stopp, laufender Zeit in der Benachrichtigung (mit Stopp-Knopf) und Schnellstart der
  zuletzt genutzten Projekte
- **Manuelle Einträge**: nachtragen und bearbeiten, Pausen, über Mitternacht
- **Projekte, Kunden, Tags**: Farben, Stundensätze, abrechenbar ja/nein, externe Kennung, Archivieren
- **Auswertungen**: Woche/Monat/Jahr, Ist/Soll/Überstundensaldo, Verteilung nach Projekt, Kunde oder Tag,
  Tagesbalken, abrechenbarer Betrag
- **Schnittstellen** (beliebig viele, mit Ereignisfilter):
  - Webhook/REST mit Bearer-Token, HMAC-Signatur, eigenen Headern und Body-Vorlagen
  - Android-Broadcasts für Tasker und Co.
  - Export als CSV (Excel), JSON oder iCal, über Teilen-Menü oder als Datei
  - Steuerung von außen: Timer starten/stoppen und Einträge anlegen per Intent
- **Offline zuerst**: Alles wird lokal gespeichert. Ereignisse gehen über einen Ausgang mit Wiederholung, es geht
  also nichts verloren, wenn gerade kein Netz da ist.

Details zu Formaten, Headern, Platzhaltern und Intents: [docs/SCHNITTSTELLEN.md](docs/SCHNITTSTELLEN.md)

## App bauen

Voraussetzungen: Android Studio (Ladybug oder neuer) oder JDK 17+ mit Android SDK (Plattform 35).

```bash
cd android
./gradlew assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # Unit-Tests
```

Installation aufs Handy: `adb install app/build/outputs/apk/debug/app-debug.apk` oder die APK aufs Gerät
kopieren und öffnen (Installation aus unbekannten Quellen erlauben).

Mindestversion: Android 8.0 (API 26).

## Server betreiben

```bash
cd server
cp .env.example .env           # ZE_API_TOKEN setzen, z. B. mit: openssl rand -hex 32
docker compose up -d --build
curl http://localhost:8000/health
```

Für den Betrieb im Internet einen Reverse-Proxy mit HTTPS davor setzen (z. B. Caddy oder Traefik).

In der App: *Einstellungen → Schnittstellen → Webhook / REST*, Vorlage „Eigener Server“ wählen, URL
`https://dein-server.de/api/v1/events` und das Token als Bearer-Token eintragen, optional das HMAC-Geheimnis,
dann „Test senden“.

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
ui/           Compose-Bildschirme (Timer, Einträge, Auswertung, Projekte, Einstellungen)
data/         Room-Datenbank, TimeRepository (alle Änderungen + Outbox in einer Transaktion)
integration/  Ereignisformat, Vorlagen, Webhook-/Broadcast-Konnektoren, Zustellung, Befehlsempfänger
export/       CSV, JSON, iCal
domain/       Auswertungslogik
timer/        Benachrichtigung für den laufenden Timer
```

Neue Schnittstellen-Typen (z. B. eine direkte Anbindung an ein bestimmtes Tool) implementieren das Interface
`Connector` (`integration/ConnectorApi.kt`) und werden in `ConnectorFactory` registriert.
