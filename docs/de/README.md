[English](../en/README.md) · **Deutsch**

# tikr – Dokumentation

tikr besteht aus zwei Teilen:

- **Android-App:** erfasst Arbeitszeiten, speichert alles auf dem Handy und gibt die Zeiten an andere Dienste weiter.
- **Server (optional):** nimmt die Zeiten der App entgegen, speichert sie in einer Datenbank und zeigt sie in einer
  Weboberfläche mit Bericht zum Drucken. Die App funktioniert auch ohne ihn.

## Inhalt

| Seite | Worum es geht |
|---|---|
| [Erste Schritte](getting-started.md) | App installieren, Arbeitszeit einstellen, erste Zeit erfassen, Updates |
| [App bedienen](app.md) | Heute, Einträge, Berichte, Projekte, Widget, Optionen, Export und PDF |
| [Nextcloud](nextcloud.md) | Kalender, Monatsberichte, Backup und Abgleich, Termine als Arbeitszeit |
| [Projektübersicht](overview.md) | Geteilte Projekte laden, nur deren Zeiten senden, Schnittstellendefinition |
| [TMetric](tmetric.md) | Zeiten an TMetric senden, Timer und Einträge aus TMetric übernehmen |
| [Schnittstellen](interfaces.md) | Webhooks, Android-Broadcasts, Steuerung per Intent, Ereignisformat |
| [Server](server.md) | Installation mit Docker oder TrueNAS, Weboberfläche, Bericht, API |
| [Häufige Fragen](troubleshooting.md) | Typische Probleme und ihre Lösung |
| [Entwicklung](development.md) | Bauen, Testen, Releases, Gitea, Aufbau des Codes, Übersetzungen |
| [Google Play](play-store.md) | Play-Version einrichten und veröffentlichen |
| [Datenschutz](privacy.md) | Datenschutzerklärung der App |

## Wo die Daten liegen

```mermaid
flowchart LR
    App["Android-App<br/>lokale Datenbank, funktioniert offline"]
    App --> NC["Nextcloud<br/>Kalender, Dateien, Backup, Termine"]
    App --> TM["TMetric<br/>Zeiteinträge"]
    App <--> OV["Projektübersicht<br/>geteilte Projekte im Team"]
    App --> WH["Webhooks und Broadcasts<br/>n8n, Home Assistant, Tasker …"]
    App --> SRV["tikr-Server<br/>Datenbank, Weboberfläche, Bericht"]
```

Alle Verbindungen gehen von der App aus. Fällt ein Dienst aus oder ist das Handy offline, wartet die Änderung in
einer Warteschlange und wird später zugestellt.
