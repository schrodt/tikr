<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/tikr-lockup-on-dark.svg">
  <img src="docs/brand/tikr-lockup.svg" alt="tikr" height="48">
</picture>

[English](README.md) · **Deutsch**

# tikr

**Zeiterfassung für Android, die deine Daten dorthin bringt, wo du sie brauchst.**

[![Version](https://img.shields.io/github/v/release/schrodt/tikr?include_prereleases&label=Version&color=5FFF00&labelColor=141414)](https://github.com/schrodt/tikr/releases/latest)
[![Lizenz: MIT](https://img.shields.io/badge/Lizenz-MIT-5FFF00?labelColor=141414)](LICENSE)
[![Sponsor](https://img.shields.io/badge/Sponsor-%E2%9D%A4-5FFF00?logo=githubsponsors&logoColor=white&labelColor=141414)](https://github.com/sponsors/schrodt)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-%E2%98%95-5FFF00?logo=kofi&logoColor=white&labelColor=141414)](https://ko-fi.com/schrodt)

tikr erfasst Arbeitszeiten mit einem Tipp, funktioniert komplett offline und gibt die Zeiten an andere Dienste
weiter: an deine Nextcloud, an TMetric, per Webhook an beliebige Tools oder an einen eigenen kleinen Server mit
Weboberfläche.

<img src="docs/images/de/overview.png" alt="Heute, Einträge, Berichte und Optionen">

## Funktionen

- **Ein- und Ausstempeln** mit Pausen, Tagessoll, Wochensaldo und gesetzlichen Mindestpausen
- **Projekte, Kunden und Tags** mit Stundensätzen; Projekt wechseln mit einem Tipp
- **Private Projekte und Tage ohne Soll:** zählen nicht zum Tagessoll; **Erinnerungen** ans Ein- und Ausstempeln
- **Einträge** nachtragen und bearbeiten, **Berichte** je Woche, Monat oder Jahr
- **PDF-Stundenzettel** und Export als CSV, JSON oder iCal; **lokales Backup** als Datei
- **Widget** in drei Größen, **Schnellkachel** und Benachrichtigung mit der laufenden Zeit
- **Nextcloud:** Einträge im Kalender, Monatsberichte als Dateien, Backup und Abgleich zwischen Geräten, Termine
  als Arbeitszeit vorschlagen
- **Kalender:** Termine aus Gerätekalendern (Google, Outlook, DAVx⁵) und CalDAV-Konten (z. B. iCloud, mailbox.org)
  als Arbeitszeit vorschlagen
- **TMetric:** Einträge und laufende Timer übertragen, Projekte, Einträge und Timer übernehmen
- **Projektübersicht:** geteilte Projekte eines Teams laden und nur deren Zeiten zurücksenden
- **Je Projekt wählen, wohin übertragen wird**, bei einzelnen Einträgen abweichen
- **Schnittstellen:** Webhooks mit eigenen Vorlagen und Signatur, Android-Broadcasts, Steuerung per Tasker
- **Hinweise an einer Stelle:** Probleme mit Verbindungen oben in den Optionen und als Zahl am Reiter, auf Wunsch
  als Benachrichtigung
- **Server (optional):** Weboberfläche mit Filtern, Bericht zum Drucken, REST-API, Docker-Image
- **12 Sprachen**, helles und dunkles Design, Systemfarben, Farben bei Farbsehschwäche, hoher Kontrast, TalkBack
- **Offline zuerst:** keine Anmeldung, alle Daten auf dem Handy, Übertragungen werden nachgeholt

## Schnellstart

### App

1. Unter [Releases](https://github.com/schrodt/tikr/releases) beim neuesten Release `tikr-<version>.apk` auf dem Handy herunterladen.
2. Öffnen und die Installation erlauben (Android 8.0 oder neuer).
3. Unter *Optionen → Arbeitszeit* die Sollstunden einstellen und auf **Heute** mit **Kommen** loslegen.

tikr zeigt auf **Heute** an, wenn es ein neues Release gibt. Für automatische Updates in
[Obtainium](https://github.com/ImranR98/Obtainium) die Adresse `https://github.com/schrodt/tikr` hinzufügen.

Mehr dazu: [Erste Schritte](docs/de/getting-started.md)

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
      ZE_API_TOKEN: "langes-zufaelliges-token"   # z. B. openssl rand -hex 32
    volumes:
      - ./data:/data
```

`docker compose up -d`, dann `http://<server>:8000/` öffnen und mit dem Token anmelden. In der App unter
*Optionen → Verbindungen → Eigener Server → Server hinzufügen* Adresse und Token eintragen.

Mehr dazu, auch für TrueNAS: [Server](docs/de/server.md)

## Dokumentation

| | |
|---|---|
| [Erste Schritte](docs/de/getting-started.md) | Installation, Einrichtung, Updates |
| [App bedienen](docs/de/app.md) | Alle Bildschirme, Widget und Optionen |
| [Nextcloud](docs/de/nextcloud.md) | Kalender, Berichte, Backup, Termine als Arbeitszeit |
| [TMetric](docs/de/tmetric.md) | Übertragung, Projektzuordnung, Übernahme |
| [Projektübersicht](docs/de/overview.md) | Geteilte Projekte im Team, Schnittstellendefinition |
| [Schnittstellen](docs/de/interfaces.md) | Webhooks, Broadcasts, Intents, Ereignisformat |
| [Server](docs/de/server.md) | Installation, Weboberfläche, Bericht, API |
| [Häufige Fragen](docs/de/troubleshooting.md) | Typische Probleme und Lösungen |
| [Entwicklung](docs/de/development.md) | Bauen, Testen, Releases, Übersetzungen |
| [Datenschutz](docs/de/privacy.md) | Welche Daten tikr verarbeitet und wohin sie gehen |

## Mitmachen

Fehler und Ideen gerne als Issue, Verbesserungen gerne als Pull Request. Entwickelt wird in einem privaten
Repository; angenommene Pull Requests erscheinen hier mit der nächsten Version. Wie die App und der Server gebaut und getestet werden, steht unter
[Entwicklung](docs/de/development.md). Übersetzungen der App wurden maschinell erstellt; Verbesserungen von
Muttersprachlern sind besonders willkommen.

## Unterstützen

tikr ist kostenlos und ohne Werbung. Wenn dir die App gefällt, kannst du die Entwicklung über
[GitHub Sponsors](https://github.com/sponsors/schrodt) oder [Ko-fi](https://ko-fi.com/schrodt) unterstützen.

## Lizenz

tikr steht unter der [MIT-Lizenz](LICENSE).
Name und Logo „tikr“ gehören nicht dazu: Bitte verwende sie nicht für ein eigenes Produkt.
