#!/usr/bin/env bash
# Emulator smoke test: boots AVD `island` if no emulator is up, installs the debug app and the poster, turns both
# services on, posts each scene and checks the island window grows and the app survives. Never touches a phone.
# Usage: tools/smoke.sh [--no-build]   Exit 0 = every check passed.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# Laptop defaults; CI sets its own JAVA_HOME, ANDROID_HOME and a gradle on PATH.
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/android/jdk-17.0.20.1+1}" ANDROID_HOME="${ANDROID_HOME:-$HOME/.local/android/sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
G=$(command -v gradle || echo ~/.local/android/gradle-8.13/bin/gradle)
FI=dev.abhibansal.freeisland PO=dev.abhibansal.poster
fails=0
ok()   { printf '  \033[32mPASS\033[0m %s\n' "$*"; }
bad()  { printf '  \033[31mFAIL\033[0m %s\n' "$*"; fails=$((fails + 1)); }

if [ "${1:-}" != --no-build ]; then
  (cd "$ROOT" && $G -q assembleDebug assembleDebugAndroidTest) && (cd "$ROOT/tools/poster" && $G -q assembleDebug)
fi

# Only ever talk to an emulator.
started=""
serial=${ANDROID_SERIAL:-$(adb devices | awk '/^emulator-[0-9]+\tdevice/{print $1; exit}')}
[[ -z "$serial" || "$serial" =~ ^emulator-[0-9]+$ ]] || { echo "Smoke requires an emulator, got $serial"; exit 1; }
if [ -z "$serial" ]; then
  "$ANDROID_HOME/emulator/emulator" -avd island -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect >/tmp/fi-emulator.log 2>&1 &
  started=1
  for _ in $(seq 1 120); do serial=$(adb devices | awk '/^emulator-[0-9]+\tdevice/{print $1; exit}'); [ -n "$serial" ] && break; sleep 2; done
  [ -n "$serial" ] || { echo "Emulator did not come up; see /tmp/fi-emulator.log"; exit 1; }
fi
export ANDROID_SERIAL=$serial
trap '[ -n "$started" ] && adb emu kill >/dev/null 2>&1 || true' EXIT
for _ in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard 2>/dev/null || true
echo "Emulator $serial ready"

# Debug and release are signed with different keys; a release build on the emulator must go first.
adb install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk" >/dev/null 2>&1 || {
  adb uninstall $FI >/dev/null; adb install "$ROOT/app/build/outputs/apk/debug/app-debug.apk" >/dev/null; }
adb install -r "$ROOT/tools/poster/build/outputs/apk/debug/poster-debug.apk" >/dev/null
adb shell pm grant $PO android.permission.POST_NOTIFICATIONS
adb install -r "$ROOT/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" >/dev/null
checks=$(adb shell am instrument -w $FI.test/$FI.IslandChecks)
echo "$checks"
echo "$checks" | grep -q 'INSTRUMENTATION_CODE: -1' || { echo "Native island checks failed"; exit 1; }
adb shell cmd notification allow_listener $FI/$FI.IslandListener
# Off then on: after a reinstall the service can stay "enabled but not bound", or bound but listed as crashed and
# sent no events (seen on cold boots), so retry until Android no longer lists it as crashed.
for _ in 1 2 3; do
  adb shell settings delete secure enabled_accessibility_services
  sleep 2
  adb shell settings put secure enabled_accessibility_services $FI/$FI.IslandService
  adb shell settings put secure accessibility_enabled 1
  sleep 3
  adb shell dumpsys accessibility | grep "Crashed services" | grep -q "$FI" || break
done
adb logcat -c

# Width of the island window, or 0 when it is not on screen.
width() {
  adb shell dumpsys window windows | python3 -I -c '
import re, sys
t = sys.stdin.read()
i = t.find("FreeIsland")
m = re.search(r"Frames:.*? frame=\[(-?\d+),-?\d+\]\[(-?\d+),-?\d+\]", t[i:]) if i >= 0 else None
print(int(m.group(2)) - int(m.group(1)) if m else 0)'
}
for _ in $(seq 1 30); do [ "$(width)" -gt 1 ] && break; sleep 1; done
# The notification listener binds after the island window appears; a notification posted before that is read
# later as already existing, and those never pop up. Wait until Android lists it as connected.
# Only connected listeners are printed as "ComponentInfo{...} (user N): <binder>".
listening() { adb shell dumpsys notification | grep -q "$FI/$FI.IslandListener} (user"; }
for _ in $(seq 1 30); do listening && break; sleep 1; done
listening && ok "notification listener connected" || bad "notification listener never connected"
# Boot-time items (system notifications, the first popup) can hold the island open for a while: wait until the
# width has stayed the same for 6 s (longer than a 5 s popup), up to 40 s.
idle=$(width); same=0
for _ in $(seq 1 40); do sleep 1; now=$(width); if [ "$now" = "$idle" ]; then same=$((same + 1)); [ $same -ge 6 ] && break; else same=0; idle=$now; fi; done
[ "$idle" -gt 1 ] && ok "island window is up (width $idle)" || bad "island never rendered beyond its initial one-pixel window"
# What is already on the phone (a fresh CI emulator posts its own): package, category and flags of each notification.
echo "    notifications at start:"
adb shell dumpsys notification --noredact | sed '/mArchive/q' | grep "NotificationRecord(" | sed -E 's/.*pkg=([^ ]+).*importance=([0-9]).*Notification\(channel=([^ ]+).* flags=([^ ]+).*/      \1 importance=\2 channel=\3 flags=\4/' | sort | uniq -c
SHOTS="${SMOKE_SHOTS:-/tmp/smoke-shots}"; mkdir -p "$SHOTS"; adb exec-out screencap -p > "$SHOTS/00-start.png"

# A plain am start reuses a still-finishing poster task on slow emulators and the post is lost, so force a new task
# and confirm the poster logged it (retrying twice).
post() {
  local before=$(adb logcat -d -s POSTER | grep -c "posted $1\$")
  for _ in 1 2 3; do
    adb shell am start --activity-multiple-task -n $PO/.Post --es kind "$1" >/dev/null
    for _ in $(seq 1 10); do [ "$(adb logcat -d -s POSTER | grep -c "posted $1\$")" -gt "$before" ] && return 0; sleep 0.5; done
  done
  echo "    (poster never logged 'posted $1')"
}
# On a failed scene: was the notification posted, and what did Android rank it as?
why() {
  echo "    -- $1: poster log, its notifications, listener state"
  adb logcat -d -s POSTER | tail -3 | sed 's/^/    /'
  adb shell dumpsys notification --noredact | grep -A2 "NotificationRecord(.*pkg=$PO" | grep -oE "importance=[0-9]|flags=[A-Z_|0-9x]+|channel=[a-z]+" | sort | uniq -c | sed 's/^/    /'
  adb shell dumpsys notification | grep -c "$FI/$FI.IslandListener} (user" | sed 's/^/    listener live: /'
  adb shell settings get global zen_mode | sed 's/^/    zen_mode: /'
  adb exec-out screencap -p > "${SHOTS:-/tmp}/fail-$1.png"
}
alive() { adb shell pidof $FI >/dev/null; }

# scene: poster kind, then whether the island must be wider than at rest.
for scene in msg:grow msg_sender:grow msg_group:grow msg_self:grow msg_self_person:grow msg_attachment:grow bad_messages:grow progress:grow live_plain:grow nav:grow timer:grow call_ring:grow alarm:grow bad_metrics:alive progress_done:alive secret:alive; do
  kind=${scene%%:*} check=${scene#*:}
  # Back to the resting pill first (a late boot popup can still be up): wait until the width is at most idle.
  post cancel
  for _ in $(seq 1 15); do sleep 1; rest=$(width); [ "$rest" -le "$idle" ] && break; done
  post "$kind"
  # CI's software-rendered emulator is slow: give a growing scene up to 10 s, the others a fixed 2 s.
  if [ "$check" = grow ]; then for _ in $(seq 1 10); do sleep 1; w=$(width); [ "$w" -gt "$rest" ] && break; done
  else sleep 2; w=$(width); fi
  if ! alive; then bad "$kind: app died"
  elif [ "$check" = grow ] && [ "$w" -le "$rest" ]; then bad "$kind: island did not grow (width $rest to $w)"; why "$kind"
  else ok "$kind (width $rest to $w)"; fi
done
post cancel

# A fullscreen app (status bar hidden) hides the island; leaving it brings the island back.
# A hidden island keeps a small window but turns untouchable, so read the flags of the island's own window block.
hidden() {
  adb shell dumpsys window windows | python3 -I -c '
import re, sys
blocks = re.split(r"\n  Window #\d+ ", sys.stdin.read())
isl = [b for b in blocks if b.startswith("Window{") and "FreeIsland}" in b.split("\n")[0]]
sys.exit(0 if isl and "NOT_TOUCHABLE" in re.search(r" fl=([A-Z_ ]+)", isl[0]).group(1) else 1)'
}
adb shell am start --activity-multiple-task -n $PO/.Stage --ez immersive true >/dev/null
for _ in $(seq 1 15); do sleep 1; hidden && break; done
hidden && ok "fullscreen app hides the island" || { bad "fullscreen app: island still up"; why fullscreen; }
# A cold launcher can keep the status bar hidden for seconds after Home, so wait for two shown readings in a row.
adb shell input keyevent KEYCODE_HOME
shown=0; for _ in $(seq 1 20); do sleep 1; if hidden; then shown=0; else shown=$((shown + 1)); [ $shown -ge 2 ] && break; fi; done
[ $shown -ge 2 ] && ok "island back after fullscreen" || { bad "island did not come back after fullscreen"; why fullscreen-exit; }

crashes=$(adb logcat -d -b crash 2>/dev/null | grep -c "Process: $FI" || true)
[ "$crashes" = 0 ] && ok "no crashes in logcat" || { bad "$crashes crash(es) in logcat"; adb logcat -d -b crash | grep -A15 "Process: $FI" | head -40; }

# Start instrumentation with the island off, then bind it once the new process is up. Restarting it after the
# readiness checks have already started can rebind the listener the test just asked Android to disconnect.
enable_island() {
  adb shell settings put secure enabled_accessibility_services $FI/$FI.IslandService
}
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard 2>/dev/null || true
adb shell settings delete secure enabled_accessibility_services >/dev/null
readiness=$(mktemp); old_pid=$(adb shell pidof $FI || true)
adb shell am instrument -w -e readiness 1 $FI.test/$FI.IslandChecks >"$readiness" 2>&1 &
for _ in $(seq 1 30); do pid=$(adb shell pidof $FI || true); [ -n "$pid" ] && [ "$pid" != "$old_pid" ] && break; sleep 1; done
enable_island
wait $! || true
grep -q 'INSTRUMENTATION_CODE: -1' "$readiness" && ok "setup status follows the services" || { bad "setup status"; tail -8 "$readiness"; }
adb shell settings delete secure enabled_accessibility_services >/dev/null; sleep 2
enable_island

echo
[ "$fails" = 0 ] && { echo "Smoke test passed"; exit 0; } || { echo "Smoke test: $fails failure(s)"; exit 1; }
