#!/usr/bin/env python3
"""Übernimmt die Bilder für den Google-Play-Eintrag nach fastlane/metadata/android/<sprache>/images/.

Vorher erzeugen (Smartphone 1080 × 1920, Tablets 1350 × 2400 und 2560 × 1440, schreibt nach android/app/build/):
  cd android && TIKR_STORE_TABLETS=1 ./gradlew testFossDebugUnitTest -PappVersion=<version> --tests 'app.tikr.docs.Store*'
Die Feature-Grafik entsteht separat mit: node docs/tools/make-feature-graphic.js

Braucht Pillow (pip install pillow).
"""
import shutil
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "android/app/build"
DST = ROOT / "fastlane/metadata/android"
LANGS = {"de": "de-DE", "en": "en-US"}
# Quelle → Zielordner und Reihenfolge im Store (höchstens 8 je Gerät)
SETS = {
    "store-screenshots": ("phoneScreenshots", ["today", "today-private", "entries", "reports", "projects", "connections", "calendars", "today-dark"]),
    "store-tablet7": ("sevenInchScreenshots", ["today", "today-private", "entries", "reports", "today-dark"]),
    "store-tablet10": ("tenInchScreenshots", ["today", "today-private", "entries", "reports", "today-dark"]),
}

for short, locale in LANGS.items():
    images = DST / locale / "images"
    for source, (folder, shots) in SETS.items():
        target = images / folder
        if target.exists():
            shutil.rmtree(target)
        target.mkdir(parents=True)
        for i, name in enumerate(shots, 1):
            img = Image.open(BUILD / source / short / f"{name}.png").convert("RGB")
            img.save(target / f"{i}_{name}.png", optimize=True)
    shutil.copy(ROOT / "docs/brand/play-store-icon-512.png", images / "icon.png")
    print(locale, "ok")
