#!/usr/bin/env bash
# Starts the app in an iPhone simulator, takes pictures and fails if it does not stay open.
# usage: ios-start-test.sh <OpenPulse.app> <output folder>
set -euo pipefail
app=$1
out=$2
mkdir -p "$out"
device=$(xcrun simctl list devices available | grep -m1 -E '^ +iPhone' | grep -oE '[0-9A-F]{8}(-[0-9A-F]{4}){3}-[0-9A-F]{12}')
xcrun simctl boot "$device" || true
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" "$app"
xcrun simctl launch --stdout="$PWD/$out/stdout.txt" --stderr="$PWD/$out/stderr.txt" "$device" app.openpulse \
  -AppleLanguages "(de)" -AppleLocale de_DE
for seconds in 10 20 30; do
  sleep 10
  xcrun simctl io "$device" screenshot "$out/start-$seconds.png"
done
running=$(xcrun simctl spawn "$device" launchctl list | grep -c app.openpulse || true)
cp ~/Library/Logs/DiagnosticReports/OpenPulse*.ips "$out/" 2>/dev/null || true
[ "$running" -gt 0 ] || { echo "The app closed itself" >&2; tail -50 "$out/stderr.txt" >&2; exit 1; }

# The tour only takes pictures: a missed tap must not fail the build.
if command -v maestro >/dev/null; then
  flow=$PWD/scripts/ios-tour.yaml
  (cd "$out" && MAESTRO_CLI_NO_ANALYTICS=1 maestro --device "$device" test "$flow") || echo "Tour stopped early"
  find ~/.maestro/tests -name '*.png' -exec cp {} "$out/" \; 2>/dev/null || true
  running=$(xcrun simctl spawn "$device" launchctl list | grep -c app.openpulse || true)
  cp ~/Library/Logs/DiagnosticReports/OpenPulse*.ips "$out/" 2>/dev/null || true
  [ "$running" -gt 0 ] || { echo "The app closed itself during the tour" >&2; exit 1; }
fi
