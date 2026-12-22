[English](../en/tmetric.md) · **Deutsch**

# TMetric

tikr kann Zeiten an [TMetric](https://tmetric.com) senden und von dort übernehmen:

- abgeschlossene Einträge mit Projekt, Notiz, Tags und „abrechenbar“ übertragen, inklusive Änderungen und Löschungen
- einen laufenden Timer in TMetric mitlaufen lassen
- Projekte und Kunden sowie fertige Einträge aus TMetric übernehmen (auf Knopfdruck)
- optional in TMetric gestartete Timer automatisch übernehmen

## Verbinden

1. In TMetric unter *Mein Profil → Get new API token* ein Token erzeugen. Es gilt ein Jahr; ein neues macht das alte
   ungültig.
2. In tikr *Optionen → Verbindungen → TMetric* öffnen, das Token eintragen und **Verbinden** tippen. tikr lädt Konto, Zeitzone und
   Projekte.
3. **Speichern**.

Wie du dich auf der TMetric-Webseite anmeldest (auch Firmen-SSO, z. B. mit Microsoft), spielt keine Rolle. Hast du
Zugriff auf mehrere TMetric-Konten, wählst du das richtige unter *Erweitert*.

> **Tipp:** Probiere tikr zuerst mit einem eigenen Testkonto aus, bevor du dein Firmenkonto verbindest.

## Projekte übernehmen

**Projekte aus TMetric übernehmen** zeigt deine aktiven TMetric-Projekte mit Kunde. Du wählst aus, welche tikr anlegen
soll:

- Fehlende Kunden legt tikr an, vorhandene erkennt es am Namen.
- Jedes neue Projekt wird gleich seinem TMetric-Projekt zugeordnet, „abrechenbar“ wird übernommen.
- Schon vorhandene Projekte sind ausgegraut (gleicher Name und gleicher oder kein Kunde, oder bereits zugeordnet).

Die Übernahme läuft nur auf Knopfdruck. Spätere Änderungen in TMetric werden nicht nachgezogen; neue Projekte holst
du über denselben Knopf nach.

## Projektzuordnung

Jedes tikr-Projekt wird einem TMetric-Projekt zugeordnet, und zwar in dieser Reihenfolge:

1. die feste Zuordnung in der **Projektzuordnung** (oder im Feld **TMetric-Projekt** des Projekts),
2. die externe Kennung des Projekts, wenn sie eine TMetric-Projekt-ID enthält (optional mit Präfix `tmetric:`),
3. ein TMetric-Projekt mit gleichem Namen (bei mehreren gewinnt das mit gleichnamigem Kunden).

**Projekte ohne Gegenstück** zeigt tikr in den TMetric-Einstellungen und in der Optionen-Übersicht an. Unter
*Erweitert* legst du fest, was mit ihren Einträgen passiert:

- **ohne Projekt übertragen** (Voreinstellung bei Verbindungen aus der Zeit vor 0.8.0): Der Projektname steht vorn in
  der Notiz, oder
- **nicht übertragen**, bis das Projekt zugeordnet ist (Voreinstellung bei neuen Verbindungen). Einzelne Projekte sendet tikr trotzdem, wenn du sie im Projekt
  unter [Übertragen an](app.md#übertragen-an) anhakst.

**In TMetric archivierte Projekte:** Wird ein zugeordnetes Projekt in TMetric archiviert, lehnt TMetric alle Einträge
darauf ab. tikr prüft deshalb einmal täglich im Hintergrund, beim Übertragen (höchstens alle sechs Stunden) und beim Öffnen
der TMetric-Einstellungen, ob die zugeordneten Projekte noch buchbar sind. Ist eines archiviert, erscheint ein Hinweis in der Optionen-Übersicht
und in den TMetric-Einstellungen eine Karte mit zwei Möglichkeiten:

- **In tikr archivieren:** Das Projekt verschwindet auch in tikr aus der Auswahl.
- **Zuordnung aufheben:** Für das Projekt gilt dann die Einstellung für Projekte ohne Gegenstück.

Schlägt eine Übertragung trotzdem fehl, lautet die Meldung „Projekt „…“ ist in TMetric archiviert“. Start- und
Enddatum von TMetric-Projekten berücksichtigt tikr nicht; TMetric nimmt Einträge außerhalb dieses Zeitraums an.

tikr legt in TMetric keine Projekte oder Kunden an. In vielen Firmenkonten dürfen das nur Admins.

## Was übertragen wird

- Einträge mit Notiz, Tags (fehlende Tags legt TMetric an) und „abrechenbar“.
- Welche Projekte an TMetric gehen, legst du je Projekt unter [Übertragen an](app.md#übertragen-an) fest, oder in
  der Projektzuordnung mit **Nicht übertragen**.
- [Private Projekte](app.md#private-projekte) gehen nie an TMetric, geteilte Projekte aus der
  [Projektübersicht](overview.md) nur, wenn du sie anhakst.
- Beim Bearbeiten eines Eintrags weicht **An TMetric senden** davon ab. Steht der Schalter wieder auf dem Wert der
  Projektvorgabe, folgt der Eintrag wieder der Vorgabe. Nicht übertragene Einträge tragen in den Listen ein
  Wolken-Symbol.
- **Nachträglich:** Schließt du einen einzelnen Eintrag aus (oder verschiebst ihn in ein abgewähltes Projekt),
  löscht tikr ihn in TMetric. Wählst du ein ganzes Projekt ab oder an, fragt tikr nach.
- Aus TMetric übernommene Einträge löscht tikr dort beim Abwählen eines Projekts nie.
- **Einträge der letzten 30 Tage übertragen** (unter *Erweitert*) schickt vorhandene Einträge nachträglich.

**Zeiten:** TMetric speichert Zeiten minutengenau in der Zeitzone deines TMetric-Profils; tikr rechnet um. TMetric kennt
keine Pausen im Eintrag. Deshalb teilt tikr den Eintrag an gestempelten Pausen: Aus 8:00–17:00 mit Pause 12:00–12:30
werden 8:00–12:00 und 12:30–17:00. Pausen ohne Uhrzeit (von Hand eingetragen oder gesetzlich aufgefüllt) werden vom
Ende abgezogen. Einträge über Mitternacht werden geteilt.

## Laufender Timer

Startest du in tikr einen Timer, läuft in TMetric ebenfalls einer.

- Projekt- oder Notizänderungen werden nachgezogen.
- Eine Pause beendet den Timer in TMetric, nach der Pause startet dort ein neuer.
- Beim Stoppen ersetzt der fertige Eintrag diese Stücke.
- Sicherheitsregel: tikr startet den Timer in TMetric nur, wenn das Ereignis höchstens 15 Minuten alt ist und der
  Timer seit höchstens 24 Stunden läuft. Sonst, z. B. nach längerer Zeit offline, wird nur der fertige Eintrag
  übertragen.

## Aus TMetric übernehmen

### Timer aus TMetric übernehmen

Schalter, standardmäßig aus. tikr fragt TMetric regelmäßig nach einem laufenden Timer: bei offener App jede Minute,
sonst etwa alle 15 Minuten.

- **In TMetric gestartet:** tikr startet einen Timer mit Startzeit, Notiz, Tags und „abrechenbar“ aus TMetric. Ein
  laufender tikr-Timer endet zu diesem Zeitpunkt. Fehlt das passende Projekt, legt tikr es an.
- **Projekt oder Notiz in TMetric geändert:** wird in tikr nachgezogen.
- **In TMetric gestoppt oder gelöscht:** tikr stoppt ebenfalls. Eine Pause in TMetric beendet den Timer auch in tikr.

### Einträge aus TMetric übernehmen

**Einträge aus TMetric übernehmen** lädt die fertigen Einträge eines Zeitraums (diese oder letzte Woche, dieser oder
letzter Monat, letzte 30 Tage). Du wählst aus, welche tikr anlegt.

- Einträge, die tikr schon kennt, werden nicht angeboten.
- Überschneidungen mit vorhandenen tikr-Einträgen sind rot markiert und nicht vorausgewählt.
- Übernommene Einträge bleiben mit TMetric verknüpft: Änderst oder löschst du sie in tikr, wird genau dieser Eintrag
  in TMetric geändert oder gelöscht.

Einträge, die du direkt in TMetric erfasst, holt tikr sonst nicht automatisch ab.

## Wichtig: Überschneidungen

TMetric erlaubt keine überlappenden Einträge. Überträgt tikr eine Zeit, die sich mit einem bestehenden
TMetric-Eintrag überschneidet, kürzt oder ersetzt TMetric den bestehenden Eintrag. Ein Timer aus tikr beendet einen
in TMetric laufenden Timer, z. B. aus der Browser-Erweiterung. Erfasse eine Zeitspanne deshalb nur an einer Stelle.

## Technische Details

- API: `https://app.tmetric.com/api/v3`, `Authorization: Bearer <token>`.
- Beim Ändern oder Löschen entfernt tikr in TMetric nur die Einträge, die vollständig in den Zeitabschnitten liegen,
  die tikr selbst für diesen Eintrag angelegt hat. Andere Einträge des Tages bleiben unberührt.
- Die TMetric-Schnittstelle bekommt immer alle Ereignisse; eine Ereignisauswahl gibt es für sie nicht.
- Im Ereignis steht eine Abweichung je Eintrag in `entry.send_to_tmetric` (`true`/`false`, `null` = Vorgabe).
