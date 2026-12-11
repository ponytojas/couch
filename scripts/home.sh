#!/usr/bin/env bash
# Show or switch the TV's HOME app over adb. AT4K is the fallback launcher.
#   scripts/home.sh show    print the activity HOME resolves to
#   scripts/home.sh at4k    make AT4K the HOME app
#   scripts/home.sh couch   make couch the HOME app (only after Phase 1 acceptance)
# TV_HOST overrides the TV address (default 192.168.4.30:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.30:5555}"
AT4K="com.overdevs.at4k/.MainActivity"
COUCH="dev.ponytojas.couch/.HomeActivity"

tv() { adb -s "$TV" shell "$@" </dev/null; }

current() {
  tv cmd package resolve-activity --brief -a android.intent.action.MAIN \
    -c android.intent.category.HOME | tail -1 | tr -d '\r'
}

set_home() {
  local component=$1
  local pkg=${component%%/*}
  if ! tv pm list packages "$pkg" | grep -qx "package:$pkg"; then
    echo "$pkg is not installed on $TV" >&2
    exit 1
  fi
  tv cmd package set-home-activity "$component" >/dev/null
  local now
  now=$(current)
  if [ "$now" != "$component" ]; then
    echo "HOME is $now, expected $component" >&2
    exit 1
  fi
  tv input keyevent KEYCODE_HOME
  echo "HOME is $now"
}

adb connect "$TV" >/dev/null

case "${1:-show}" in
  show) current ;;
  at4k) set_home "$AT4K" ;;
  couch) set_home "$COUCH" ;;
  *)
    echo "usage: $0 show|at4k|couch" >&2
    exit 2
    ;;
esac
