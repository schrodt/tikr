import hashlib
import hmac
import json
import time
import uuid

import pytest
from fastapi.testclient import TestClient

TOKEN = "test-token"
AUTH = {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture()
def client(tmp_path, monkeypatch):
    monkeypatch.setenv("ZE_API_TOKEN", TOKEN)
    monkeypatch.setenv("ZE_DB_PATH", str(tmp_path / "t.db"))
    monkeypatch.delenv("ZE_HMAC_SECRET", raising=False)
    from app.main import app

    return TestClient(app)


def event(kind="entry.created", entry_id=None, updated="2026-12-01T10:00:00+01:00", **entry):
    e = {
        "id": entry_id or str(uuid.uuid4()),
        "start": "2026-12-01T08:00:00+01:00",
        "end": "2026-12-01T10:00:00+01:00",
        "timezone": "Europe/Berlin",
        "local_date": "2026-12-01",
        "break_seconds": 600,
        "duration_seconds": 6600,
        "running": False,
        "billable": True,
        "note": "Konzept",
        "tags": ["Meeting"],
        "project": {"id": "p1", "name": "Website", "hourly_rate": 90.0,
                    "client": {"id": "c1", "name": "Kunde A"}},
        "updated_at": updated,
    }
    e.update(entry)
    return {
        "schema_version": 1,
        "event_id": str(uuid.uuid4()),
        "event": kind,
        "occurred_at": updated,
        "device_id": "dev-1",
        "entry": e,
    }


def test_requires_token(client):
    assert client.post("/api/v1/events", json=event()).status_code == 401


def test_store_and_list(client):
    ev = event()
    r = client.post("/api/v1/events", json=ev, headers=AUTH)
    assert r.status_code == 200, r.text
    assert r.json()["status"] == "stored"
    # Wiederholte Zustellung desselben Ereignisses ist idempotent.
    assert client.post("/api/v1/events", json=ev, headers=AUTH).json()["status"] == "duplicate"
    entries = client.get("/api/v1/entries", headers=AUTH).json()
    assert len(entries) == 1 and entries[0]["note"] == "Konzept"


def test_last_write_wins_and_delete(client):
    eid = str(uuid.uuid4())
    client.post("/api/v1/events", json=event(entry_id=eid, note="neu", updated="2026-12-01T12:00:00+01:00"), headers=AUTH)
    r = client.post("/api/v1/events", json=event("entry.updated", entry_id=eid, note="alt",
                                                 updated="2026-12-01T11:00:00+01:00"), headers=AUTH)
    assert r.json()["applied"] is False
    assert client.get("/api/v1/entries", headers=AUTH).json()[0]["note"] == "neu"
    client.post("/api/v1/events", json=event("entry.deleted", entry_id=eid, updated="2026-12-01T13:00:00+01:00"), headers=AUTH)
    assert client.get("/api/v1/entries", headers=AUTH).json() == []
    assert len(client.get("/api/v1/entries?include_deleted=true", headers=AUTH).json()) == 1


def test_summary(client):
    client.post("/api/v1/events", json=event(), headers=AUTH)
    client.post("/api/v1/events", json=event(project=None, billable=False, duration_seconds=3600), headers=AUTH)
    client.post("/api/v1/events", json=event("timer.started", end=None, running=True, duration_seconds=None), headers=AUTH)
    s = client.get("/api/v1/reports/summary?from=2026-12-01&to=2026-12-31", headers=AUTH).json()
    assert s["total_seconds"] == 6600 + 3600
    assert s["total_amount"] == 165.0
    assert {g["key"] for g in s["groups"]} == {"Website", "(ohne Projekt)"}
    tags = client.get("/api/v1/reports/summary?group_by=tag", headers=AUTH).json()
    assert tags["groups"][0]["key"] == "Meeting"


def test_csv(client):
    client.post("/api/v1/events", json=event(), headers=AUTH)
    r = client.get("/api/v1/export.csv", headers=AUTH)
    assert r.status_code == 200
    assert "Website" in r.text and "1,83" in r.text


def test_hmac(client, monkeypatch):
    monkeypatch.setenv("ZE_HMAC_SECRET", "geheim")
    body = json.dumps(event()).encode()
    assert client.post("/api/v1/events", content=body, headers=AUTH).status_code == 401
    ts = str(int(time.time()))
    sig = "sha256=" + hmac.new(b"geheim", ts.encode() + b"." + body, hashlib.sha256).hexdigest()
    h = {**AUTH, "X-ZE-Timestamp": ts, "X-ZE-Signature": sig, "Content-Type": "application/json"}
    assert client.post("/api/v1/events", content=body, headers=h).status_code == 200
    h["X-ZE-Signature"] = "sha256=" + "0" * 64
    assert client.post("/api/v1/events", content=body, headers=h).status_code == 401


def test_web_ui_is_served_with_security_headers(client):
    r = client.get("/")
    assert r.status_code == 200
    assert r.headers["content-type"].startswith("text/html")
    assert "app.js" in r.text
    csp = r.headers["content-security-policy"]
    assert "default-src 'self'" in csp and "frame-ancestors 'none'" in csp
    assert r.headers["x-content-type-options"] == "nosniff"
    for name, media in [("app.js", "text/javascript"), ("app.css", "text/css"), ("mark.svg", "image/svg+xml")]:
        a = client.get(f"/{name}")
        assert a.status_code == 200 and a.headers["content-type"].startswith(media)
    # Keine Daten ohne Token, keine fremden Dateien, API-Pfade haben Vorrang.
    assert client.get("/main.py").status_code == 404
    assert client.get("/..%2Fmain.py").status_code == 404
    assert client.get("/api/v1/entries").status_code == 401
    assert client.get("/health").json()["status"] == "ok"
    assert client.get("/docs").status_code == 200


def test_filters_and_projects(client):
    other = {"id": "p2", "name": "Support", "hourly_rate": 60.0, "client": {"id": "c2", "name": "Kunde B"}}
    client.post("/api/v1/events", json=event(), headers=AUTH)                                   # Website / Kunde A, abrechenbar
    client.post("/api/v1/events", json=event(project=other, billable=False, duration_seconds=1800), headers=AUTH)
    client.post("/api/v1/events", json=event(project=None, billable=False, duration_seconds=900), headers=AUTH)
    meta = client.get("/api/v1/projects", headers=AUTH).json()
    assert [p["name"] for p in meta["projects"]] == ["Support", "Website"]
    assert meta["clients"] == ["Kunde A", "Kunde B"]
    assert client.get("/api/v1/projects").status_code == 401

    def notes(qs):
        return len(client.get(f"/api/v1/entries?{qs}", headers=AUTH).json())
    assert notes("") == 3
    assert notes("client=Kunde%20B") == 1
    assert notes("project=p1") == 1
    assert notes("billable=true") == 1
    assert notes("billable=false") == 2
    s = client.get("/api/v1/reports/summary?client=Kunde%20A", headers=AUTH).json()
    assert s["total_seconds"] == 6600 and s["total_amount"] == 165.0
    csv_text = client.get("/api/v1/export.csv?billable=true", headers=AUTH).text
    assert "Website" in csv_text and "Support" not in csv_text


def test_version_from_environment(client, monkeypatch):
    import importlib
    import app.main as m
    assert client.get("/health").json()["version"] == m.VERSION
    monkeypatch.setenv("TIKR_VERSION", "0.5.4")
    m2 = importlib.reload(m)
    try:
        c = TestClient(m2.app)
        assert c.get("/health").json()["version"] == "0.5.4"
        assert c.get("/openapi.json").json()["info"]["version"] == "0.5.4"
    finally:
        monkeypatch.delenv("TIKR_VERSION")
        importlib.reload(m)


def _csv_lines(client, qs=""):
    r = client.get(f"/api/v1/export.csv{qs}", headers=AUTH)
    assert r.status_code == 200
    return r, r.text.lstrip("\ufeff").splitlines()


def test_csv_default_is_german(client):
    client.post("/api/v1/events", json=event(), headers=AUTH)
    client.post("/api/v1/events", json=event(project=None, billable=False, duration_seconds=900), headers=AUTH)
    for qs in ["", "?lang=de", "?lang=de-AT", "?lang="]:
        r, lines = _csv_lines(client, qs)
        assert lines[0] == "id;datum;start_utc;ende_utc;pause_min;dauer_h;projekt;kunde;tags;notiz;abrechenbar"
        assert ";1,83;" in r.text and ";0,25;" in r.text
        assert lines[1].endswith(";ja") or lines[2].endswith(";ja")
        assert any(l.endswith(";nein") for l in lines[1:])
        assert 'filename="zeiterfassung.csv"' in r.headers["content-disposition"]


def test_csv_english(client):
    client.post("/api/v1/events", json=event(), headers=AUTH)
    client.post("/api/v1/events", json=event(project=None, billable=False, duration_seconds=900), headers=AUTH)
    for qs in ["?lang=en", "?lang=EN&billable=false", "?lang=fr", "?lang=zh-Hant"]:
        r, lines = _csv_lines(client, qs)
        assert lines[0] == "id;date;start_utc;end_utc;break_min;duration_h;project;client;tags;note;billable"
        assert 'filename="tikr.csv"' in r.headers["content-disposition"]
        assert ",83" not in r.text and ";ja" not in r.text and ";nein" not in r.text
    r, lines = _csv_lines(client, "?lang=en")
    assert ";1.83;" in r.text and ";0.25;" in r.text
    assert sorted(l.rsplit(";", 1)[1] for l in lines[1:]) == ["no", "yes"]


def test_group_amounts_are_rounded_only_at_the_end(client):
    project = {"id": "p1", "name": "Website", "hourly_rate": 80.0}
    for _ in range(200):
        client.post("/api/v1/events", json=event(duration_seconds=100, project=project), headers=AUTH)
    r = client.get("/api/v1/reports/summary", headers=AUTH).json()
    assert r["total_amount"] == r["groups"][0]["amount"] == 444.44


def test_csv_text_is_never_a_formula(client):
    client.post("/api/v1/events", json=event(note="=1+1", tags=["@x"], project={"id": "p", "name": "-P"}), headers=AUTH)
    _, lines = _csv_lines(client)
    assert ";'-P;;'@x;'=1+1;ja" in lines[1]


def test_large_requests_are_rejected(client):
    assert client.post("/api/v1/events", json=event(note="a" * 1_100_000), headers=AUTH).status_code == 413
    assert client.post("/api/v1/events", json=event(note="a" * 900_000), headers=AUTH).status_code == 200


def test_simultaneous_duplicates(client):
    from concurrent.futures import ThreadPoolExecutor

    e = event()
    with ThreadPoolExecutor(8) as pool:
        results = list(pool.map(lambda _: client.post("/api/v1/events", json=e, headers=AUTH), range(8)))
    assert [r.status_code for r in results] == [200] * 8
    assert sorted(r.json()["status"] for r in results) == ["duplicate"] * 7 + ["stored"]
