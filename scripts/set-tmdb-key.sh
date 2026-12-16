#!/usr/bin/env bash
# Send your TMDB key (v3 API key or v4 read token) to couch on the TV. The key is read without echo, goes through
# stdin (never argv, so it is not in the process list or shell history) to couch's write-only provider (protected
# by android.permission.DUMP, held only by the adb shell) and ends up in the app's private, non-backed-up files.
#   scripts/set-tmdb-key.sh
# TV_HOST overrides the TV address (default 192.168.4.23:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.23:5555}"
read -rs -p "TMDB key (hidden): " KEY
echo
[ -n "$KEY" ] || { echo "empty key, nothing sent" >&2; exit 1; }

adb connect "$TV" >/dev/null
printf '%s' "$KEY" | adb -s "$TV" shell content write --uri content://dev.ponytojas.couch.secrets/tmdb_key
unset KEY
echo "sent; open couch settings (Ajustes de couch) to see whether TMDB accepted it"
