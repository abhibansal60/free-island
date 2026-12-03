# Android gotchas (Free Island)

Each one cost a session real time. Add new ones here.

## Builds and signing
- **Release over debug:** the release APK is signed with the upload key, the debug APK with the debug key, so `adb install -r` of one over the other fails. `adb uninstall dev.abhibansal.freeisland` first; that resets settings and both permissions.
- **Renamed resource folders** (e.g. `mipmap-anydpi-v26` to `mipmap-anydpi`): the incremental build reports `resource mipmap/ic_launcher not found`. Run `gradle clean` once.
- **New SDK setters missing:** API 36.1 setters such as `setRequestPromotedOngoing` and `setShortCriticalText` are not in the API 36 SDK here. Set the raw extras (`android.requestPromotedOngoing`, `android.shortCriticalText`) instead.
- **Settings screens apps can't open:** `ACTION_ACCESSIBILITY_DETAILS_SETTINGS` needs a signature permission. Open `ACTION_ACCESSIBILITY_SETTINGS` with the `:settings:fragment_args_key` extra, and wrap every settings `startActivity` so a missing screen can't crash the app.
- **`jarsigner -verify`** prints a blank line before `jar verified.`; match it with `grep -x "jar verified."`, not `head -1`.
- **Plain JVM tests have no real `Bundle`/`Notification`.** Robolectric tests (`WorkflowTest`) have them, but not how a phone delivers them. Logic that parses extras is proven by `tools/smoke.sh` on the emulator (add a poster kind for the case, e.g. `bad_metrics`), or moved into a pure function that takes plain values.
- **New string resources are expensive:** library translations give the string table about 85 locales, and each new resource widens all of them. Six short strings cost 2,628 bytes of `resources.arsc` (measured 2026-12-03).

## Devices and the emulator
- **Lock state:** read `KeyguardManager.isKeyguardLocked` live, and treat screen-off as locked until `USER_PRESENT`. A cached flag showed a secret OTP on the lock screen.
- **The overlay and the keyboard:** an accessibility overlay only takes input focus from a touch that lands while it is already focusable. Make the window focusable before the tap that needs the keyboard.
- **Updating an app whose accessibility service is on** (`adb install -r`) makes Android switch the service off: `enabled_accessibility_services` loses it, even on the phone. Save the value before installing and put it back after (`tools/nightly.sh` does).
- **After reinstalling on the emulator** the accessibility service can stay "enabled but not bound". Toggle it off and on with `adb shell settings put secure enabled_accessibility_services ...`.
- **`adb shell input` timing:** popups expire after `popupMs` (5 s). A screenshot step between posting and tapping can miss the popup; tap first, screenshot after.
- **Tests that change phone settings** (ringer, DND, alarm volume, lock-screen privacy, demo mode, heads-up, airplane mode) must restore them in the same command, and the run ends by checking each one.
- **Toasts from the island never show:** the app has no notification permission, so Android drops a background service's toasts ("Suppressing toast ... by user request" in logcat). Show feedback on the island itself.
- **UI drivers that take UiAutomation unbind the island** (agent-device `open` and `snapshot`, UiAutomator): Android suspends accessibility services while it is held, and anything posted meanwhile is lost. Post from the poster with `--el delay 2500`, use coordinate presses and screenshots, and re-enable the service if `dumpsys accessibility` shows no bound services.
- **Android 15+ hides OTP-looking text** from notification listeners ("Sensitive notification content hidden"). Demo text must not contain number-plate or code-like strings.
- **T3 Code's Live Update** needs the T3 *server* linked to T3 Connect, not just the phone: `t3 connect status` must show `Environment link: provisioned` and `Publish agent activity: enabled` (set up on maxi and mini 2026-10-25 with `t3 connect link --headless`, `t3 connect publish`, service restart). Unlinked, the server log says "agent activity publishing standby; waiting for T3 Connect link reconciliation" and T3's `agent-activity` channel never posts. The phone side also needs T3 signed in with the same account, Device Notifications and Agent Live Updates on.
- **Back on an open card:** on an Android 16.0 emulator, the Back key and an edge-swipe Back both closed a reply card although the island registers no Back callback. Which window receives the swipe was not established (the card may close because the touch lands outside it). Test Back with a real keyboard, not the device CLI's test keyboard.
- **agent-device and gestures:** `open` switches the emulator to its headless test keyboard (pass `--no-test-ime`, check `adb shell settings get secure default_input_method`). While the island's card has focus, a swipe outside it fails with "Gesture trajectory does not fit inside the viewport". Read each command's output before reading anything into the screen.
- **Android 16 emulator on maxi:** the `android-36.1` google_apis image crash-loops surfaceflinger (`RegionSampling`, `hasReadColorBufferDma`). The `android-36` image works (AVD `island36`, 3 GB RAM).
- **Play Protect flags sideloaded builds** as "App displays over other apps" (live threat detection, seen 2026-10-27 on the Pixel). Dismiss with ✕; "Uninstall" wipes the settings and both permissions. Testers must install through a Play testing link, not a shared APK, or they see the same warning.
