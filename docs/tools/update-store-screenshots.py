#!/usr/bin/env python3
"""Übernimmt die Bilder für den Google-Play-Eintrag nach fastlane/metadata/android/<sprache>/images/.

Vorher erzeugen (1080 × 1920, schreibt nach android/app/build/store-screenshots/<sprache>/):
  cd android && ./gradlew testFossDebugUnitTest -PappVersion=<version> --tests 'app.tikr.docs.Store*'
Die Feature-Grafik entsteht separat mit: node docs/tools/make-feature-graphic.js

Braucht Pillow (pip install pillow).
"""
import shutil
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "android/app/build/store-screenshots"
DST = ROOT / "fastlane/metadata/android"
LANGS = {"de": "de-DE", "en": "en-US"}
# Reihenfolge im Store (höchstens 8)
SHOTS = ["today", "entries", "reports", "projects", "connections", "calendars", "today-dark"]

for short, locale in LANGS.items():
    images = DST / locale / "images"
    phone = images / "phoneScreenshots"
    if phone.exists():
        shutil.rmtree(phone)
    phone.mkdir(parents=True)
    for i, name in enumerate(SHOTS, 1):
        img = Image.open(SRC / short / f"{name}.png").convert("RGB")
        img.save(phone / f"{i}_{name}.png", optimize=True)
    shutil.copy(ROOT / "docs/brand/play-store-icon-512.png", images / "icon.png")
    print(locale, "ok")
