#!/usr/bin/env bash
# Legt ein Release an (oder ergänzt ein vorhandenes) und hängt Dateien daran – auf GitHub oder Gitea.
#
#   publish-release.sh <tag> <beschreibung.md> <prerelease true|false> <datei>...
#
# Umgebung: SERVER_URL, REPOSITORY (owner/name), TOKEN; auf GitHub zusätzlich GH_TOKEN für die gh-CLI.
# Die Beschreibung wird angehängt, wenn das Release schon existiert (z. B. im Web angelegt), aber nur einmal.
set -euo pipefail

tag="$1"; notes="$2"; prerelease="$3"; shift 3
files=("$@")
marker="$(basename "${files[0]}")"

if [[ "${SERVER_URL%/}" == "https://github.com" ]]; then
  if gh release view "$tag" >/dev/null 2>&1; then
    gh release upload "$tag" "${files[@]}" --clobber
    body="$(gh release view "$tag" --json body -q .body)"
    if ! grep -qF "$marker" <<<"$body"; then
      printf '%s\n\n---\n%s\n' "$body" "$(cat "$notes")" > "$notes.full"
      gh release edit "$tag" --notes-file "$notes.full"
    fi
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
  body="$(json "d.get('body') or ''" <<<"$release")"
  if ! grep -qF "$marker" <<<"$body"; then
    id="$(json "d['id']" <<<"$release")"
    printf '%s' "$body" > "$notes.old"
    payload="$(python3 - "$notes.old" "$notes" <<'EOF'
import json, sys
old, new = open(sys.argv[1]).read(), open(sys.argv[2]).read()
print(json.dumps({"body": (old.rstrip("\n") + "\n\n---\n" + new) if old.strip() else new}))
EOF
)"
    release="$(curl -fsS "${auth[@]}" -H 'Content-Type: application/json' -X PATCH "$api/releases/$id" -d "$payload")"
  fi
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
