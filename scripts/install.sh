#!/usr/bin/env bash
# Install a couch APK on the TV without changing which app is HOME.
# Installing a package with a HOME activity resets the TV's preferred HOME, so this records the current HOME
# first and sets it again afterwards.
#   scripts/install.sh [apk]   default: app/build/outputs/apk/release/app-release.apk
# TV_HOST overrides the TV address (default 192.168.4.30:5555).
set -euo pipefail

TV="${TV_HOST:-192.168.4.30:5555}"
APK="${1:-app/build/outputs/apk/release/app-release.apk}"

tv() { adb -s "$TV" shell "$@" </dev/null; }
home() {
  tv cmd package resolve-activity --brief -a android.intent.action.MAIN \
    -c android.intent.category.HOME | tail -1 | tr -d '\r'
}

adb connect "$TV" >/dev/null
before=$(home)
adb -s "$TV" install -r "$APK" </dev/null | tail -1
# adb installs are not compiled with a profile (no Play cloud profile), so couch's own code would
# run interpreted for the first minutes: every key press jank (25-40% of frames) came from that.
# Compile our own package ahead of time (about 5 s).
if [ "$(basename "$APK")" = app-release.apk ]; then
  tv cmd package compile -f -m speed dev.ponytojas.couch | tail -1
fi
after=$(home)
if [ "$after" != "$before" ]; then
  tv cmd package set-home-activity "$before" >/dev/null
  after=$(home)
fi
if [ "$after" != "$before" ]; then
  echo "HOME changed to $after and could not be restored to $before: run scripts/home.sh" >&2
  exit 1
fi
echo "HOME unchanged: $after"
