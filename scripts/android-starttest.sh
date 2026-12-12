#!/usr/bin/env bash
# Installs an APK in the running emulator, starts it from the launcher and checks that it
# survives the start. Usage: android-starttest.sh <apk> <package>
# Leaves shots/start.png, shots/logcat.txt and shots/crash.txt (if any); exits 1 on a crash.
set -u
apk="$1"
pkg="$2"
mkdir -p shots
# Every adb call gets a time limit: if the emulator itself dies, adb would otherwise wait forever.
ADB_BIN=$(command -v adb)
adb() { timeout 90 "$ADB_BIN" "$@"; }

adb install -r "$apk" || { echo "Installation fehlgeschlagen"; exit 1; }
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c || true
# Live log in the background: if the emulator dies, what happened before is still on disk.
"$ADB_BIN" logcat -v time > shots/logcat-live.txt 2>/dev/null &

adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1
sleep 45
adb exec-out screencap -p > shots/start.png
# Second start: the first one may still show onboarding; the app must survive a resume too.
timeout 20 adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell monkey -p "$pkg" -c android.intent.category.LAUNCHER 1
sleep 15
adb exec-out screencap -p > shots/start-2.png
# What the screen says: a running app can still be locked behind a blocking screen.
timeout 60 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && timeout 20 adb shell cat /sdcard/ui.xml > shots/ui.xml || true

adb logcat -d > shots/logcat.txt
if ! adb get-state >/dev/null 2>&1; then
  # The emulator process itself died (seen on the API-34 image on GitHub runners). That is an
  # infrastructure failure, not an app crash: check the live log for crashes of the app and
  # only fail if there are any.
  if grep -A1 "FATAL EXCEPTION" shots/logcat-live.txt | grep -q "Process: $pkg," || grep -qE "Fatal signal.*($pkg)|ANR in $pkg" shots/logcat-live.txt; then
    echo "::error::OpenPulse ist abgestürzt, danach auch der Emulator"
    grep -A60 "FATAL EXCEPTION" shots/logcat-live.txt | head -80
    exit 1
  fi
  echo "::warning::Der Emulator ist während des Tests abgestürzt – im Log bis dahin kein Absturz von OpenPulse"
  tail -40 shots/logcat-live.txt
  exit 0
fi
pid=$(adb shell pidof "$pkg" | tr -d '\r')

# Crash lines of this app: Java crashes, native crashes and "App reagiert nicht".
: > shots/crash.txt
grep -A1 "FATAL EXCEPTION" shots/logcat.txt | grep -q "Process: $pkg," && grep -A60 "FATAL EXCEPTION" shots/logcat.txt >> shots/crash.txt
grep -E "Fatal signal.*\($pkg\)|ANR in $pkg" shots/logcat.txt >> shots/crash.txt

if [ -s shots/crash.txt ] || [ -z "$pid" ]; then
  echo "::error::OpenPulse ist beim Start abgestürzt (pid='${pid}')"
  head -80 shots/crash.txt
  exit 1
fi
if grep -qiE "Inoffizielle App|Unofficial app|simpmusic\.org herunter" shots/ui.xml 2>/dev/null; then
  echo "::error::OpenPulse startet, ist aber gesperrt (Bildschirm „Inoffizielle App“)"
  exit 1
fi
echo "OpenPulse läuft (pid $pid)"
