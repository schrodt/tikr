"""tikr-Server: nimmt Ereignisse der Android-App entgegen und stellt Auswertungen bereit.

Konfiguration über Umgebungsvariablen:
  ZE_API_TOKEN     Pflicht. Bearer-Token, das App und Abfragen mitsenden müssen.
  ZE_HMAC_SECRET   Optional. Wenn gesetzt, muss jede Ereignis-Anfrage signiert sein.
  ZE_DB_PATH       Pfad zur SQLite-Datei (Standard: ./data/zeiterfassung.db).
  ZE_MAX_SKEW_S    Erlaubte Zeitabweichung der Signatur in Sekunden (Standard: 300).
"""

from __future__ import annotations

import csv
import hashlib
import hmac
import io
import json
import os
import sqlite3
import time
from contextlib import contextmanager
from datetime import date, datetime, timezone
from typing import Iterator, Literal, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request
from fastapi.responses import FileResponse, PlainTextResponse, Response
from pydantic import BaseModel, Field, ValidationError

SCHEMA_VERSION = 1
# Ein Ereignis ist wenige Kilobyte groß; alles darüber wird abgelehnt.
MAX_BODY = 1024 * 1024
# Version des Servers: im Release-Image gesetzt (TIKR_VERSION), sonst "dev".
VERSION = os.environ.get("TIKR_VERSION", "").strip() or "dev"

EventType = Literal[
    "timer.started",
    "timer.stopped",
    "pause.started",
    "pause.ended",
    "entry.created",
    "entry.updated",
    "entry.deleted",
    "test",
]


class Client(BaseModel):
    id: str
    name: str


class Project(BaseModel):
    id: str
    name: str
    color: Optional[str] = None
    client: Optional[Client] = None
    hourly_rate: Optional[float] = None
    external_ref: Optional[str] = None


class Entry(BaseModel):
    id: str
    start: datetime
    end: Optional[datetime] = None
    timezone: Optional[str] = None
    local_date: Optional[date] = None
    break_seconds: int = 0
    duration_seconds: Optional[int] = None
    running: bool = False
    paused: bool = False
    billable: bool = False
    note: str = ""
    tags: list[str] = Field(default_factory=list)
    project: Optional[Project] = None
    created_at: Optional[datetime] = None
    updated_at: datetime


class Event(BaseModel):
    schema_version: int = SCHEMA_VERSION
    event_id: str
    event: EventType
    occurred_at: datetime
    device_id: Optional[str] = None
    app_version: Optional[str] = None
    entry: Optional[Entry] = None


# ---------------------------------------------------------------- Konfiguration


def _settings() -> dict:
    return {
        "token": os.environ.get("ZE_API_TOKEN", ""),
        "hmac": os.environ.get("ZE_HMAC_SECRET", ""),
        "db": os.environ.get("ZE_DB_PATH", os.path.join("data", "zeiterfassung.db")),
        "skew": int(os.environ.get("ZE_MAX_SKEW_S", "300")),
    }


# ---------------------------------------------------------------- Datenbank

SCHEMA = """
CREATE TABLE IF NOT EXISTS events (
    event_id     TEXT PRIMARY KEY,
    event        TEXT NOT NULL,
    entry_id     TEXT,
    device_id    TEXT,
    occurred_at  TEXT NOT NULL,
    received_at  TEXT NOT NULL,
    payload      TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS entries (
    id               TEXT PRIMARY KEY,
    start_utc        TEXT NOT NULL,
    end_utc          TEXT,
    local_date       TEXT NOT NULL,
    break_seconds    INTEGER NOT NULL DEFAULT 0,
    duration_seconds INTEGER,
    billable         INTEGER NOT NULL DEFAULT 0,
    note             TEXT NOT NULL DEFAULT '',
    tags             TEXT NOT NULL DEFAULT '[]',
    project_id       TEXT,
    project_name     TEXT,
    client_name      TEXT,
    hourly_rate      REAL,
    device_id        TEXT,
    updated_at       TEXT NOT NULL,
    deleted          INTEGER NOT NULL DEFAULT 0,
    payload          TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_entries_start ON entries(start_utc);
CREATE INDEX IF NOT EXISTS idx_entries_local_date ON entries(local_date);
"""


@contextmanager
def db() -> Iterator[sqlite3.Connection]:
    path = _settings()["db"]
    if os.path.dirname(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
    conn = sqlite3.connect(path, timeout=10)
    conn.row_factory = sqlite3.Row
    try:
        conn.executescript(SCHEMA)
        yield conn
        conn.commit()
    finally:
        conn.close()


def _utc(value: datetime) -> str:
    if value.tzinfo is None:
        value = value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


def _duration(entry: Entry) -> Optional[int]:
    if entry.duration_seconds is not None:
        return entry.duration_seconds
    if entry.end is None:
        return None
    return max(0, int((entry.end - entry.start).total_seconds()) - entry.break_seconds)


# ---------------------------------------------------------------- Sicherheit


def require_token(authorization: str = Header(default="")) -> None:
    token = _settings()["token"]
    if not token:
        raise HTTPException(500, "ZE_API_TOKEN ist nicht gesetzt")
    expected = f"Bearer {token}"
    if not hmac.compare_digest(authorization.encode(), expected.encode()):
        raise HTTPException(401, "Ungültiges oder fehlendes Token")


def verify_signature(body: bytes, timestamp: str, signature: str) -> None:
    secret = _settings()["hmac"]
    if not secret:
        return
    if not timestamp or not signature:
        raise HTTPException(401, "Signatur fehlt")
    try:
        ts = int(timestamp)
    except ValueError:
        raise HTTPException(401, "Ungültiger Zeitstempel")
    if abs(time.time() - ts) > _settings()["skew"]:
        raise HTTPException(401, "Zeitstempel außerhalb des erlaubten Fensters")
    mac = hmac.new(secret.encode(), f"{timestamp}.".encode() + body, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(f"sha256={mac}", signature):
        raise HTTPException(401, "Signatur stimmt nicht")


# ---------------------------------------------------------------- App

app = FastAPI(title="tikr-Server", version=VERSION)

# ---------------------------------------------------------------- Weboberfläche (nur Ansicht)

WEB_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "web")
WEB_FILES = {
    "": ("index.html", "text/html; charset=utf-8"),
    "app.js": ("app.js", "text/javascript; charset=utf-8"),
    "app.css": ("app.css", "text/css; charset=utf-8"),
    "mark.svg": ("mark.svg", "image/svg+xml"),
}
WEB_HEADERS = {
    "Content-Security-Policy": "default-src 'self'; img-src 'self' data:; object-src 'none'; "
                               "base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "no-referrer",
    "Cache-Control": "no-cache",
}


def _web(name: str) -> FileResponse:
    file, media = WEB_FILES[name]
    return FileResponse(os.path.join(WEB_DIR, file), media_type=media, headers=WEB_HEADERS)


@app.get("/health")
def health() -> dict:
    return {"status": "ok", "version": VERSION, "schema_version": SCHEMA_VERSION}


@app.post("/api/v1/events", dependencies=[Depends(require_token)])
async def receive_event(
    request: Request,
    x_ze_timestamp: str = Header(default=""),
    x_ze_signature: str = Header(default=""),
) -> dict:
    body = bytearray()
    async for chunk in request.stream():
        body += chunk
        if len(body) > MAX_BODY:
            raise HTTPException(413, "Anfrage ist zu groß")
    body = bytes(body)
    verify_signature(body, x_ze_timestamp, x_ze_signature)
    try:
        event = Event.model_validate_json(body)
    except ValidationError as e:
        raise HTTPException(422, json.loads(e.json()))
    if event.schema_version > SCHEMA_VERSION:
        raise HTTPException(422, f"schema_version {event.schema_version} wird nicht unterstützt")
    return _store(event, body.decode("utf-8"))


def _store(event: Event, raw: str) -> dict:
    now = _utc(datetime.now(timezone.utc))
    with db() as conn:
        # In einem Schritt, damit auch zwei gleichzeitige Zustellungen als doppelt erkannt werden.
        inserted = conn.execute(
            "INSERT OR IGNORE INTO events VALUES (?,?,?,?,?,?,?)",
            (
                event.event_id,
                event.event,
                event.entry.id if event.entry else None,
                event.device_id,
                _utc(event.occurred_at),
                now,
                raw,
            ),
        )
        if inserted.rowcount == 0:
            return {"status": "duplicate", "event_id": event.event_id}
        applied = False
        if event.entry is not None and event.event != "test":
            applied = _apply_entry(conn, event)
    return {"status": "stored", "event_id": event.event_id, "applied": applied}


def _apply_entry(conn: sqlite3.Connection, event: Event) -> bool:
    e = event.entry
    assert e is not None
    current = conn.execute("SELECT updated_at FROM entries WHERE id = ?", (e.id,)).fetchone()
    updated = _utc(e.updated_at)
    # Last-write-wins: ältere Stände (z. B. verspätet zugestellt) überschreiben nichts.
    if current is not None and current["updated_at"] > updated:
        return False
    project = e.project
    local_date = (e.local_date or e.start.date()).isoformat()
    conn.execute(
        """
        INSERT INTO entries (id, start_utc, end_utc, local_date, break_seconds, duration_seconds,
                             billable, note, tags, project_id, project_name, client_name, hourly_rate,
                             device_id, updated_at, deleted, payload)
        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
        ON CONFLICT(id) DO UPDATE SET
            start_utc=excluded.start_utc, end_utc=excluded.end_utc, local_date=excluded.local_date,
            break_seconds=excluded.break_seconds, duration_seconds=excluded.duration_seconds,
            billable=excluded.billable, note=excluded.note, tags=excluded.tags,
            project_id=excluded.project_id, project_name=excluded.project_name,
            client_name=excluded.client_name, hourly_rate=excluded.hourly_rate,
            device_id=excluded.device_id, updated_at=excluded.updated_at,
            deleted=excluded.deleted, payload=excluded.payload
        """,
        (
            e.id,
            _utc(e.start),
            _utc(e.end) if e.end else None,
            local_date,
            e.break_seconds,
            _duration(e),
            int(e.billable),
            e.note,
            json.dumps(e.tags, ensure_ascii=False),
            project.id if project else None,
            project.name if project else None,
            project.client.name if project and project.client else None,
            project.hourly_rate if project else None,
            event.device_id,
            updated,
            int(event.event == "entry.deleted"),
            e.model_dump_json(),
        ),
    )
    return True


def _query_entries(
    conn: sqlite3.Connection,
    date_from: Optional[date],
    date_to: Optional[date],
    project: Optional[str],
    include_deleted: bool = False,
    include_running: bool = True,
    client: Optional[str] = None,
    billable: Optional[bool] = None,
) -> list[sqlite3.Row]:
    sql = "SELECT * FROM entries WHERE 1=1"
    args: list = []
    if not include_deleted:
        sql += " AND deleted = 0"
    if not include_running:
        sql += " AND end_utc IS NOT NULL"
    if date_from:
        sql += " AND local_date >= ?"
        args.append(date_from.isoformat())
    if date_to:
        sql += " AND local_date <= ?"
        args.append(date_to.isoformat())
    if project:
        sql += " AND (project_id = ? OR project_name = ?)"
        args += [project, project]
    if client:
        sql += " AND client_name = ?"
        args.append(client)
    if billable is not None:
        sql += " AND billable = ?"
        args.append(int(billable))
    sql += " ORDER BY start_utc"
    return conn.execute(sql, args).fetchall()


@app.get("/api/v1/entries", dependencies=[Depends(require_token)])
def list_entries(
    date_from: Optional[date] = Query(default=None, alias="from"),
    date_to: Optional[date] = Query(default=None, alias="to"),
    project: Optional[str] = None,
    client: Optional[str] = None,
    billable: Optional[bool] = None,
    include_deleted: bool = False,
) -> list[dict]:
    with db() as conn:
        rows = _query_entries(conn, date_from, date_to, project, include_deleted, client=client, billable=billable)
    result = []
    for r in rows:
        item = json.loads(r["payload"])
        item["deleted"] = bool(r["deleted"])
        item["device_id"] = r["device_id"]
        result.append(item)
    return result


@app.get("/api/v1/reports/summary", dependencies=[Depends(require_token)])
def summary(
    date_from: Optional[date] = Query(default=None, alias="from"),
    date_to: Optional[date] = Query(default=None, alias="to"),
    group_by: Literal["project", "client", "day", "tag"] = "project",
    project: Optional[str] = None,
    client: Optional[str] = None,
    billable: Optional[bool] = None,
) -> dict:
    """Summen abgeschlossener Einträge. Laufende Timer werden nicht mitgezählt."""
    with db() as conn:
        rows = _query_entries(conn, date_from, date_to, project, include_running=False, client=client, billable=billable)
    groups: dict[str, dict] = {}
    total = 0
    total_amount = 0.0

    def add(key: str, seconds: int, amount: float) -> None:
        g = groups.setdefault(key, {"key": key, "seconds": 0, "amount": 0.0, "entries": 0})
        g["seconds"] += seconds
        g["amount"] += amount
        g["entries"] += 1

    for r in rows:
        seconds = r["duration_seconds"] or 0
        amount = (seconds / 3600) * r["hourly_rate"] if r["billable"] and r["hourly_rate"] else 0.0
        total += seconds
        total_amount += amount
        if group_by == "project":
            add(r["project_name"] or "(ohne Projekt)", seconds, amount)
        elif group_by == "client":
            add(r["client_name"] or "(ohne Kunde)", seconds, amount)
        elif group_by == "day":
            add(r["local_date"], seconds, amount)
        else:
            tags = json.loads(r["tags"]) or ["(ohne Tag)"]
            for t in tags:
                add(t, seconds, amount)

    items = sorted(groups.values(), key=lambda g: g["key"] if group_by == "day" else -g["seconds"])
    for g in items:
        g["hours"] = round(g["seconds"] / 3600, 2)
        g["amount"] = round(g["amount"], 2)
    return {
        "from": date_from,
        "to": date_to,
        "group_by": group_by,
        "total_seconds": total,
        "total_hours": round(total / 3600, 2),
        "total_amount": round(total_amount, 2),
        "groups": items,
    }


CSV_TEXT = {
    "de": {
        "header": ["id", "datum", "start_utc", "ende_utc", "pause_min", "dauer_h", "projekt", "kunde", "tags", "notiz", "abrechenbar"],
        "yes": "ja", "no": "nein", "decimal": ",", "filename": "zeiterfassung.csv",
    },
    "en": {
        "header": ["id", "date", "start_utc", "end_utc", "break_min", "duration_h", "project", "client", "tags", "note", "billable"],
        "yes": "yes", "no": "no", "decimal": ".", "filename": "tikr.csv",
    },
}


def _csv_text(value: str) -> str:
    """Freitext, den eine Tabellenkalkulation sonst als Formel ausführen würde, als Text kennzeichnen."""
    return "'" + value if value.startswith(("=", "+", "-", "@", "\t", "\r")) else value


@app.get("/api/v1/export.csv", dependencies=[Depends(require_token)], response_class=PlainTextResponse)
def export_csv(
    date_from: Optional[date] = Query(default=None, alias="from"),
    date_to: Optional[date] = Query(default=None, alias="to"),
    project: Optional[str] = None,
    client: Optional[str] = None,
    billable: Optional[bool] = None,
    lang: str = Query(default="de", description="Sprache der Spaltenköpfe und Werte: de (Standard); jede andere Sprache liefert die englische Fassung"),
) -> Response:
    code = (lang or "").strip().lower().split("-")[0] or "de"
    text = CSV_TEXT["de"] if code == "de" else CSV_TEXT["en"]
    with db() as conn:
        rows = _query_entries(conn, date_from, date_to, project, client=client, billable=billable)
    buf = io.StringIO()
    w = csv.writer(buf, delimiter=";")
    w.writerow(text["header"])
    for r in rows:
        dur = r["duration_seconds"]
        w.writerow([
            r["id"], r["local_date"], r["start_utc"], r["end_utc"] or "",
            r["break_seconds"] // 60,
            f"{dur / 3600:.2f}".replace(".", text["decimal"]) if dur is not None else "",
            _csv_text(r["project_name"] or ""), _csv_text(r["client_name"] or ""),
            _csv_text(", ".join(json.loads(r["tags"]))), _csv_text(r["note"]), text["yes"] if r["billable"] else text["no"],
        ])
    return Response("\ufeff" + buf.getvalue(), media_type="text/csv; charset=utf-8",
                    headers={"Content-Disposition": f'attachment; filename="{text["filename"]}"'})


@app.get("/api/v1/events", dependencies=[Depends(require_token)])
def list_events(limit: int = Query(default=50, le=500)) -> list[dict]:
    """Die zuletzt empfangenen Rohereignisse, hilfreich zur Fehlersuche."""
    with db() as conn:
        rows = conn.execute(
            "SELECT event_id, event, entry_id, device_id, occurred_at, received_at FROM events "
            "ORDER BY received_at DESC LIMIT ?", (limit,)
        ).fetchall()
    return [dict(r) for r in rows]



@app.get("/api/v1/projects", dependencies=[Depends(require_token)])
def list_projects() -> dict:
    """Alle Projekte und Kunden, die in gespeicherten Einträgen vorkommen (für Filter)."""
    with db() as conn:
        rows = conn.execute(
            "SELECT project_id, project_name, client_name, COUNT(*) AS n FROM entries WHERE deleted = 0 "
            "GROUP BY project_id, project_name, client_name ORDER BY project_name COLLATE NOCASE"
        ).fetchall()
    projects = [{"id": r["project_id"], "name": r["project_name"], "client": r["client_name"], "entries": r["n"]}
                for r in rows if r["project_name"]]
    clients = sorted({r["client_name"] for r in rows if r["client_name"]}, key=str.lower)
    return {"projects": projects, "clients": clients}

# Zuletzt registriert, damit die API-Pfade (und /health) Vorrang haben.
@app.get("/", include_in_schema=False)
def web_index() -> FileResponse:
    """Weboberfläche. Die Seite selbst ist öffentlich, alle Daten lädt sie mit dem Token über die API."""
    return _web("")


@app.get("/{name}", include_in_schema=False)
def web_asset(name: str) -> FileResponse:
    if name not in WEB_FILES or not name:
        raise HTTPException(404, "Nicht gefunden")
    return _web(name)
