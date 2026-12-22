[English](../en/interfaces.md) · **Deutsch**

# Schnittstellen

Die App hat drei Wege nach außen und einen Weg nach innen:

| Richtung | Weg | Wofür |
|---|---|---|
| raus | **Webhook / REST** | Jedes Ereignis per HTTP an eine URL: eigener Server, n8n, Make, Zapier, Home Assistant, Tool-APIs |
| raus | **Android-Broadcast** | Ereignisse an Apps auf dem Gerät (Tasker, Automate, MacroDroid) |
| raus | **Nextcloud, TMetric, Projektübersicht** | eigene Seiten: [Nextcloud](nextcloud.md), [TMetric](tmetric.md), [Projektübersicht](overview.md) |
| raus | **Export** | CSV, JSON oder iCal über das Teilen-Menü oder als Datei |
| rein | **Befehls-Intents** | Andere Apps starten oder stoppen den Timer oder legen Einträge an |

Webhooks und Broadcasts legst du unter *Optionen → Verbindungen → Verbindung hinzufügen* an. Es können beliebig viele parallel aktiv sein,
jede mit eigenem Ereignisfilter und eigener [Projektauswahl](app.md#übertragen-an). Den [tikr-Server](server.md) richtest du unter *Optionen → Verbindungen → Eigener Server* ein.

## Zuverlässigkeit

Jede Änderung an einem Eintrag schreibt in derselben Datenbanktransaktion ein Ereignis in einen Ausgang
(Outbox). Ein Hintergrundjob (WorkManager) stellt es zu:

- Pro Schnittstelle in Entstehungsreihenfolge. Hängt ein Ereignis, warten die späteren dahinter.
- Vorübergehende Fehler (Netzwerk, HTTP 408/425/429/5xx) werden mit wachsendem Abstand wiederholt
  (30 s, 1 min, 2 min … höchstens 6 h). Ist der Empfänger nicht erreichbar, wartet das Ereignis beliebig lange.
  Antwortet er immer wieder mit einem Serverfehler wie 500, gibt tikr nach 25 Versuchen auf.
- Weiterleitungen: Bei 301 und 302 käme beim Ziel nur ein leerer Abruf an. tikr meldet das als dauerhaften Fehler und
  nennt die neue Adresse (Ausnahme: Google Apps Script). 307 und 308 funktionieren.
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
    "breaks": [{ "start": "2026-12-01T09:00:00+01:00", "end": "2026-12-01T09:10:00+01:00" }],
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
- `breaks` listet die gestempelten Pausen mit Beginn und Ende. Pausen ohne Uhrzeit (von Hand eingetragen oder
  gesetzlich aufgefüllt) zählen nur in `break_seconds`; die Liste kann deshalb kürzer sein oder leer.
- Bei `entry.deleted` enthält `entry` den letzten Stand vor dem Löschen. Das Ereignis kommt auch, wenn der Eintrag in
  tikr noch besteht, aber nicht mehr an dieses Ziel gehen soll; dann fehlen Projekt, Notiz und Tags.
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

Das Token für Befehle legst du unter *Optionen → Verbindungen → Steuerung durch andere Apps* fest („Token erzeugen“).
Ist es leer, nimmt tikr Befehle von jeder App auf dem Gerät an; ein Token ist deshalb empfohlen.
Fehlt es nach einer Wiederherstellung aus dem Android-Backup, lehnt tikr Befehle ab, bis du es neu einträgst.

## Export

Unter *Berichte → Export dieses Zeitraums* und *Optionen → Daten & Export* gibt es:

| Format | Inhalt |
|---|---|
| CSV | eine Zeile je Eintrag, Semikolon-getrennt, für Excel; Spaltennamen in der App-Sprache |
| JSON | Einträge mit Projekten, Kunden und Tags |
| iCal | jeder Eintrag als Termin, z. B. zum Import in einen Kalender |
| PDF | Stundenzettel mit Tagesübersicht, Zusammenfassung und Unterschriftszeilen |

