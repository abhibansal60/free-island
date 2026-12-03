#!/usr/bin/env bash
# Idle memory and CPU of one APK on the emulator, for the performance budget in docs/budget.md. Never touches a phone.
# Usage: tools/budget/measure.sh <app.apk> [samples=5]    Env: ANDROID_SERIAL, REST (30 s), WINDOW (60 s), SHOTS.
# Scenes alternate per sample: "idle" is the resting pill; "loaded" has music, a timer, navigation, a download and
# 20 messages, sampled after their popups have expired. Build the poster first: gradle -p tools/poster assembleDebug
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
APK=${1:?usage: measure.sh <app.apk> [samples]} N=${2:-5} REST=${REST:-30} WINDOW=${WINDOW:-60}
export ANDROID_HOME="${ANDROID_HOME:-$HOME/.local/android/sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
FI=dev.abhibansal.freeisland PO=dev.abhibansal.poster
export ANDROID_SERIAL=${ANDROID_SERIAL:-$(adb devices | awk '/^emulator-[0-9]+\tdevice/{print $1; exit}')}
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]] || { echo "Needs a running emulator, got '$ANDROID_SERIAL'" >&2; exit 1; }
SHOTS=${SHOTS:-/tmp/budget-shots}; mkdir -p "$SHOTS"

adb root >/dev/null; adb wait-for-device   # a forced GC (SIGUSR1) needs root; google_apis images allow it
timeout_before=$(adb shell settings get system screen_off_timeout | tr -d '\r')
trap 'adb shell settings put system screen_off_timeout "$timeout_before" >/dev/null 2>&1 || true' EXIT
adb shell settings put system screen_off_timeout 1800000
adb uninstall $FI >/dev/null 2>&1 || true
adb install "$APK" >/dev/null
adb install -r "$ROOT/tools/poster/build/outputs/apk/debug/poster-debug.apk" >/dev/null
adb shell pm grant $PO android.permission.POST_NOTIFICATIONS
adb shell cmd notification allow_listener $FI/$FI.IslandListener

width() {
  adb shell dumpsys window windows | python3 -I -c '
import re, sys
t = sys.stdin.read()
i = t.find("FreeIsland")
m = re.search(r"Frames:.*? frame=\[(-?\d+),-?\d+\]\[(-?\d+),-?\d+\]", t[i:]) if i >= 0 else None
print(int(m.group(2)) - int(m.group(1)) if m else 0)'
}
ticks() { adb shell cat "/proc/$1/stat" | awk '{print $14 + $15}'; }
post() { adb shell am start --activity-multiple-task -n $PO/.Post --es kind "$1" >/dev/null; sleep 0.4; }

start_island() {
  adb shell settings delete secure enabled_accessibility_services >/dev/null
  adb shell am force-stop $PO; adb shell am force-stop $FI; sleep 2
  adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
  adb shell input keyevent KEYCODE_HOME
  adb shell settings put secure enabled_accessibility_services $FI/$FI.IslandService
  adb shell settings put secure accessibility_enabled 1
  for _ in $(seq 1 30); do
    [ "$(width)" -gt 1 ] && adb shell dumpsys notification | grep -q "$FI/$FI.IslandListener} (user" && return 0
    sleep 1
  done
  echo "island did not start" >&2; return 1
}

printf 'scene\tsample\tpss_kb\tjava_kb\tnative_kb\tcode_kb\tcpu_ticks\twidth\n' | tee "$SHOTS/samples.tsv"
for i in $(seq 1 "$N"); do
  for scene in idle loaded; do
    start_island
    if [ $scene = loaded ]; then
      adb shell am start-foreground-service -n $PO/.Music >/dev/null
      for kind in timer nav progress; do post $kind; done
      for n in $(seq 1 20); do post "msg$n"; done   # one kind per message: the poster derives the ID from it
    fi
    sleep "$REST"
    pid=$(adb shell pidof $FI | tr -d '\r')
    before=$(ticks "$pid"); sleep "$WINDOW"; after=$(ticks "$pid")
    w=$(width)
    adb exec-out screencap -p > "$SHOTS/$scene-$i.png"
    adb shell kill -10 "$pid"; sleep 5
    [ "$(adb shell pidof $FI | tr -d '\r')" = "$pid" ] || { echo "app restarted during sample" >&2; exit 1; }
    adb shell dumpsys power | grep -q 'mWakefulness=Awake' || { echo "screen slept during sample" >&2; exit 1; }
    if [ $scene = loaded ]; then
      # Music, timer, navigation, download and 20 messages; Android's own group summary is not one of them.
      posted=$(adb shell dumpsys notification --noredact | sed '/mArchive/q' | grep "NotificationRecord(.*pkg=$PO" | grep -vc AUTOGROUP_SUMMARY || true)
      [ "$posted" -ge 24 ] || { echo "loaded scene has only $posted poster notifications" >&2; exit 1; }
    fi
    mem=$(adb shell dumpsys meminfo $FI | tr -d '\r' | awk '/App Summary/{s=1} s && /Java Heap:/{j=$3} s && /Native Heap:/{n=$3}
      s && /Code:/{c=$2} s && /TOTAL PSS:/{p=$3} END{print p "\t" j "\t" n "\t" c}')
    printf '%s\t%s\t%s\t%s\t%s\n' $scene "$i" "$mem" $((after - before)) "$w" | tee -a "$SHOTS/samples.tsv"
  done
done
adb shell am force-stop $PO

python3 -I - "$SHOTS/samples.tsv" "$WINDOW" "$APK" "$ROOT/tools/budget/limits.json" <<'PY'
import csv, json, os, statistics as st, sys
rows = list(csv.DictReader(open(sys.argv[1]), delimiter="\t"))
window = int(sys.argv[2])
ceiling = json.load(open(sys.argv[4]))["idle_pss_max_kb"]
print(f"APK {os.path.getsize(sys.argv[3])} bytes")
over = []
for scene in ("idle", "loaded"):
    r = [x for x in rows if x["scene"] == scene]
    pss = [int(x["pss_kb"]) for x in r]
    cpu = [int(x["cpu_ticks"]) / (window * 100) * 100 for x in r]  # 100 ticks a second, % of one core
    print(f"{scene}: PSS median {st.median(pss):.0f} KB (range {min(pss)} to {max(pss)}), "
          f"CPU median {st.median(cpu):.2f}% (range {min(cpu):.2f} to {max(cpu):.2f}) over {window} s, "
          f"width {sorted({x['width'] for x in r})}, n={len(r)}")
    if scene == "idle":
        if st.median(pss) > ceiling: over.append(f"idle PSS {st.median(pss):.0f} KB is over {ceiling} KB")
        ticks = st.median(int(x["cpu_ticks"]) for x in r)
        if ticks > 0: over.append(f"idle CPU is not 0: median {ticks} ticks in {window} s")
# The ceiling holds for the release APK only; a debug build is several times larger in memory.
print("budget: " + ("; ".join(over) if over else f"idle within {ceiling} KB and 0% CPU"))
PY
