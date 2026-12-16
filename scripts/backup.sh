#!/usr/bin/env bash
# Save couch's settings from the TV: my list, seen and dismissed titles, dock order, hidden and muted apps, input
# names. Not the TMDB key nor the avatar (scripts/set-*.sh put those back).
#   scripts/backup.sh [file]   default: backups/couch-<date>.txt (gitignored: it is personal)
# TV_HOST overrides the TV address (default 192.168.4.23:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.23:5555}"
root=$(cd "$(dirname "$0")/.." && pwd)
out="${1:-$root/backups/couch-$(date +%Y%m%d-%H%M%S).txt}"
mkdir -p "$(dirname "$out")"

tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT
adb connect "$TV" >/dev/null
adb -s "$TV" exec-out content read --uri content://dev.ponytojas.couch.backup/settings </dev/null >"$tmp"
# Every couch that has drawn its home screen has a dock order: without it this is an error text, not a backup.
grep -q '^order=' "$tmp" || { echo "no valid backup received, nothing saved" >&2; exit 1; }
cp "$tmp" "$out"
echo "saved: $out ($(wc -l <"$out" | tr -d ' ') settings)"
