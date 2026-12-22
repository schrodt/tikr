[English](../en/getting-started.md) · **Deutsch**

# Erste Schritte

## App installieren

tikr gibt es nicht im Play Store. Die App wird als APK-Datei über die Releases des Repositorys verteilt.

1. Öffne auf dem Handy die Seite **Releases** des Repositorys und lade beim neuesten Release die Datei
   `tikr-<version>.apk` herunter.
2. Öffne die Datei. Android fragt beim ersten Mal, ob der Browser oder Dateimanager Apps installieren darf
   („Installation aus unbekannten Quellen“). Erlaube das für diese App.
3. Tippe auf **Installieren**.

Voraussetzung ist **Android 8.0** oder neuer. Neben der APK liegt die Datei `SHA256SUMS.txt` mit der Prüfsumme, falls du
den Download prüfen willst.

> Ab Android 13 fragt tikr beim ersten Start, ob es Benachrichtigungen zeigen darf. Ohne diese Erlaubnis fehlt die
> Benachrichtigung mit der laufenden Zeit; alles andere funktioniert.

## Updates

Gibt es eine neue Version, zeigt tikr auf **Heute** einen Hinweis. Lade die neue APK herunter und installiere sie über die vorhandene App. Deine Daten bleiben erhalten.

- **Versionen mit Bindestrich** wie `0.6.0-rc1` sind Vorabversionen zum Testen.
- **Umstieg von 0.4.1 oder älter:** Diese Versionen hatten eine andere Paket-ID. tikr 0.4.2 und neuer wird deshalb
  neben der alten App installiert. Übertrage die Daten über das [Nextcloud-Backup](nextcloud.md#backup-und-abgleich)
  und deinstalliere danach die alte App.

## Einrichten

Unter **Optionen** (unten rechts) lohnt sich am Anfang ein Blick auf:

| Bereich | Was du einstellst |
|---|---|
| **Arbeitszeit** | Sollstunden pro Woche, Arbeitstage, gesetzliche Pausen, Mindestdauer für Timer-Einträge, Erinnerungen, Tage ohne Soll |
| **Verbindungen** | Nextcloud, TMetric und weitere Dienste anbinden (optional) |
| **Darstellung** | Design (System, Hell, Dunkel), Systemfarben, Sprache, Benachrichtigung |
| **Daten & Export** | Name auf Berichten (steht im PDF-Stundenzettel) |

Die Sollstunden werden gleichmäßig auf die Arbeitstage verteilt. Daraus berechnet tikr das Tagessoll und den Saldo.

## Projekte anlegen (optional)

Projekte brauchst du nur, wenn du Zeiten zuordnen oder abrechnen willst.

1. Tippe unten auf **Projekte**.
2. Lege unter **Kunden** bei Bedarf zuerst einen Kunden an.
3. Lege unter **Projekte** mit **+** ein Projekt an: Name, Farbe, Kunde, Stundensatz und ob es abrechenbar ist.

Mit dem Schalter **Privat** zählt die Zeit eines Projekts nicht als Arbeitszeit. Sind Verbindungen eingerichtet, legst
du unter [Übertragen an](app.md#übertragen-an) fest, wohin seine Zeiten gehen.

Arbeitest du mit TMetric, kannst du die Projekte auch [aus TMetric übernehmen](tmetric.md#projekte-übernehmen).

## Zeit erfassen

1. Tippe auf **Heute** auf **Kommen**. Der Timer läuft, oben im Ring siehst du die Arbeitszeit des Tages.
2. Wähle unter **Schnellstart** bzw. **Projekt wechseln** ein Projekt. Ein Wechsel beendet den laufenden Abschnitt
   und startet ab jetzt einen neuen Eintrag.
3. **Pause** unterbricht die Zeit, **Weiter** setzt sie fort.
4. **Gehen** beendet den Arbeitstag. Ist „Gesetzliche Pausen ergänzen“ eingeschaltet, füllt tikr die Pause auf das
   gesetzliche Minimum auf (30 Minuten ab 6 Stunden, 45 Minuten ab 9 Stunden).

Vergessene Zeiten trägst du unter **Einträge** mit **+** nach.

Wie es weitergeht, steht unter [App bedienen](app.md). Für die Anbindung anderer Dienste siehe
[Nextcloud](nextcloud.md), [TMetric](tmetric.md), [Projektübersicht](overview.md), [Schnittstellen](interfaces.md) und [Server](server.md).
