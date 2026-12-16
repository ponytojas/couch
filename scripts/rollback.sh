#!/usr/bin/env bash
# Put a previous couch build back on the TV (couch is the TV's only HOME, so a bad release needs a quick way back).
# scripts/install.sh keeps the last 5 installed APKs in releases/ (gitignored).
#   scripts/rollback.sh list        list the saved builds, newest first
#   scripts/rollback.sh             reinstall the newest saved build that differs from what is installed now
#   scripts/rollback.sh <apk>       reinstall that APK
# Everything goes through scripts/install.sh, so HOME stays couch. TV_HOST overrides the TV address.
set -euo pipefail

TV="${TV_HOST:-192.168.4.23:5555}"
root=$(cd "$(dirname "$0")/.." && pwd)

saved() { ls -1t "$root"/releases/*.apk 2>/dev/null || true; }

case "${1:-}" in
  list)
    saved
    exit 0
    ;;
  "") ;;
  *)
    exec "$root/scripts/install.sh" "$1"
    ;;
esac

[ -n "$(saved)" ] || { echo "no saved builds in $root/releases" >&2; exit 1; }
adb connect "$TV" >/dev/null
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
path=$(adb -s "$TV" shell pm path dev.ponytojas.couch </dev/null | head -1 | tr -d '\r' | sed 's/^package://')
current=none
if [ -n "$path" ] && adb -s "$TV" pull "$path" "$tmp/current.apk" >/dev/null 2>&1; then
  current=$(shasum -a 256 "$tmp/current.apk" | cut -d' ' -f1)
fi
while read -r apk; do
  if [ "$(shasum -a 256 "$apk" | cut -d' ' -f1)" != "$current" ]; then
    echo "reinstalling $apk"
    exec "$root/scripts/install.sh" "$apk"
  fi
done < <(saved)
echo "no saved build differs from the installed one" >&2
exit 1
