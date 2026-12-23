[English](../en/app.md) · **Deutsch**

# App bedienen

Die App hat unten fünf Bereiche: **Heute**, **Einträge**, **Berichte**, **Projekte** und **Optionen**.

Im Querformat und auf Tablets stehen die Bereiche an der linken Seite statt unten. „Heute“ zeigt dann zwei Spalten: links Uhr und Stempeln, rechts Schnellstart, Woche und Projekte.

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
- **„Gefällt dir tikr?“:** Frühestens 30 Tage nach dem ersten Start erscheint unten einmal ein Hinweis, die
  Entwicklung zu unterstützen. *Unterstützen* öffnet Ko-fi, *Später erinnern* blendet ihn für 90 Tage aus,
  *Nicht mehr anzeigen* dauerhaft. Darüber hinaus fragt tikr nicht nach.

**Kurze Einträge:** Timer-Einträge, die kürzer als die eingestellte Mindestdauer sind (Standard 1 Minute, netto ohne
Pause), werden beim Stoppen oder Projektwechsel verworfen. Die Mindestdauer stellst du unter *Optionen →
Arbeitszeit* ein, 0 schaltet das ab. Von Hand angelegte Einträge sind nie betroffen.

**Tag ohne Soll:** Für Feiertage, Urlaub oder Krankheit – tikr fragt nicht nach dem Grund. Markiere Tage unter
*Optionen → Arbeitszeit → Tage ohne Soll* (auch im Voraus) oder unter *Einträge* in der Tagesansicht. An diesen
Tagen ist das Tagessoll null, erfasste Zeit zählt als Plus, und es kommt keine Erinnerung ans Kommen. Die Tage sind
im Backup und im Geräteabgleich enthalten; an Verbindungen wird nichts gesendet.

## Einträge

Alle erfassten Zeiten als Liste, wahlweise je **Tag**, **Woche** oder **Monat**. Mit den Pfeilen blätterst du.

- **+** legt einen Eintrag nach: Datum, Beginn, Ende, Pause, Projekt, Notiz, Tags und „abrechenbar“.
  Einträge über Mitternacht sind möglich.
- **Antippen** öffnet einen Eintrag zum Bearbeiten oder Löschen. Unter der Pause stehen die gestempelten Pausen mit
  Uhrzeit. Machst du die Pause länger, bleiben sie erhalten; machst du sie kürzer, werden die Uhrzeiten verworfen.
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

Über jeder Liste steht ein **Suchfeld**. Bei Projekten durchsucht es Name, Kunde und externe Kennung, sonst den
Namen. Groß-/Kleinschreibung und Akzente spielen keine Rolle („muller“ findet „Müller“), mehrere Wörter müssen
alle vorkommen. Beim Wechsel des Reiters wird die Suche geleert.

<br clear="right">

### Übertragen an

Sind Verbindungen eingerichtet (TMetric, eigener Server, Webhook, Broadcast, Nextcloud-Kalender), steht im
Projekt-Dialog **Übertragen an** mit einem Haken je eingeschalteter Verbindung. Ohne Änderung bekommen eigener
Server, Kalender, Webhooks und Broadcasts alle Projekte außer den privaten.

- **Abwählen:** Liegen dort möglicherweise schon Einträge, fragt tikr: **Dort entfernen** oder **Dort belassen**.
  Belassene Einträge fasst tikr dort nicht mehr an. Webhooks und Broadcasts können nichts löschen; tikr meldet
  dorthin nur, dass die Einträge gelöscht wurden.
- **Anwählen:** **Nur künftige** oder **Auch vorhandene**.
- **Je Verbindung** (auf ihrer Einstellungsseite): welche Projekte sie ohne eigenen Haken bekommt – selbst
  angelegte, Projekte aus TMetric, private (Standard aus) und Einträge ohne Projekt. Bei TMetric selbst: ob neue
  Projekte übertragen werden.
- **TMetric:** Eine neu eingerichtete Verbindung sendet nur Projekte, die es auch in TMetric gibt, und Einträge ohne
  Projekt. Vorhandene Verbindungen bleiben, wie sie sind.
- **Je Eintrag:** Beim Bearbeiten kannst du von der Projektvorgabe abweichen.

Backup und Geräteabgleich sind davon nicht betroffen und bleiben vollständig.

### Private Projekte

<img src="../images/de/today-private.png" width="240" align="right" alt="Heute mit privater Zeit">

Im Projekt-Dialog macht der Schalter **Privat** ein Projekt privat, etwa für Haus, Garten oder Ehrenamt.

- Private Zeit zählt **nicht** zum Tagessoll, zu Überstunden oder zu gesetzlichen Pausen.
- **Heute** zeigt sie als dünnen inneren Ring und als Zeile darunter. Während sie läuft, bleibt die große Zahl die
  Arbeitszeit.
- **Berichte, PDF und Exporte** zeigen nur Arbeitszeit. Unter *Berichte* kannst du private Zeit einbeziehen; Soll und
  Saldo bleiben reine Arbeitszeit. Der Export aller Daten unter *Optionen* enthält immer alles.
- Private Projekte gehen **nie an TMetric**. Andere Verbindungen bekommen sie nur, wenn du es bei der Verbindung oder
  beim Projekt einschaltest.
- Wird ein Projekt privat, verfallen seine bisherigen Haken. Liegen Einträge schon in einem Ziel, fragt tikr:
  **Dort entfernen** oder **Dort belassen**.

<br clear="right">

## Widget, Schnellkachel und Benachrichtigung

<img src="../images/de/widget-large.png" width="300" alt="Widget">

- **Widget:** Lege das tikr-Widget auf den Startbildschirm. Es passt sich der Größe an:
  - **klein** (1 Reihe hoch): Zeit, Projekt und ein Knopf für Kommen/Gehen
  - **mittel** (2 Reihen): dazu Tagessoll und Pause; die Zeile „Heute … von …“ erscheint, wenn genug Höhe da ist
  - **groß** (3 Reihen oder 4×2): dazu die zuletzt genutzten Projekte zum direkten Wechseln, zwei Reihen ab
    genügend Höhe

  Knöpfe und Projektfelder sind mindestens 48 dp hoch. Private Zeit erscheint als zweiter, dunkelgrüner Balken unter
  der Arbeitszeit. Es folgt dem in der App gewählten Design und den Systemfarben.
- **Schnellkachel „Stempeln“:** In den Android-Schnelleinstellungen über „Bearbeiten“ hinzufügen. Ein Tipp stempelt
  ein oder aus.
- **Benachrichtigung:** zeigt die laufende Zeit mit den Knöpfen „Pause“ und „Gehen“. Abschaltbar unter
  *Optionen → Darstellung*.

## Optionen

Die Übersicht zeigt zu jedem Bereich eine Zeile mit dem aktuellen Stand.

| Bereich | Inhalt |
|---|---|
| **Arbeitszeit** | Sollstunden pro Woche, Arbeitstage, gesetzliche Pausen ergänzen (ArbZG § 4), Mindestdauer für Timer-Einträge, Erinnerungen, Tage ohne Soll |
| **Verbindungen** | Nextcloud, TMetric, Kalender, eigener Server, Projektübersicht, Webhooks und Broadcasts, Steuerung durch andere Apps, „Verbindung hinzufügen“, Benachrichtigung bei anhaltenden Problemen |
| **Darstellung** | Design (System, Hell, Dunkel), Systemfarben, Sprache, Benachrichtigung für den laufenden Timer, Dezimalstunden, Barrierefreiheit |
| **Daten & Export** | alle Daten exportieren (CSV, JSON, iCal, PDF), Name auf Berichten, [lokales Backup](#lokales-backup) |
| **Über tikr** | „tikr unterstützen“ (Ko-fi, GitHub Sponsors), „Neu in Version …“, Lizenz, Quellcode, Datenschutzerklärung, Fehler melden (E-Mail mit Diagnosebericht, vorher vollständig sichtbar), Version und Geräte-ID, [Suche nach Updates](#updates) |

Unter **Verbindungen** stehen alle Anbindungen an andere Dienste:

| Eintrag | Inhalt |
|---|---|
| **Nextcloud** | Verbindung, Kalender, Monatsberichte, Backup, Termine als Arbeitszeit → [Nextcloud](nextcloud.md) |
| **TMetric** | Verbindung, Projektzuordnung, Timer und Einträge übernehmen → [TMetric](tmetric.md) |
| **Kalender** | Termine als Arbeitszeit aus Gerätekalendern, CalDAV-Konten und Nextcloud → [Kalender](#kalender) |
| **Eigener Server** | ein oder mehrere [tikr-Server](server.md) mit Adresse und Token, Verbindungstest, Weboberfläche öffnen |
| **Projektübersicht** | geteilte Projekte laden und deren Zeiten senden, höchstens eine → [Projektübersicht](overview.md) |
| **Webhooks und Broadcasts** | jede Schnittstelle mit Schalter und Stand, fehlgeschlagene Übertragungen erneut senden → [Schnittstellen](interfaces.md) |
| **Steuerung durch andere Apps** | Befehlsliste und Token für Tasker & Co. → [Schnittstellen](interfaces.md#befehls-intents-rein) |
| **Verbindung hinzufügen** | Auswahl: Nextcloud, TMetric, Kalender, Eigener Server, Webhook / REST, Android-Broadcast, Projektübersicht |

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

**Dezimalstunden:** Unter *Optionen → Darstellung* lassen sich Zeiten als 1,75 h statt 1:45 h anzeigen
(standardmäßig aus). Das gilt für „Heute“, Einträge, Berichte, Widget, Schnellkachel und PDF. Summen werden aus den
genauen Zeiten berechnet und erst dann gerundet; gerundete Einzelwerte ergeben addiert deshalb nicht immer genau die
Summe. Die laufende Uhr und die Eingabe von Zeiten bleiben unverändert. CSV enthält Stunden immer dezimal.

**Erinnerungen:** Unter *Optionen → Arbeitszeit*, alle standardmäßig aus:

- *Noch eingestempelt nach langer Zeit:* nach 4 bis 16 Stunden Anwesenheit (Pausen und Projektwechsel zählen mit).
- *Ausstempeln vergessen:* zu einer Uhrzeit, wenn noch eingestempelt. Wer erst danach einstempelt, wird am nächsten
  Tag erinnert.
- *Einstempeln vergessen:* an Arbeitstagen zu einer Uhrzeit, wenn an dem Tag noch nichts erfasst ist. An
  [Tagen ohne Soll](#heute) kommt keine Erinnerung.

Die Benachrichtigung hat die Knöpfe *Gehen* und *Weiter* (in einer Stunde erneut erinnern) bzw. *Kommen*. Sie hat
einen eigenen Kanal in den Android-Einstellungen. Android kann Erinnerungen um einige Minuten verzögern, im
Energiesparmodus auch länger.

**Sprache:** tikr gibt es auf Deutsch, Englisch, Spanisch, Französisch, Italienisch, Niederländisch, Polnisch,
Portugiesisch, Türkisch, Ukrainisch und Chinesisch (vereinfacht und traditionell). „Wie das Gerät“ folgt der
Systemsprache. Ab Android 13 lässt sich die Sprache auch in den Android-Einstellungen der App wählen. Datums- und
Zahlenformate, PDF und Exporte richten sich nach der gewählten Sprache.

**Design:** „System“ folgt dem hellen oder dunklen Modus des Geräts. „Systemfarben“ übernimmt ab Android 12 die
Farben aus dem Hintergrundbild statt der tikr-Farben.

<img src="../images/de/today-dark.png" width="240" alt="Dunkles Design">

**Barrierefreiheit:** Unter *Optionen → Darstellung → Barrierefreiheit*, kostenlos:

- **Farbsehen:** „Standard“, „Rot-Grün-sicher“ oder „Blau-Gelb-sicher“. Die sicheren Varianten ersetzen die
  Farben für „erreicht“/„Plus“, Fehler und Pause durch Farben, die bei der jeweiligen Farbsehschwäche
  unterscheidbar bleiben (z. B. Blau statt Grün, Orange statt Rot). Das gilt auch für den Stopp-Knopf im Widget.
  Neue Projekte bekommen dann Farben aus einer farbsicheren Palette; vorhandene Projekte behalten ihre Farbe.
- **Große Schrift:** tikr folgt der Android-Schriftgröße bis 200 %. Ab 130 % stehen Knöpfe und Kacheln untereinander.
  Im Widget wächst die Schrift nur, soweit seine Größe Platz lässt (höchstens 130 %).
- **Hoher Kontrast:** reines Schwarz und Weiß, kräftigere Schrift und Rahmen um Karten und Knöpfe; auch im Widget.
- **Vibration:** kurze Vibration beim Kommen (einmal kurz), Gehen (zweimal kurz), Pausenbeginn (einmal lang), Pausenende (lang, dann kurz) und Projektwechsel (dreimal sehr kurz) – in der App, im Widget, in der Benachrichtigung und in der Schnellkachel. Standardmäßig aus. Ist in Android die Vibration bei Berührung abgeschaltet, vibriert auch tikr nicht. Befehle von Tasker und übernommene TMetric-Timer lösen keine Vibration aus.
- **Symbole:** Unabhängig von den Einstellungen zeigt tikr die Bedeutung immer zusätzlich als Symbol, z. B. ✓ im
  Ring bei erreichtem Tagesziel und ▲/▼ beim Saldo.

Diese Einstellungen werden im lokalen Backup mitgesichert.

**Bildschirmleser (TalkBack):** tikr liest Zeiten als Wörter vor („7 Stunden 5 Minuten“ statt „7:05 h“), fasst
Zeilen zu einem Satz zusammen (z. B. Projekt, Zeitraum, Notiz und Dauer eines Eintrags), markiert Überschriften
zum schnellen Springen und beschriftet alle Symbol-Knöpfe, auch im Widget. Der Ring auf „Heute“ wird als ein Satz
vorgelesen, die sekündlich laufende Uhr nicht einzeln angesagt.

**Animationen:** Ist in den Android-Einstellungen „Animationen entfernen“ aktiv, verzichtet tikr auf eigene
Animationen (Ring, Übergänge zwischen Seiten und Knöpfen).

### Kalender

Unter *Optionen → Verbindungen → Kalender* wählst du, aus welchen Kalendern Termine als
[Arbeitszeit vorgeschlagen](nextcloud.md#termine-als-arbeitszeit) werden. Das ist die einzige Stelle, an der
Kalender gewählt werden; mehrere Quellen lassen sich kombinieren:

- **Nextcloud:** die Kalender deiner verbundenen Nextcloud, auch geteilte oder nur lesbare. Ist Nextcloud nicht
  verbunden, führt ein Tipp zur Anmeldung.
- **Kalender auf diesem Gerät:** alle Kalender, die auf dem Handy eingerichtet sind, z. B. Google, Outlook/Exchange
  oder über DAVx⁵. tikr fragt dafür einmal nach der Berechtigung „Kalender“ und liest nur. Ist ein Gerätekalender
  derselbe wie ein Nextcloud-Kalender (z. B. über DAVx⁵), ist er hier ausgegraut mit „Wird über Nextcloud
  abgerufen“; so erscheint kein Termin doppelt.
- **CalDAV-Konten:** z. B. iCloud (`https://caldav.icloud.com` mit app-spezifischem Passwort), mailbox.org
  (`https://dav.mailbox.org`), Posteo (`https://posteo.de:8443`), Fastmail (`https://caldav.fastmail.com`), Synology,
  Radicale oder Baïkal. Server-Adresse, Benutzername und Passwort eingeben, **Kalender suchen**, Kalender wählen,
  **Speichern**. Die Kalender werden über die Server-Adresse automatisch gefunden.

**Für alle Kalender** gelten derselbe Zeitraum, dieselben Ausschluss-Stichwörter und derselbe Abrufabstand. Fällt eine Quelle aus, z. B. weil ein Server nicht erreichbar ist, kommen die Vorschläge der übrigen
trotzdem; der Fehler erscheint im Hinweis. In den Vorschlägen steht, aus welchem Kalender ein Termin stammt.

Die Auswahl der Gerätekalender bleibt auf dem Gerät. CalDAV-Konten samt Passwort kommen nur auf Wunsch und
[verschlüsselt](#verbindungen-im-backup) ins lokale Backup.

<img src="../images/de/calendars.png" width="240" alt="Seite Kalender">

**Fehlerbericht:** Ist die App abgestürzt, steht der Bericht in der Hinweis-Karte oben in den Optionen. Über
„Bericht teilen“ kannst du ihn verschicken, z. B. an die Entwickler.

## Lokales Backup

Unter *Optionen → Daten & Export* sicherst du alles Wichtige in eine Datei, ohne Nextcloud. So nimmst du deine Daten
auf ein neues Handy mit oder wechselst zwischen der GitHub- und einer späteren Play-Store-Version.

- **Backup erstellen:** Speicherort im Android-Dateidialog wählen, z. B. Downloads, Google Drive oder die
  Nextcloud-App. Die Datei heißt z. B. `tikr-backup-2026-12-20.json`.
- **Backup einspielen:** Datei wählen. tikr zeigt vorher, wann und mit welcher Version das Backup erstellt wurde, wie
  viele Einträge, Projekte und Kunden es enthält und aus welchem Zeitraum. Dann wählst du:
  - **Zusammenführen:** Das Backup wird mit den Daten auf dem Gerät vereint, die neuere Änderung gewinnt. Vorhandene
    Einträge bleiben erhalten.
  - **Ersetzen:** Einträge, Projekte, Kunden und Zuordnungsregeln auf dem Gerät werden vorher gelöscht (mit
    Sicherheitsabfrage). Ein gerade laufender Timer bleibt erhalten. Ist der
    [Nextcloud-Abgleich](nextcloud.md#backup-und-abgleich) aktiv, können gelöschte Daten von dort zurückkommen.
  - **Einstellungen übernehmen** (Haken, voreingestellt): Sollstunden, Arbeitstage, Pausenregeln, Mindestdauer,
    Erinnerungen, Darstellung samt Barrierefreiheit, Sprache, Update-Suche und Name auf Berichten.

| Im Backup | Nicht im Backup |
|---|---|
| Kunden, Projekte, Tags, Einträge, Löschungen, Tage ohne Soll | Gerätekalender: ihre Auswahl gilt nur auf dem jeweiligen Handy |
| Zuordnungsregeln, übernommene und verworfene Terminvorschläge | ein laufender Timer – das Backup kann ja auch Wochen später eingespielt werden |
| Einstellungen (siehe oben) | Geräte-ID, Warteschlange der Übertragungen |
| Verknüpfungen zu TMetric und die TMetric-Projektzuordnung | |
| **auf Wunsch, verschlüsselt:** [Verbindungen und Zugangsdaten](#verbindungen-im-backup) | |

**Keine doppelten Einträge:** Eingespielte Einträge werden nicht an TMetric, Webhooks oder den Kalender gesendet.
tikr merkt sich außerdem, welcher TMetric-Eintrag zu welchem tikr-Eintrag gehört. Sobald du in der neuen App dasselbe
TMetric-Konto verbindest – vor oder nach dem Einspielen –, werden diese Verknüpfungen und fehlende Projektzuordnungen
übernommen. Änderst du später einen alten Eintrag, wird der vorhandene TMetric-Eintrag angepasst statt ein neuer
angelegt. Kalendertermine und Webhooks erkennen ihre Einträge ohnehin an der Eintrags-ID.

**Versionen:** Ein Backup aus einer neueren tikr-Version lässt sich einspielen, solange sich das Dateiformat nicht
grundlegend geändert hat; Daten, die die ältere Version noch nicht kennt, werden dann übersprungen, und die Vorschau
weist darauf hin. Ist das Format nicht lesbar, lehnt tikr die Datei mit einem Hinweis ab, statt sie halb einzulesen.

### Verbindungen im Backup

Mit dem Haken **Verbindungen und Zugangsdaten mitsichern** (standardmäßig aus, sichtbar sobald eine Verbindung
eingerichtet ist) kommen auch Nextcloud, TMetric, Projektübersicht, eigene Server, Webhooks, Broadcasts, CalDAV-Konten
und das Token für Befehle anderer Apps in die Datei, samt Passwörtern und Tokens.

- **Erstellen:** Du vergibst ein Passwort mit mindestens 12 Zeichen. **tikr speichert es nicht.** Ohne das Passwort
  lassen sich die Verbindungen nicht wiederherstellen, die übrigen Daten schon.
- **Einspielen:** Passwort eingeben und auf **Entschlüsseln** tippen. tikr zeigt jede Verbindung mit ihrer Adresse.
  Prüfe sie, denn dorthin werden deine Zeiten gesendet, und wähle ab, was du nicht brauchst. Verbindungen, die es auf
  dem Gerät schon gibt, bleiben unverändert.
- **Altes Gerät weiter benutzen:** Dann senden beide mit denselben Zugangsdaten. Widerrufst du sie, betrifft das beide.

Verschlüsselt wird mit AES-256-GCM, der Schlüssel entsteht aus dem Passwort (PBKDF2-HMAC-SHA256, 600.000 Runden). Wer
die Datei hat, kann beliebig oft raten; nimm deshalb ein langes Passwort, das du nirgends sonst verwendest.

**Alles andere in der Datei ist nicht verschlüsselt**, auch Kunden, Projekte und Notizen. Bewahre sie so auf wie andere
persönliche Daten.

## Updates

F-Droid und Google Play melden neue Versionen selbst. Hast du die APK von GitHub installiert, sucht tikr einmal
täglich nach einem neuen Release. Ist eines da, erscheint auf **Heute** ein Hinweis mit **Herunterladen** (öffnet die
Release-Seite im Browser) und **Ausblenden** (gilt nur für diese Version). Sind die Benachrichtigungen für Hinweise
eingeschaltet, kommt zusätzlich eine Benachrichtigung.

Unter **Optionen → Über tikr** siehst du den Stand der letzten Prüfung und kannst sofort prüfen, die Suche abschalten
oder auch Vorabversionen melden lassen. tikr fragt dabei nur die öffentliche Release-Liste bei GitHub ab. GitHub
sieht deine IP-Adresse, aber keine Daten aus tikr. Die APK wird nicht selbst heruntergeladen oder installiert.

Wurde tikr über einen Store oder [Obtainium](https://github.com/ImranR98/Obtainium) installiert, sucht tikr nicht
selbst.

## Offline zuerst

tikr speichert alles in einer Datenbank auf dem Handy und braucht kein Konto. Jede Änderung wird für die
angebundenen Dienste in eine Warteschlange gelegt und zugestellt, sobald Netz da ist. Fehlgeschlagene Übertragungen
zeigt die App an; unter *Optionen → Verbindungen* kannst du sie erneut senden.
