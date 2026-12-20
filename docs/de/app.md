[English](../en/app.md) · **Deutsch**

# App bedienen

Die App hat unten fünf Bereiche: **Heute**, **Einträge**, **Berichte**, **Projekte** und **Optionen**.

<p>
  <img src="../images/de/today.png" width="240" alt="Heute">
  <img src="../images/de/entries.png" width="240" alt="Einträge">
  <img src="../images/de/reports.png" width="240" alt="Berichte">
</p>

## Heute

Der Startbildschirm für den Arbeitstag.

- **Ring und Zeit:** Arbeitszeit des Tages im Verhältnis zum Tagessoll. Ist das Soll erreicht, wird der Ring grün.
  An Tagen ohne Soll steht „freier Tag“.
- **Status:** z. B. „Seit 12:45 · 2:25 h“ zeigt Beginn und Dauer des aktuellen Abschnitts, in der Pause entsprechend
  „Pause seit …“.
- **Kommen, Pause/Weiter, Gehen:** stempeln ein und aus. Vor dem Kommen kannst du über „Projekt oder Notiz angeben“
  beides schon festlegen. Den laufenden Eintrag bearbeitest du über den Stift neben dem Projekt.
- **Schnellstart / Projekt wechseln:** die zuletzt genutzten Projekte. Ein Tipp startet den Timer mit diesem Projekt
  oder wechselt das Projekt: Der laufende Abschnitt endet, ab jetzt beginnt ein neuer Eintrag.
  - **Anderes Projekt** öffnet eine Suche über alle Projekte.
  - **Neues Projekt** legt ein Projekt an und startet bzw. wechselt sofort.
- **Diese Woche:** gearbeitete Zeit je Tag und der Saldo der Woche.
- **Projekte heute:** Gesamtzeit je Projekt, das du heute genutzt hast, das laufende zählt live mit.
- **Vorschläge aus dem Kalender:** Wenn du [Termine als Arbeitszeit](nextcloud.md#termine-als-arbeitszeit)
  eingerichtet hast, erscheinen hier vergangene Termine zum Übernehmen.

**Kurze Einträge:** Timer-Einträge, die kürzer als die eingestellte Mindestdauer sind (Standard 1 Minute, netto ohne
Pause), werden beim Stoppen oder Projektwechsel verworfen. Die Mindestdauer stellst du unter *Optionen →
Arbeitszeit* ein, 0 schaltet das ab. Von Hand angelegte Einträge sind nie betroffen.

## Einträge

Alle erfassten Zeiten als Liste, wahlweise je **Tag**, **Woche** oder **Monat**. Mit den Pfeilen blätterst du.

- **+** legt einen Eintrag nach: Datum, Beginn, Ende, Pause, Projekt, Notiz, Tags und „abrechenbar“.
  Einträge über Mitternacht sind möglich.
- **Antippen** öffnet einen Eintrag zum Bearbeiten oder Löschen.
- Ein Wolken-Symbol zeigt Einträge, die nicht an TMetric gehen (siehe [TMetric](tmetric.md#was-übertragen-wird)).

## Berichte

Auswertung je **Woche**, **Monat** oder **Jahr**:

- **Ist, Soll, Saldo bis heute** und der **abrechenbare Betrag** (Stunden × Stundensatz der Projekte).
- **Verteilung** nach Projekten, Kunden oder Tags.
- **Pro Tag** als Balken.
- **Export dieses Zeitraums** als CSV (für Excel), JSON, iCal oder PDF-Stundenzettel. „Teilen“ schickt die Datei an
  eine andere App, „Speichern“ legt sie in einem Ordner ab.

Der **PDF-Stundenzettel** enthält je Tag Kommen, Gehen, Pause und Arbeitszeit mit Projekten, dazu eine
Zusammenfassung mit Soll, Ist und Saldo sowie Unterschriftszeilen. Den Namen darauf stellst du unter
*Optionen → Daten & Export* ein.

## Projekte

<img src="../images/de/projects.png" width="240" align="right" alt="Projekte">

Drei Reiter:

- **Projekte:** Name, Farbe, Kunde, Stundensatz, abrechenbar ja/nein und eine optionale **externe Kennung**
  (z. B. Ticketnummer oder Kostenstelle, wird an Schnittstellen mitgeschickt). Nicht mehr genutzte Projekte kannst
  du **archivieren**; sie verschwinden aus der Auswahl, ihre Einträge bleiben. Beim **Löschen** bleiben die Einträge
  erhalten, verlieren aber die Zuordnung. Ist TMetric verbunden, gibt es zusätzlich das Feld **TMetric-Projekt**.
- **Kunden:** werden Projekten zugeordnet und in Berichten zusammengefasst.
- **Tags:** entstehen automatisch, wenn du sie bei Einträgen eingibst (kommagetrennt).

<br clear="right">

## Widget, Schnellkachel und Benachrichtigung

<img src="../images/de/widget-large.png" width="300" alt="Widget">

- **Widget:** Lege das tikr-Widget auf den Startbildschirm. Es passt sich der Größe an:
  - **klein** (1 Reihe hoch): Zeit, Projekt und ein Knopf für Kommen/Gehen
  - **mittel** (2 Reihen): dazu Tagessoll und Pause
  - **groß** (3 Reihen oder 4×2): dazu die zuletzt genutzten Projekte zum direkten Wechseln

  Es folgt dem in der App gewählten Design und den Systemfarben.
- **Schnellkachel „Stempeln“:** In den Android-Schnelleinstellungen über „Bearbeiten“ hinzufügen. Ein Tipp stempelt
  ein oder aus.
- **Benachrichtigung:** zeigt die laufende Zeit mit den Knöpfen „Pause“ und „Gehen“. Abschaltbar unter
  *Optionen → Darstellung*.

## Optionen

Die Übersicht zeigt zu jedem Bereich eine Zeile mit dem aktuellen Stand.

| Bereich | Inhalt |
|---|---|
| **Arbeitszeit** | Sollstunden pro Woche, Arbeitstage, gesetzliche Pausen ergänzen (ArbZG § 4), Mindestdauer für Timer-Einträge |
| **Verbindungen** | Nextcloud, TMetric, Webhooks und Broadcasts, Steuerung durch andere Apps, „Verbindung hinzufügen“, Benachrichtigung bei anhaltenden Problemen |
| **Darstellung** | Design (System, Hell, Dunkel), Systemfarben, Sprache, Benachrichtigung für den laufenden Timer |
| **Daten & Export** | alle Daten exportieren (CSV, JSON, iCal, PDF), Name auf Berichten |
| **Info** | Version und Geräte-ID |

Unter **Verbindungen** stehen alle Anbindungen an andere Dienste:

| Eintrag | Inhalt |
|---|---|
| **Nextcloud** | Verbindung, Kalender, Monatsberichte, Backup, Termine als Arbeitszeit → [Nextcloud](nextcloud.md) |
| **TMetric** | Verbindung, Projektzuordnung, Timer und Einträge übernehmen → [TMetric](tmetric.md) |
| **Webhooks und Broadcasts** | jede Schnittstelle mit Schalter und Stand, fehlgeschlagene Übertragungen erneut senden → [Schnittstellen](interfaces.md) |
| **Steuerung durch andere Apps** | Befehlsliste und Token für Tasker & Co. → [Schnittstellen](interfaces.md#befehls-intents-rein) |
| **Verbindung hinzufügen** | Auswahl: Nextcloud, Webhook / REST, Android-Broadcast, TMetric |

Nextcloud und TMetric haben jeweils einen eingeklappten Bereich **Erweitert** für selten gebrauchte Einstellungen.

<img src="../images/de/connections.png" width="240" alt="Seite Verbindungen">

**Hinweise:** Funktioniert eine Verbindung nicht, steht oben in den Optionen eine Karte mit allen offenen
Problemen, und am Reiter „Optionen“ zeigt eine rote Zahl, wie viele es sind. Ein Tipp auf eine Zeile öffnet direkt
die betroffene Verbindung. Als Problem zählen:

- Übertragungen, die endgültig fehlgeschlagen sind oder seit über 24 Stunden nicht zugestellt werden konnten
- eine ungültige Anmeldung, z. B. ein abgelaufenes TMetric-Token oder ein widerrufenes Nextcloud-App-Passwort
- Abgleich oder Kalenderabruf mit Nextcloud, der seit über einem Tag fehlschlägt
- TMetric-Projekte ohne Gegenstück
- ein Absturz der App (siehe unten)

Kurze Netzaussetzer und Übertragungen, die gerade noch wiederholt werden, zählen nicht. Ist ein Problem behoben,
verschwindet es von selbst.

<img src="../images/de/options-issues.png" width="240" alt="Optionen mit Hinweis-Karte und Zahl am Reiter">

**Benachrichtigung bei anhaltenden Problemen** (unter *Verbindungen*, standardmäßig aus): tikr prüft alle drei
Stunden und meldet sich per Android-Benachrichtigung, wenn ein Verbindungsproblem länger als einen Tag besteht. Für
dasselbe Problem kommt nur eine Benachrichtigung; ein Tipp darauf öffnet die Optionen.

**Sprache:** tikr gibt es auf Deutsch, Englisch, Spanisch, Französisch, Italienisch, Niederländisch, Polnisch,
Portugiesisch, Türkisch, Ukrainisch und Chinesisch (vereinfacht und traditionell). „Wie das Gerät“ folgt der
Systemsprache. Ab Android 13 lässt sich die Sprache auch in den Android-Einstellungen der App wählen. Datums- und
Zahlenformate, PDF und Exporte richten sich nach der gewählten Sprache.

**Design:** „System“ folgt dem hellen oder dunklen Modus des Geräts. „Systemfarben“ übernimmt ab Android 12 die
Farben aus dem Hintergrundbild statt der tikr-Farben.

<img src="../images/de/today-dark.png" width="240" alt="Dunkles Design">

**Fehlerbericht:** Ist die App abgestürzt, steht der Bericht in der Hinweis-Karte oben in den Optionen. Über
„Bericht teilen“ kannst du ihn verschicken, z. B. an die Entwickler.

## Offline zuerst

tikr speichert alles in einer Datenbank auf dem Handy und braucht kein Konto. Jede Änderung wird für die
angebundenen Dienste in eine Warteschlange gelegt und zugestellt, sobald Netz da ist. Fehlgeschlagene Übertragungen
zeigt die App an; unter *Optionen → Verbindungen* kannst du sie erneut senden.
