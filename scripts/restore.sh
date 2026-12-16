#!/usr/bin/env bash
# Put a backup made by scripts/backup.sh back on the TV and restart couch. It replaces the current settings that the
# file contains.
#   scripts/restore.sh <file>
# TV_HOST overrides the TV address (default 192.168.4.23:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.23:5555}"
SRC="${1:?usage: scripts/restore.sh <file>}"
grep -q '^order=' "$SRC" || { echo "not a couch backup: $SRC" >&2; exit 1; }

adb connect "$TV" >/dev/null
adb -s "$TV" shell content write --uri content://dev.ponytojas.couch.backup/settings <"$SRC"
sleep 2
# The running couch keeps its settings in memory: start it again on the restored ones.
adb -s "$TV" shell 'am force-stop dev.ponytojas.couch; input keyevent 3' </dev/null
echo "restored: $SRC"
