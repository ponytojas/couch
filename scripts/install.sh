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
# adb installs get no cloud profile, so couch's own code would run interpreted for the first minutes
# (vertical scroll was 25-40% janky; a fresh install now only has the thin bundled baseline profile).
# Warm it up the way Play's profile would: start couch, walk the D-pad through the rows and the
# shelf (D-pad keys only), give ART's profile saver time to write what ran, compile with that
# profile ("speed-profile": cold start about 470 ms, scroll jank about 1%; full "speed" starts in
# 670 ms) and go back to HOME. COMPILE_FILTER overrides the filter; "none" skips all of this.
FILTER="${COMPILE_FILTER:-speed-profile}"
if [ "$(basename "$APK")" = app-release.apk ] && [ "$FILTER" != none ]; then
  tv input keyevent 21 # wakes a dreaming TV
  tv am start -n dev.ponytojas.couch/.HomeActivity >/dev/null
  sleep 5
  for k in 22 22 22 20 20 20 19 19 19 19 21 21 21 21 22 22 20 19 21 21; do
    tv input keyevent "$k"
    sleep 0.5
  done
  sleep 25
  tv cmd package compile -f -m "$FILTER" dev.ponytojas.couch | tail -1
  tv input keyevent 3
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
