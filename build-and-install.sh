#!/usr/bin/env bash
# Build Album Memory Frame and install it on an Android TV over adb, optionally making it the screensaver.
#
# Usage: TV_HOST=192.168.1.50 bash build-and-install.sh [--screensaver]
#        TV_HOST=192.168.1.50 bash build-and-install.sh --uninstall
# Needs: JDK 17, Android SDK 34 (ANDROID_HOME or local.properties), adb on PATH, network debugging on the TV.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
: "${TV_HOST:?set TV_HOST to the TV IP address, e.g. TV_HOST=192.168.1.50 $0}"
export MSYS_NO_PATHCONV=1
PKG=com.cyt.albumdream
SERIAL="$TV_HOST:5555"
adb connect "$SERIAL" >/dev/null
tv() { adb -s "$SERIAL" shell "$@"; }

if [ "${1:-}" = --uninstall ]; then
  cur="$(tv settings get secure screensaver_components | tr -d '\r\n')"
  case "$cur" in "$PKG"/*) tv settings delete secure screensaver_components ;; esac
  adb -s "$SERIAL" uninstall "$PKG"
  exit 0
fi

(cd "$HERE" && sh ./gradlew assembleRelease -q) || { echo "build failed (JDK 17 and Android SDK 34 needed)" >&2; exit 1; }
adb -s "$SERIAL" install -r "$HERE/app/build/outputs/apk/release/app-release.apk"
# Lets the app set the TV's idle time (the "Idle" button).
tv appops set "$PKG" WRITE_SETTINGS allow
if [ "${1:-}" = --screensaver ]; then
  tv settings put secure screensaver_components "$PKG/.AlbumDream"
  tv settings put secure screensaver_enabled 1
fi
tv am start -n "$PKG/.SettingsActivity" >/dev/null
echo "Installed. Open Album Memory Frame on the TV; the first-run guide shows how to add an album."
