#!/usr/bin/env bash
# Legt ein Release an (oder ergänzt ein vorhandenes) und hängt Dateien daran – auf GitHub oder Gitea.
#
#   publish-release.sh <tag> <beschreibung.md> <prerelease true|false> <datei>...
#
# Umgebung: SERVER_URL, REPOSITORY (owner/name), TOKEN; auf GitHub zusätzlich GH_TOKEN für die gh-CLI.
# Die Beschreibung wird angehängt, wenn das Release schon existiert (z. B. im Web angelegt). Steht sie dort schon
# (erneuter Lauf), wird sie ersetzt, damit z. B. die Prüfsumme zur neu angehängten Datei passt.
set -euo pipefail

tag="$1"; notes="$2"; prerelease="$3"; shift 3
files=("$@")

# Beschreibung des Releases mit den neuen Hinweisen zusammenführen: ab der ersten Zeile der Hinweise ersetzen,
# sonst nach einem Trenner anhängen.
merge_notes() {  # <alte-beschreibung-datei> <hinweise-datei> -> stdout
  python3 - "$1" "$2" <<'EOF'
import sys
old, new = open(sys.argv[1]).read(), open(sys.argv[2]).read()
first = new.strip().splitlines()[0] if new.strip() else ""
i = old.find(first) if first else -1
if i >= 0:
    old = old[:i].rstrip()
    if old.endswith("---"):
        old = old[:-3].rstrip()
old = old.rstrip("\n")
print((old + "\n\n---\n" + new) if old.strip() else new, end="")
EOF
}

if [[ "${SERVER_URL%/}" == "https://github.com" ]]; then
  if gh release view "$tag" >/dev/null 2>&1; then
    gh release upload "$tag" "${files[@]}" --clobber
    gh release view "$tag" --json body -q .body > "$notes.old"
    merge_notes "$notes.old" "$notes" > "$notes.full"
    gh release edit "$tag" --notes-file "$notes.full"
  else
    flags=()
    if [ "$prerelease" = "true" ]; then flags+=(--prerelease); fi
    gh release create "$tag" "${files[@]}" --title "$tag" --generate-notes --notes-file "$notes" "${flags[@]}"
  fi
  exit 0
fi

# ---------------------------------------------------------------- Gitea (und Forgejo)
api="${SERVER_URL%/}/api/v1/repos/$REPOSITORY"
auth=(-H "Authorization: token $TOKEN")

json() { python3 -c "import json,sys; d=json.load(sys.stdin); print($1)"; }

release="$(curl -fsS "${auth[@]}" "$api/releases/tags/$tag" 2>/dev/null || true)"
if [ -z "$release" ]; then
  payload="$(python3 - "$tag" "$notes" "$prerelease" <<'EOF'
import json, sys
tag, notes, pre = sys.argv[1], open(sys.argv[2]).read(), sys.argv[3] == "true"
print(json.dumps({"tag_name": tag, "name": tag, "body": notes, "prerelease": pre, "draft": False}))
EOF
)"
  release="$(curl -fsS "${auth[@]}" -H 'Content-Type: application/json' -X POST "$api/releases" -d "$payload")"
else
  id="$(json "d['id']" <<<"$release")"
  json "d.get('body') or ''" <<<"$release" > "$notes.old"
  merge_notes "$notes.old" "$notes" > "$notes.full"
  payload="$(python3 -c "import json,sys; print(json.dumps({'body': open(sys.argv[1]).read()}))" "$notes.full")"
  release="$(curl -fsS "${auth[@]}" -H 'Content-Type: application/json' -X PATCH "$api/releases/$id" -d "$payload")"
fi

id="$(json "d['id']" <<<"$release")"
for f in "${files[@]}"; do
  name="$(basename "$f")"
  # Gleichnamigen Anhang ersetzen, damit ein erneuter Lauf nicht doppelt anhängt.
  old="$(curl -fsS "${auth[@]}" "$api/releases/$id/assets" | json "next((a['id'] for a in d if a['name'] == '$name'), '')")"
  if [ -n "$old" ]; then curl -fsS "${auth[@]}" -X DELETE "$api/releases/$id/assets/$old" >/dev/null; fi
  curl -fsS "${auth[@]}" -F "attachment=@$f" "$api/releases/$id/assets?name=$name" >/dev/null
  echo "angehängt: $name"
done
