# Schnittstellen

Die App hat drei Wege nach außen und einen Weg nach innen:

| Richtung | Weg | Wofür |
|---|---|---|
| raus | **Webhook / REST** | Jedes Ereignis per HTTP an eine URL: eigener Server, n8n, Make, Zapier, Home Assistant, Tool-APIs |
| raus | **Android-Broadcast** | Ereignisse an Apps auf dem Gerät (Tasker, Automate, MacroDroid) |
| raus | **TMetric** | Abgeschlossene Einträge als Zeiteinträge in TMetric, inkl. Änderungen und Löschungen |
| raus | **Export** | CSV, JSON oder iCal über das Teilen-Menü oder als Datei |
| rein | **Befehls-Intents** | Andere Apps starten oder stoppen den Timer oder legen Einträge an |

Schnittstellen werden in der App unter *Optionen → Erweitert* (TMetric unter *Optionen → TMetric*) angelegt. Es können beliebig viele
parallel aktiv sein, jede mit eigenem Ereignisfilter.

## Zuverlässigkeit

Jede Änderung an einem Eintrag schreibt in derselben Datenbanktransaktion ein Ereignis in einen Ausgang
(Outbox). Ein Hintergrundjob (WorkManager) stellt es zu:

- Pro Schnittstelle in Entstehungsreihenfolge. Hängt ein Ereignis, warten die späteren dahinter.
- Vorübergehende Fehler (Netzwerk, HTTP 408/425/429/5xx) werden mit wachsendem Abstand wiederholt
  (30 s, 1 min, 2 min … höchstens 6 h), insgesamt bis zu 25 Versuche.
- Dauerhafte Fehler (andere 4xx, z. B. 400/401/404) werden als *fehlgeschlagen* markiert und lassen sich in
  den Einstellungen erneut senden.
- Jedes Ereignis hat eine feste `event_id` (auch als Header `Idempotency-Key`). Empfänger sollten doppelte
  Zustellungen daran erkennen; der mitgelieferte Server tut das.

## Ereignisformat (Schema-Version 1)

```json
{
  "schema_version": 1,
  "event_id": "5b0c7c2e-…",
  "event": "entry.created",
  "occurred_at": "2026-12-01T10:00:00+01:00",
  "device_id": "a3f1…",
  "app_version": "1.0.0",
  "entry": {
    "id": "e1",
    "start": "2026-12-01T08:00:00+01:00",
    "end": "2026-12-01T10:00:00+01:00",
    "timezone": "Europe/Berlin",
    "local_date": "2026-12-01",
    "break_seconds": 600,
    "duration_seconds": 6600,
    "running": false,
    "paused": false,
    "billable": true,
    "note": "Konzept Startseite",
    "tags": ["Meeting", "Remote"],
    "project": {
      "id": "p1",
      "name": "Website",
      "color": "#1F5F8B",
      "client": { "id": "c1", "name": "Kunde A" },
      "hourly_rate": 90.0,
      "external_ref": "JIRA-42"
    },
    "created_at": "2026-12-01T08:00:00+01:00",
    "updated_at": "2026-12-01T10:00:00+01:00",
    "send_to_tmetric": null
  }
}
```

- `event`: `timer.started` (Kommen), `timer.stopped` (Gehen), `pause.started`, `pause.ended`,
  `entry.created`, `entry.updated`, `entry.deleted`, `test` (nur über „Test senden“).
- `paused` ist `true`, solange gerade eine Pause läuft; `break_seconds` enthält die bisherigen Pausen
  (beim Ausstempeln ggf. auf die gesetzliche Mindestpause aufgefüllt).
- Bei `entry.deleted` enthält `entry` den letzten Stand vor dem Löschen.
- `duration_seconds` ist die Nettozeit (ohne Pause); `null`, solange der Timer läuft (`end` ist dann `null`).
- `updated_at` eignet sich für „letzter Stand gewinnt“, falls Ereignisse in anderer Reihenfolge ankommen.
- `project.external_ref` ist ein frei pflegbares Feld je Projekt, z. B. Ticketnummer, Kostenstelle oder die
  Projekt-ID im Zielsystem.

## Webhook

Standardmäßig wird das komplette Ereignis als JSON per `POST` gesendet. Mitgesendete Header:

| Header | Inhalt |
|---|---|
| `X-ZE-Event` | Ereignistyp |
| `X-ZE-Event-Id`, `Idempotency-Key` | `event_id` |
| `Authorization` | `Bearer <Token>`, wenn ein Token eingetragen ist |
| `X-ZE-Timestamp`, `X-ZE-Signature` | wenn ein HMAC-Geheimnis eingetragen ist (siehe unten) |
| eigene | beliebige weitere Header, z. B. `X-Api-Key: …` (Werte dürfen Platzhalter enthalten) |

### Signatur prüfen

`X-ZE-Signature = "sha256=" + hex(HMAC_SHA256(geheimnis, X-ZE-Timestamp + "." + body))`

```python
import hmac, hashlib, time
def valid(secret: bytes, ts: str, sig: str, body: bytes) -> bool:
    if abs(time.time() - int(ts)) > 300:
        return False
    mac = hmac.new(secret, ts.encode() + b"." + body, hashlib.sha256).hexdigest()
    return hmac.compare_digest("sha256=" + mac, sig)
```

### Eigene Vorlagen (für andere Tools)

Wenn ein Zielsystem ein anderes Format erwartet, kann für URL, Header und Body eine Vorlage mit Platzhaltern
eingetragen werden. Für häufige Fälle gibt es in der App fertige Vorlagen (kompaktes JSON, Chat-Nachricht,
Formular).

| Platzhalter | Beispiel |
|---|---|
| `{{event}}`, `{{event_id}}`, `{{device_id}}` | `entry.created` |
| `{{entry.id}}`, `{{entry.note}}`, `{{entry.start}}`, `{{entry.end}}` | jedes Feld über seinen Pfad |
| `{{entry.project.name}}`, `{{entry.project.client.name}}`, `{{entry.project.external_ref}}` | verschachtelt |
| `{{entry.tags}}` | `Meeting, Remote` |
| `{{entry.duration_minutes}}`, `{{entry.duration_hours}}` | `110`, `1.83` |
| `{{entry.start_date}}`, `{{entry.start_time}}`, `{{entry.end_time}}`, `{{entry.start_epoch}}` | `2026-12-01`, `08:00` |
| `{{entry.project_name}}`, `{{entry.client_name}}` | leer statt fehlend, wenn kein Projekt |
| `{{json:pfad}}` | Wert als JSON-Literal: Zahl, `null`, `"Text"`, `["a","b"]` |
| `{{payload}}` | komplettes Ereignis als JSON |

Werte werden je nach Ort passend maskiert: im JSON-Body JSON-sicher (für die Stelle zwischen
Anführungszeichen), im Formular-Body und in der URL URL-kodiert. Unbekannte Platzhalter werden leer.

Beispiel für ein System, das Minuten und eine Referenz erwartet:

```json
{
  "ticket": {{json:entry.project.external_ref}},
  "date": "{{entry.start_date}}",
  "minutes": {{json:entry.duration_minutes}},
  "comment": "{{entry.note}}"
}
```

## Android-Broadcast (raus)

Aktion (einstellbar): `app.tikr.EVENT`. Optional nur an ein Paket.

Extras: `event`, `event_id`, `entry_id`, `start`, `end`, `running` (boolean), `duration_seconds`,
`duration_minutes` (beide long, `-1` wenn laufend), `project`, `project_id`, `client`, `note`, `tags`
(kommagetrennt), `payload` (komplettes Ereignis als JSON).

**Tasker:** Profil → Ereignis → System → *Intent empfangen* → Aktion `app.tikr.EVENT`.
Die Extras stehen dann als `%event`, `%project`, `%duration_minutes` usw. zur Verfügung.

## Befehls-Intents (rein)

Als **Broadcast** senden, mit Paket `app.tikr` (seit Android 8 werden implizite Broadcasts nicht an
Manifest-Empfänger zugestellt; ohne gesetztes Paket kommt der Befehl nicht an).

| Aktion | Wirkung |
|---|---|
| `app.tikr.action.START_TIMER` | Startet einen Timer (ein laufender wird vorher gestoppt) |
| `app.tikr.action.STOP_TIMER` | Stoppt den laufenden Timer |
| `app.tikr.action.TOGGLE_TIMER` | Stoppt, wenn einer läuft, sonst Start |
| `app.tikr.action.TOGGLE_PAUSE` | Beginnt bzw. beendet eine Pause im laufenden Eintrag |
| `app.tikr.action.ADD_ENTRY` | Legt einen abgeschlossenen Eintrag an |

| Extra | Typ | Bedeutung |
|---|---|---|
| `project` | String | Projektname oder ID; unbekannte Namen werden als Projekt angelegt |
| `note` | String | Notiz |
| `tags` | String | kommagetrennt |
| `billable` | Boolean/String | überschreibt die Projektvorgabe |
| `token` | String | Pflicht, wenn in den Einstellungen ein Token gesetzt ist |
| `start`, `end` | String | nur `ADD_ENTRY`: ISO-8601 (`2026-12-01T08:00`, mit oder ohne Offset), `HH:mm` (heute) oder Epoch-ms |
| `break_minutes` | String/Int | nur `ADD_ENTRY` |

**Tasker:** Aktion *System → Intent senden*: Aktion `app.tikr.action.START_TIMER`, Extra
`project:Website`, Paket `app.tikr`, Ziel *Broadcast Receiver*.

**adb (zum Testen):**

```bash
adb shell am broadcast -a app.tikr.action.START_TIMER -p app.tikr --es project "Website" --es note "Daily"
adb shell am broadcast -a app.tikr.action.STOP_TIMER -p app.tikr
adb shell am broadcast -a app.tikr.action.ADD_ENTRY -p app.tikr \
  --es start 09:00 --es end 12:30 --es break_minutes 15 --es project "Website"
```

## Nextcloud

Einrichtung unter *Optionen → Nextcloud*. Die App speichert nur ein App-Passwort (widerrufbar unter
*Persönliche Einstellungen → Sicherheit*); es wird nicht ins Android-Backup übernommen.

| Funktion | Protokoll | Ziel |
|---|---|---|
| Kalender | CalDAV `PUT`/`DELETE` | `/remote.php/dav/calendars/<user>/<kalender>/<eintrag-id>.ics`, UID `<eintrag-id>@zeiterfassung` |
| Monatsberichte | WebDAV `PUT` | `<Ordner>/Berichte/Stundenzettel JJJJ-MM.pdf` und `.csv` (aktueller und Vormonat) |
| Backup & Abgleich | WebDAV `GET`/`PUT` mit `If-Match` | `<Ordner>/zeiterfassung-daten.json` |
| Termine als Arbeitszeit | CalDAV `REPORT` (calendar-query mit `expand`) | gewählte Kalender, nur lesend |

- Der Kalender ist intern eine Schnittstelle wie ein Webhook: gleiche Warteschlange, Wiederholung und
  Statusanzeige. Laufende Einträge erscheinen erst nach dem Ausstempeln. „Bisherige Einträge übertragen“ schreibt
  alle vorhandenen Einträge auf einmal.
- Abgleich: herunterladen, zusammenführen, nur hochladen, wenn die Datei seit dem Lesen unverändert ist (sonst neu
  lesen). Je Datensatz gewinnt die jüngste Änderung (`updatedAt`); gelöschte Einträge, Projekte, Kunden und Tags
  werden als Löschmarker mitgeführt, damit sie nicht von einem anderen Gerät zurückkommen. Läuft alle 6 Stunden,
  beim App-Start und über „Jetzt abgleichen“.
- Die Datei ist lesbares JSON (`clients`, `projects`, `tags`, `entries`, `tombstones`) und eignet sich auch als
  Quelle für eigene Auswertungen.

### Termine als Arbeitszeit

Unter *Optionen → Nextcloud → Termine als Arbeitszeit* wählst du einen oder mehrere Kalender (auch geteilte,
nur lesbare). Das darf auch der Kalender sein, in den die App selbst schreibt: ihre eigenen Termine (UID
`…@zeiterfassung`) erkennt sie und schlägt sie nicht noch einmal vor.

- **Abruf**: bei jedem Öffnen der App (höchstens einmal pro Minute), im Hintergrund im eingestellten Abstand („Im Hintergrund abrufen“, 15 Minuten bis einmal am Tag, Standard 6 Stunden), beim Öffnen der Vorschläge, nach Änderung der Kalenderauswahl und über „Abrufen“. Gelesen werden
  Termine der letzten 7, 14, 30 oder 60 Tage, die bereits vorbei sind. Serientermine liefert die Nextcloud als
  einzelne Vorkommen.
- **Übersprungen** werden ganztägige Termine, abgesagte (`STATUS:CANCELLED`), als „frei“ markierte
  (`TRANSP:TRANSPARENT`), Einladungen, die du abgelehnt hast (Teilnehmer mit deiner Nextcloud-E-Mail-Adresse und
  `PARTSTAT=DECLINED`), und Termine mit einem Ausschluss-Stichwort in Titel oder Kategorie (Standard: `privat`).
- **Vorschläge**: erscheinen auf dem Heute-Bildschirm. „Übernehmen“ legt einen Eintrag mit Beginn, Ende und dem
  Titel als Notiz an; „Verwerfen“ blendet den Termin dauerhaft aus. Ändert sich ein noch offener Termin, wird der
  Vorschlag angepasst; wird er gelöscht oder abgesagt, verschwindet er. Übernommene Einträge ändern sich nicht mehr
  mit dem Termin. Überschneidet sich ein Vorschlag mit einem vorhandenen Eintrag (z. B. einem Arbeitstag mit
  Kommen/Gehen), weist die App darauf hin.
- **Projektzuordnung**: zuerst gelernte Regeln (genauer Titel eines Termins, den du mit Projekt übernommen hast),
  dann eigene Stichwort-Regeln, die Titel, Ort, Beschreibung und Kategorien durchsuchen; bei mehreren Treffern
  gewinnt das längste Stichwort. Regeln verwaltest du unter *Zuordnungsregeln*. Sie gelten nur auf diesem Gerät.

## TMetric

Einrichtung unter *Optionen → TMetric*. Nötig ist nur ein API-Token aus TMetric
(*Mein Profil → Get new API token*). Das Token gilt ein Jahr, ein neues macht das alte ungültig. Die Anmeldung
auf der TMetric-Webseite (auch Firmen-SSO wie Microsoft) spielt dafür keine Rolle.

- **API**: `https://app.tmetric.com/api/v3`, `Authorization: Bearer <token>`. Nach „Verbinden“ lädt die App
  Konto, Zeitzone und Projekte (`GET /user`, `GET /accounts/<id>/timeentries/projects`).
- **Projekte übernehmen**: Mit „Projekte aus TMetric übernehmen“ wählst du aktive TMetric-Projekte aus, die
  tikr samt Kunde anlegt (vorhandene Kunden werden am Namen erkannt) und gleich dem TMetric-Projekt zuordnet.
  „Abrechenbar“ wird übernommen. Als bereits vorhanden gilt ein Projekt, das schon zugeordnet ist oder gleich
  heißt (gleicher Kunde oder ohne Kunde). Die Übernahme läuft nur auf Knopfdruck, nicht laufend; Änderungen in
  TMetric danach werden nicht nachgezogen.
- **Einträge übernehmen**: Mit „Einträge aus TMetric übernehmen“ lädt tikr die fertigen Einträge eines
  Zeitraums (diese/letzte Woche, dieser/letzter Monat, letzte 30 Tage) und legt die gewählten in tikr an.
  Einträge, die tikr schon kennt (eigene Übertragungen, frühere Übernahmen), werden nicht angeboten;
  Überschneidungen mit vorhandenen tikr-Einträgen sind markiert und nicht vorausgewählt. Fehlende Projekte legt
  tikr an. Übernommene Einträge bleiben mit ihrem TMetric-Eintrag verknüpft: tikr schickt sie nicht erneut,
  Änderungen und Löschungen in tikr ersetzen bzw. löschen genau diesen Eintrag. Laufende Timer werden hier nicht
  übernommen, Änderungen direkt in TMetric danach ebenfalls nicht.
- **Projekte ohne Gegenstück**: Ein tikr-Projekt wird dem fest zugeordneten TMetric-Projekt zugeordnet, sonst
  dem mit gleichem Namen (bei mehreren entscheidet der Kunde) oder per Kennung `tmetric:<id>`. Findet sich keins,
  zeigt die App das in den TMetric-Einstellungen und in der Optionen-Übersicht an. Unter *Erweitert* legst du fest,
  ob solche Einträge ohne Projekt übertragen werden (Projektname vorn in der Notiz, Voreinstellung) oder nur in tikr
  bleiben, bis das Projekt zugeordnet ist. Ist TMetric verbunden, hat der Dialog „Neues Projekt“ bzw. „Projekt
  bearbeiten“ ein Feld „TMetric-Projekt“. tikr legt in TMetric keine Projekte oder Kunden an.
- **Was übertragen wird**: Einträge mit Notiz, Tags (werden in TMetric bei Bedarf angelegt) und „abrechenbar“.
  Die TMetric-Schnittstelle bekommt immer alle Ereignisse, eine Ereignisauswahl gibt es für sie nicht.
- **Laufender Timer**: Startest du in tikr einen Timer, läuft in TMetric ebenfalls einer (Eintrag ohne Ende).
  Projekt- oder Notizänderungen während der Laufzeit werden nachgezogen. Eine Pause beendet den Timer in TMetric,
  nach der Pause startet dort ein neuer. Beim Stoppen ersetzt der fertige Eintrag (Pause vom Ende abgezogen) diese
  Stücke. Ein laufender TMetric-Timer, z. B. aus der Browser-Erweiterung, endet dabei, und TMetric überschreibt
  alles zwischen Timerbeginn und jetzt. Deshalb startet tikr den Timer in TMetric nur, wenn das Ereignis höchstens
  15 Minuten alt ist und der Timer seit höchstens 24 Stunden läuft; sonst (z. B. nach längerer Zeit offline) wird
  nur der fertige Eintrag übertragen.
- **Timer aus TMetric übernehmen** (Schalter, standardmäßig aus): tikr fragt TMetric nach einem laufenden
  Timer, bei offener App jede Minute, sonst etwa alle 15 Minuten (Android-Grenze für Hintergrundarbeit).
  TMetric meldet Starts nicht von sich aus.
  - In TMetric gestartet: tikr startet einen Timer mit der Startzeit, Notiz, Tags und „abrechenbar“ aus TMetric.
    Ein laufender tikr-Timer endet zu diesem Zeitpunkt. Das Projekt kommt über die Zuordnung; fehlt ein
    passendes tikr-Projekt, legt tikr es an (wie „Projekte übernehmen“) und ordnet es zu. Ist das Projekt in tikr
    von der Übertragung ausgenommen, gilt für diesen Eintrag trotzdem „An TMetric senden“.
  - Projekt oder Notiz in TMetric geändert: wird in tikr nachgezogen.
  - In TMetric gestoppt oder gelöscht: tikr stoppt zur Endzeit aus TMetric (bzw. jetzt). TMetric kennt keine
    Pause; eine Pause in TMetric beendet den Timer also auch in tikr.
  - Timer, die tikr selbst nach TMetric geschrieben hat, erkennt es an der Startminute und holt sie nicht erneut.
    Solange eigene Änderungen noch nicht übertragen sind, wartet die Abfrage.
- **Projekt**: feste Zuordnung je Projekt in der App → sonst die externe Kennung des Projekts (TMetric-Projekt-ID,
  optional mit Präfix `tmetric:`) → sonst gleichnamiges TMetric-Projekt (beim Kunden gleichen Namens bevorzugt).
  Ohne Treffer wird der Eintrag ohne Projekt angelegt und der Projektname in die Notiz geschrieben.
- **Zeiten**: TMetric speichert lokale Zeiten in der Zeitzone deines TMetric-Profils, auf die Minute genau. Die
  App rechnet in diese Zeitzone um. Die Pause wird vom Ende des Eintrags abgezogen (TMetric kennt keine Pausen im
  Eintrag). Einträge über Mitternacht werden geteilt (bis 23:59 und ab 00:00), weil TMetric nur Einträge innerhalb
  eines Tages erlaubt.
- **Änderungen und Löschungen**: Die App merkt sich, welche Zeitabschnitte sie für einen Eintrag angelegt hat.
  Bei einer Änderung oder Löschung entfernt sie in TMetric die Einträge, die vollständig in diesen Abschnitten
  liegen, und legt sie bei Bedarf neu an. Andere Einträge des Tages bleiben unberührt.
- **Achtung, Überschneidungen**: TMetric erlaubt keine überlappenden Einträge. Überträgt die App eine Zeit, die
  sich mit einem bestehenden TMetric-Eintrag überschneidet, kürzt oder ersetzt TMetric den bestehenden Eintrag.
  Wer parallel direkt in TMetric erfasst, sollte das beachten.
- **Was nicht übertragen wird**: In der Projektzuordnung kann jedes Projekt auf „Nicht übertragen“ stehen; dazu
  kommt der Schalter „Einträge ohne Projekt übertragen“. Beim Bearbeiten eines Eintrags lässt sich mit „An TMetric
  senden“ davon abweichen; steht der Schalter wieder auf dem Wert der Projektvorgabe, folgt der Eintrag wieder der
  Vorgabe. Nicht übertragene Einträge tragen in den Listen ein Wolken-Symbol. Im Ereignis steht die Abweichung in
  `entry.send_to_tmetric` (`true`/`false`, `null` = Vorgabe).
- **Nachträglich**: Wird ein bereits übertragener Eintrag ausgeschlossen (Schalter, Projektwechsel oder geänderte
  Projektvorgabe), löscht die App ihn in TMetric; wird er eingeschlossen, überträgt sie ihn. Nach dem Ändern der
  Projektvorgaben gilt das für alle bereits übertragenen Einträge der betroffenen Projekte und für deren Einträge
  der letzten 30 Tage.
- „Einträge der letzten 30 Tage übertragen“ schickt bestehende Einträge nachträglich an diese Schnittstelle.

## Mitgelieferter Server

Siehe [`server/`](../server). Endpunkte (alle außer `/health` mit `Authorization: Bearer <ZE_API_TOKEN>`):

| Methode | Pfad | Zweck |
|---|---|---|
| `GET` | `/health` | Lebenszeichen |
| `POST` | `/api/v1/events` | Ereignis der App annehmen (idempotent über `event_id`, „letzter Stand gewinnt“) |
| `GET` | `/api/v1/entries?from=YYYY-MM-DD&to=…&project=…&client=…&billable=true\|false&include_deleted=false` | Einträge |
| `GET` | `/api/v1/reports/summary?from=…&to=…&group_by=project\|client\|day\|tag` (+ `project`, `client`, `billable`) | Summen (nur abgeschlossene Einträge) |
| `GET` | `/api/v1/export.csv?from=…&to=…` (+ `project`, `client`, `billable`) | CSV für Excel |
| `GET` | `/api/v1/projects` | Projekte und Kunden aus den gespeicherten Einträgen (für Filter) |
| `GET` | `/api/v1/events?limit=50` | Zuletzt empfangene Rohereignisse (Fehlersuche) |

Interaktive API-Doku: `http://<server>:8000/docs`. Weboberfläche mit Bericht zum Drucken: `http://<server>:8000/`.
