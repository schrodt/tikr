"""Prüft, dass der Server die Ereignisse annimmt, die die App tatsächlich erzeugt.

Die Beispieldateien in tests/contract/ werden vom Android-Unit-Test PayloadContractTest erzeugt
(build/contract/). Nach Änderungen am Format dort neu erzeugen und hierher kopieren.
"""
import json
import pathlib

import pytest

from .test_api import AUTH, client  # noqa: F401  (Fixture)

CONTRACT = pathlib.Path(__file__).parent / "contract"


@pytest.mark.parametrize("name", sorted(p.name for p in CONTRACT.glob("*.json")))
def test_app_payload_is_accepted(client, name):  # noqa: F811
    body = (CONTRACT / name).read_text(encoding="utf-8")
    r = client.post("/api/v1/events", content=body, headers={**AUTH, "Content-Type": "application/json"})
    assert r.status_code == 200, r.text
    assert r.json()["applied"] is True
    event = json.loads(body)
    stored = client.get("/api/v1/entries", headers=AUTH).json()
    assert stored[0]["id"] == event["entry"]["id"]
    assert stored[0]["project"]["client"]["name"] == event["entry"]["project"]["client"]["name"]
