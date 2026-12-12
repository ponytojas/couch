#!/usr/bin/env bash
# Send the user's avatar (any PNG, e.g. a Memoji) to couch on the TV. The picture is personal and the repo is
# public: it is never committed or bundled. It is shrunk to about 160 px with sips and streamed through stdin to
# couch's write-only provider (protected by android.permission.DUMP, which only the adb shell holds), which stores
# it in the app's private files. couch crops it to a circle when it draws it.
#   scripts/set-avatar.sh [png]   default: ~/Downloads/memoji.png
# TV_HOST overrides the TV address (default 192.168.4.30:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.30:5555}"
SRC="${1:-$HOME/Downloads/memoji.png}"
[ -f "$SRC" ] || { echo "no such file: $SRC" >&2; exit 1; }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
sips -Z 160 -s format png "$SRC" --out "$tmp/avatar.png" >/dev/null
echo "avatar: $(wc -c <"$tmp/avatar.png" | tr -d ' ') bytes"

adb connect "$TV" >/dev/null
adb -s "$TV" shell content write --uri content://dev.ponytojas.couch.secrets/avatar <"$tmp/avatar.png"
echo "sent; couch picks it up the next time it draws the pill"
