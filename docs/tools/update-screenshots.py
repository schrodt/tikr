#!/usr/bin/env python3
"""Übernimmt die Screenshots für README und Doku nach docs/images/<sprache>/.

Vorher erzeugen:
  App:    cd android && ./gradlew testFossDebugUnitTest -PappVersion=<version> --tests 'app.tikr.docs.Docs*'
          (schreibt nach android/app/build/docs-screenshots/<sprache>/)
  Server: optional web.png und web-report.png (Weboberfläche, 1200 px breit) in
          android/app/build/docs-screenshots/<sprache>/ ablegen.

Braucht Pillow (pip install pillow).
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "android/app/build/docs-screenshots"
DST = ROOT / "docs/images"
PHONE_W = 400          # Breite der Handy-Screenshots in der Doku
OVERVIEW = ["today", "entries", "reports", "options"]


def save(img: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").quantize(256, dither=Image.Dither.NONE).save(path, optimize=True)


for lang_dir in sorted(p for p in SRC.iterdir() if p.is_dir()):
    out = DST / lang_dir.name
    phones = {}
    for f in sorted(lang_dir.glob("*.png")):
        img = Image.open(f)
        if f.stem.startswith("widget"):
            img.thumbnail((560, 560))
            img = img.convert("RGBA")
            bg = Image.new("RGBA", img.size, (238, 238, 238, 255))
            bg.alpha_composite(img)
            img = bg
        elif f.stem.startswith("web"):
            pass
        else:
            img = img.resize((PHONE_W, round(img.height * PHONE_W / img.width)), Image.LANCZOS)
            phones[f.stem] = img
        save(img, out / f.name)
    if all(k in phones for k in OVERVIEW):
        gap, w, h = 24, PHONE_W, phones["today"].height
        sheet = Image.new("RGB", (len(OVERVIEW) * w + (len(OVERVIEW) - 1) * gap, h), (255, 255, 255))
        for i, k in enumerate(OVERVIEW):
            sheet.paste(phones[k], (i * (w + gap), 0))
        save(sheet, out / "overview.png")
    print(lang_dir.name, "->", out.relative_to(ROOT), len(list(out.glob("*.png"))), "Bilder")
