#!/bin/sh
# Startet den Server ohne root-Rechte. Gehört der Datenordner schon einem anderen Benutzer (z. B. "apps" auf
# TrueNAS), läuft der Server als dieser; gehört er root, bekommt ihn der Benutzer 10001.
# Lassen sich die Rechte nicht anpassen, läuft der Server wie früher als root weiter, statt auszufallen.
set -e

if [ "$(id -u)" = 0 ]; then
    db="${ZE_DB_PATH:-/data/zeiterfassung.db}"
    dir="$(dirname "$db")"
    mkdir -p "$dir"
    uid="$(stat -c %u "$dir")"
    gid="$(stat -c %g "$dir")"
    # Nur einen eigenen Datenordner übereignen, nie das Wurzelverzeichnis.
    if [ "$uid" = 0 ] && [ "$(realpath "$dir")" != / ]; then
        uid=10001
        gid=10001
        chown "$uid:$gid" "$dir" 2>/dev/null || true
    fi
    if [ "$uid" != 0 ]; then
        for file in "$db" "$db-journal" "$db-wal" "$db-shm"; do
            if [ -e "$file" ]; then chown "$uid:$gid" "$file" 2>/dev/null || true; fi
        done
        if setpriv --reuid "$uid" --regid "$gid" --clear-groups \
            sh -c '[ -w "$1" ] && [ -x "$1" ] && { [ ! -e "$2" ] || [ -w "$2" ]; }' sh "$dir" "$db" 2>/dev/null; then
            exec setpriv --reuid "$uid" --regid "$gid" --clear-groups "$@"
        fi
    fi
    echo "Hinweis: Rechte an $dir lassen sich nicht anpassen, der Server läuft als root." >&2
fi
exec "$@"
