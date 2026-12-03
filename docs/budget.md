# Performance budget

Free Island stays small and private. Every change fits these, with room to spare.

| Limit | Budget | Checked by |
|---|---|---|
| Release APK | at most 3,000,000 bytes | CI: `tools/budget/check.py` |
| Permissions | no new ones; `INTERNET` never ([ADR 0002](adr/0002-no-internet-permission.md)) | CI: `tools/budget/check.py` |
| Idle memory (PSS) | at most 10% above the baseline below | by hand: `tools/budget/measure.sh` |
| Idle CPU | 0% | by hand: `tools/budget/measure.sh` |
| Runtime dependencies | no new ones | review |
| A feature that is off | no receiver, listener, poll or view registered for it | review, and a test where one can be written |
| Settings | at most one new visible row per feature | review |

## The ratchet

`tools/budget/limits.json` stores the APK size in exact bytes and the exact permission list. CI fails when the APK is one byte bigger or smaller than the stored size, when a permission appears or disappears, or when someone stores a size above 3,000,000 bytes. So a change in size is an edit to that file in the same pull request: an increase is there for a reviewer to see, and a decrease can't be quietly spent later. The failure prints the number to store. Release builds leave out the embedded git revision, so the size does not depend on the checkout.

```bash
gradle assembleRelease
python3 tools/budget/check.py app/build/outputs/apk/release/app-release.apk
```

## Measuring memory and CPU

On a running API 35 emulator (AVD `island`), about 20 minutes:

```bash
gradle assembleRelease && gradle -p tools/poster assembleDebug
tools/budget/measure.sh app/build/outputs/apk/release/app-release.apk
```

It reinstalls the APK, which resets the emulator's settings. Each sample restarts the island, waits 30 s, reads the process's CPU ticks over 60 s, forces a GC and reads `dumpsys meminfo`. "idle" is the resting pill; "loaded" has music, a timer, navigation, a download and 20 messages. `idle_pss_max_kb` in `limits.json` is the baseline's idle median plus 10%. It holds for this APK type and emulator image only: after changing either, measure the old and new APK on the same one.

## Baseline, 2026-12-03

Release APK at `73875fe` (1.3.1 development head), AVD `island` (API 35, x86_64) on maxi, 5 samples each, median (range).

| Scene | PSS | CPU over 60 s |
|---|---|---|
| idle | 16,447 KB (16,234 to 16,903) | 0 ticks in all 5 |
| loaded | 35,957 KB (31,779 to 38,534) | 0 ticks in all 5 |

APK 2,814,137 bytes. Permissions: `BLUETOOTH_CONNECT`, `DETECT_SCREEN_RECORDING`, `QUERY_ADVANCED_PROTECTION_MODE`, and AndroidX's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.

The older "45.5 MB PSS, 0% CPU" (2026-10-27) was a debug APK. Don't compare it with these.
