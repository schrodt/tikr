# Projektübersicht

Eine Projektübersicht liefert die **geteilten Projekte** eines Teams und sammelt **nur deren Zeiten** ein. Eigene und
private Projekte erfährt sie nie.

## Einrichten

*Optionen → Verbindungen → Schnittstelle hinzufügen → Projektübersicht*

| Feld | Bedeutung |
|---|---|
| Adresse | Basisadresse, nur `https://` |
| Zugangsschlüssel | für jede Person ein eigener |
| Person | Kennung an jedem Eintrag, z. B. der Nextcloud-Benutzername (wird vorgeschlagen). Ohne sie wird nichts gesendet; die Einträge warten. |

## Was die App damit macht

- Geteilte Projekte erscheinen ohne Abtippen und sind mit „Geteilt …“ gekennzeichnet. Name und Kunde sind am Handy
  nicht änderbar, die Farbe schon. Inaktive Projekte lassen sich nicht mehr wählen, alte Einträge bleiben.
- Je Eintrag wählst du **Auftragsposition** (bei genau einer aktiven ist sie schon gesetzt) und **Art der Zeit**.
- Arten, die ohne Projekt erlaubt sind (z. B. *intern*), kannst du auch Einträgen ohne Projekt geben.
- An **TMetric** gehen geteilte Projekte nur, wenn du sie im Projekt unter *Übertragen an* anhakst.
- Die Liste wird beim Einrichten und dann alle 6 Stunden geladen und funktioniert ohne Netz weiter.

## Schnittstellendefinition

Alle Anfragen tragen `Authorization: Bearer <Zugangsschlüssel>`.

### `GET {Adresse}/projects`

```json
{
  "projects": [
    {
      "number": "26P9999",
      "name": "Example project",
      "client": "Example customer",
      "active": true,
      "defaultType": "sales",
      "lines": [ { "id": "26P9999-1", "name": "Consulting", "active": true } ]
    }
  ],
  "types": [
    { "id": "customer", "labels": { "de": "Kunde", "en": "Customer" }, "withoutProject": false },
    { "id": "sales",    "labels": { "de": "Vertrieb", "en": "Sales" } },
    { "id": "internal", "labels": { "de": "Intern", "en": "Internal" }, "withoutProject": true },
    { "id": "travel",   "labels": { "de": "Reise", "en": "Travel" } }
  ],
  "defaultType": "customer",
  "daysOff": [ "2027-01-01" ]
}
```

| Feld | Pflicht | Bedeutung |
|---|---|---|
| `projects` | ja | Fehlt es, behält tikr die letzte Liste. Eine leere Liste `[]` archiviert alle geteilten Projekte. |
| `projects[].number`, `name` | ja | Die Nummer ist die feste Kennung. |
| `projects[].client`, `active`, `lines`, `defaultType` | nein | `active` ist ohne Angabe `true`. `defaultType` weicht für dieses Projekt ab. |
| `types[]` | nein | `labels` je Sprache (`de`, `en` …); sonst Englisch, sonst die `id`. |
| `defaultType` | nein | gemeinsame Voreinstellung |
| `daysOff` | nein | [Tage ohne Soll](app.md#heute) dieser Person, nur das Datum. Eine Wahl von Hand hat Vorrang. |

Fehlt ein Projekt in einer späteren Liste, gilt es als inaktiv. Unbekannte Felder werden überlesen.

### `POST {Adresse}/events`

Ein Ereignis je Anfrage, `Content-Type: application/json`, dazu `Idempotency-Key` mit der Ereignis-ID.

```json
{
  "event": "entry.created",
  "id": "8c0f…",
  "person": "alex",
  "project": "26P9999",
  "line": "26P9999-1",
  "type": "customer",
  "start": "2027-01-04T09:00:00+01:00",
  "end": "2027-01-04T10:55:00+01:00",
  "breakSeconds": 600,
  "note": "Weekly meeting",
  "updatedAt": "2027-01-04T10:56:12+01:00"
}
```

- `event`: `entry.created`, `entry.updated` oder `entry.deleted`.
- `project` und `line` können `null` sein: `project` bei Zeiten ohne Projekt, `line` ohne gewählte Position.
- Beim Löschen kommen nur `event`, `id`, `person` und `updatedAt`.
- Laufende Timer und Pausen werden nicht gesendet, nur abgeschlossene Einträge. Stundensätze werden nie gesendet.

**Regeln für den Empfänger**

- `id` bleibt für einen Eintrag gleich. **`entry.updated` mit unbekannter `id` muss den Eintrag anlegen**, `entry.deleted`
  mit unbekannter `id` wird ignoriert.
- Dasselbe Ereignis kann erneut ankommen (gleiche `id` und `updatedAt`).
- `2xx` gilt als zugestellt. Bei `408`, `425`, `429`, `5xx` und ohne Netz versucht tikr es später erneut, in der
  ursprünglichen Reihenfolge. Andere Fehler (z. B. `401`) gelten als dauerhaft; spätere Ereignisse laufen weiter.
- Weiterleitungen (`3xx`) folgt tikr nicht, sondern meldet sie als Fehler.
