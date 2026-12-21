[English](../en/nextcloud.md) · **Deutsch**

# Nextcloud

tikr nutzt deine Nextcloud für vier Dinge, die du einzeln einschaltest:

| Funktion | Was passiert |
|---|---|
| **Einträge in Kalender schreiben** | Jeder abgeschlossene Eintrag erscheint als Termin, Änderungen und Löschungen werden nachgezogen |
| **Monatsberichte ablegen** | PDF- und CSV-Stundenzettel für den aktuellen und den Vormonat landen in einem Ordner |
| **Backup & Abgleich** | Alle Projekte und Einträge liegen als Datei in der Nextcloud; ein zweites Gerät übernimmt sie |
| **Termine als Arbeitszeit** | Vergangene Termine aus gewählten Kalendern erscheinen in tikr als Vorschläge |

## Verbinden

1. *Optionen → Verbindungen → Nextcloud* öffnen und die **Server-Adresse** eintragen, z. B. `https://cloud.example.de`.
2. **Im Browser anmelden** und den Zugriff in der Nextcloud bestätigen.
   Alternativ **Stattdessen App-Passwort eingeben**: Benutzername und ein App-Passwort aus
   *Nextcloud → Persönliche Einstellungen → Sicherheit → Neues App-Passwort*.

tikr speichert nur dieses App-Passwort. Du kannst es jederzeit in der Nextcloud widerrufen; es wird nicht in das
Android-Backup übernommen. Server ohne HTTPS (`http://…`) funktionieren auch, sollten aber nur im eigenen Netz oder
über VPN genutzt werden. Die App weist darauf hin.

## Einträge in Kalender schreiben

Wähle unter **Einträge in Kalender schreiben** einen Kalender oder lege mit **Eigenen Kalender „Arbeitszeit“
anlegen** einen neuen an.

- Abgeschlossene Einträge erscheinen als Termine mit Projekt, Kunde, Notiz, Tags und Pause in der Beschreibung.
  Laufende Einträge erscheinen erst nach dem Stoppen.
- Änderungen und Löschungen in tikr werden nachgezogen. Änderungen am Termin in der Nextcloud wirken nicht zurück.
- **Bisherige Einträge übertragen** (unter *Erweitert*) schreibt alle vorhandenen Einträge auf einmal.

## Monatsberichte und Backup

Beides liegt im **Ordner** (Standard `tikr`, änderbar unter *Erweitert*):

- **Monatsberichte ablegen:** `<Ordner>/Berichte/` mit PDF- und CSV-Stundenzettel für den aktuellen und den
  Vormonat, alle 6 Stunden aktualisiert.
- **Backup & Abgleich zwischen Geräten:** alle Daten in `<Ordner>/zeiterfassung-daten.json`.

### Backup und Abgleich

- Der Abgleich läuft alle 6 Stunden, beim Start der App und über **Jetzt abgleichen**.
- tikr lädt die Datei, führt sie mit den eigenen Daten zusammen und lädt das Ergebnis hoch. Je Eintrag, Projekt,
  Kunde und Tag gewinnt die jüngste Änderung. Gelöschtes bleibt gelöscht und kommt nicht von einem anderen Gerät
  zurück.
- **Neues Handy:** tikr installieren, mit derselben Nextcloud und demselben Ordner verbinden, „Backup & Abgleich“
  einschalten und abgleichen. Alle Daten sind wieder da.
- **Nicht im Backup** sind Einstellungen: Kalenderauswahl, Zuordnungsregeln, TMetric, Webhooks, Sollstunden und
  Pausenregeln musst du auf einem neuen Gerät neu einrichten. Regeln, Einstellungen und TMetric-Verknüpfungen nimmt
  das [lokale Backup](app.md#lokales-backup) mit.

Die Datei ist lesbares JSON (`clients`, `projects`, `tags`, `entries`, `tombstones`) und eignet sich auch für eigene
Auswertungen.

## Termine als Arbeitszeit

Welche Kalender Termine vorschlagen, wählst du unter *Optionen → Verbindungen →* [Kalender](app.md#kalender); auf
der Nextcloud-Seite führt **Kalender auswählen** dorthin. Dort stehen die Nextcloud-Kalender, auch geteilte oder nur
lesbare, zusammen mit Kalendern auf dem Gerät und von anderen CalDAV-Anbietern. Vergangene Termine daraus erscheinen
auf dem Heute-Bildschirm als Vorschläge.

- **Übernehmen** legt einen Eintrag mit Beginn, Ende und dem Titel als Notiz an. **Verwerfen** blendet den Termin
  dauerhaft aus. **Alle mit Projekt übernehmen** übernimmt alle Vorschläge, denen schon ein Projekt zugeordnet ist.
- Überschneidet sich ein Vorschlag mit einem vorhandenen Eintrag, weist tikr darauf hin.
- Ändert sich ein noch offener Termin, passt sich der Vorschlag an. Wird er gelöscht oder abgesagt, verschwindet er.
  Übernommene Einträge ändern sich nicht mehr mit dem Termin.
- Termine, die tikr selbst in den Kalender geschrieben hat, erkennt es und schlägt sie nicht noch einmal vor.

**Übersprungen werden** ganztägige Termine, abgesagte, abgelehnte Einladungen, als „frei“ markierte Termine und
Termine mit einem **Ausschluss-Stichwort** im Titel oder als Kategorie (Standard: `privat`, änderbar auf der Seite
*Kalender*).

**Wann abgerufen wird:**
- bei jedem Öffnen der App (höchstens einmal pro Minute),
- im Hintergrund im Abstand **Im Hintergrund abrufen** (15 Minuten bis einmal am Tag, Standard 6 Stunden;
  Android kann das im Energiesparmodus verzögern),
- beim Öffnen der Vorschläge, nach einer Änderung der Kalenderauswahl und über **Abrufen**.

Gelesen werden Termine der letzten 7, 14, 30 oder 60 Tage (**Zeitraum** auf der Seite *Kalender*). Serientermine liefert
die Nextcloud als einzelne Vorkommen.

### Zuordnungsregeln

tikr ordnet Vorschlägen automatisch ein Projekt zu:

1. **Gelernt:** Übernimmst du einen Termin mit Projekt, merkt sich tikr das für Termine mit genau diesem Titel.
2. **Eigene Regeln** unter **Zuordnungsregeln**: ein Stichwort und ein Projekt. Durchsucht werden Titel, Ort,
   Beschreibung und Kategorien. Passen mehrere Regeln, gewinnt das längste Stichwort.

Die Regeln gelten nur auf dem jeweiligen Gerät.

## Technische Details

| Funktion | Protokoll | Ziel |
|---|---|---|
| Kalender | CalDAV `PUT`/`DELETE` | `/remote.php/dav/calendars/<user>/<kalender>/<eintrag-id>.ics`, UID `<eintrag-id>@zeiterfassung` |
| Monatsberichte | WebDAV `PUT` | `<Ordner>/Berichte/Stundenzettel JJJJ-MM.pdf` und `.csv` |
| Backup & Abgleich | WebDAV `GET`/`PUT` mit `If-Match` | `<Ordner>/zeiterfassung-daten.json` |
| Termine als Arbeitszeit | CalDAV `REPORT` (calendar-query mit `expand`) | gewählte Kalender, nur lesend |

- Der Kalender ist intern eine Schnittstelle wie ein Webhook: gleiche Warteschlange, Wiederholung und Statusanzeige.
- Beim Abgleich wird nur hochgeladen, wenn die Datei seit dem Lesen unverändert ist (`If-Match`); sonst liest tikr
  neu und führt erneut zusammen.
- Abgelehnte Einladungen erkennt tikr an einem Teilnehmer mit deiner Nextcloud-E-Mail-Adresse und
  `PARTSTAT=DECLINED`, abgesagte an `STATUS:CANCELLED`, „frei“ an `TRANSP:TRANSPARENT`.
