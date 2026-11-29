# Free Island

An island around the camera for Android 14 and later, built on a Pixel 11 Pro XL. Free, no ads, no account, no network permission. Written from scratch; no code from any other island app.

## Source snapshot

This is the public MIT source snapshot for Free Island 1.3.1 (versionCode 6). Development history is kept separately.

Install from [Google Play](https://play.google.com/store/apps/details?id=dev.abhibansal.freeisland). Source snapshots are refreshed for releases.

## Start here: paste this to your agent

```text
Set up Free Island (https://github.com/abhibansal60/free-island) for me.
1. Clone the repo and read GLOSSARY.md and docs/adr/ so you use its words (Island, Pill, Capsule, Card, Live, Kind).
2. Find a JDK 17, an Android SDK with platform 36 and build-tools 36, and Gradle 8.13+ (read-only: `java -version`,
   `ls $ANDROID_HOME/platforms`). If any is missing, install it in user space under ~/.local/android, no sudo:
   JDK 17 from Adoptium, the SDK through cmdline-tools `sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"`,
   Gradle from gradle.org. Ask me before changing any shell profile.
3. Build and check: `gradle testDebugUnitTest lintDebug assembleDebug`. Report the test count and lint result.
4. Run `adb devices` (read-only). If my phone is listed, ask me before `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
   With no phone, say so and stop here.
5. First useful task: walk me through the four Setup rows in the app (sideloaded apps need App info, ⋮,
   Allow restricted settings before Accessibility), then have me tap "Demo every feature" and tell me what each capsule shows.
```

## What it does

| Area | Features |
|---|---|
| Notifications | Mini capsule with icon and title, or expanded popup; messaging notifications use the latest incoming sender's name and supplied avatar, keeping the group name; full text with a max line count you set; action buttons; inline reply; Clear removes it from the shade; unread LED dot; per-app block list; "Also show ongoing notifications from" the apps you list (a VPN, sync or recorder the island does not otherwise recognise); silent notifications and Do Not Disturb are respected |
| Music | Album art, colour-matched visualizer, play/pause/next/previous, touchable seek bar, paused music stays 3 minutes (or always, optional), tap idle island to bring back paused music |
| Calls and alarms | Ringing call opens with Answer / Decline; after answering it shrinks to a live call timer. A ringing alarm opens with Snooze / Stop |
| Timers | Clock timers and stopwatch count live in the capsule, unless Android already shows them as a status bar chip |
| Live Updates | Android 16+ promoted notifications (rides, deliveries, flights) stay in Android's own status bar chip; the island never repeats them ([ADR 0007](docs/adr/0007-android-chips-own-their-items.md)) |
| Navigation | Maps distance in the capsule, full instruction when expanded |
| Progress | Download and upload percent, spinner when size is unknown |
| System | Charging and unplugged with battery %, low battery, ring / vibrate / silent changes, Bluetooth connect with headphone battery, flashlight on (tap to open its card: a brightness slider on phones that support it, tap the header to turn it off) |
| Shortcuts | Tap the idle island or the Shortcuts button in the music card for screenshot, flashlight, vibrate (lit while the phone will not ring), play/pause, Volume (Android's volume panel), Scan QR (opens the PhonePe scanner, when installed) and your chosen apps. Volume is also in the music card and can be assigned to double tap or long press; opening it needs an unlocked phone |
| Backup | Save every setting to a text file and load it on a new phone or after a reinstall (Android backup stays off) |
| Gestures | Tap expand, double tap and long press each run an action you pick (including Ring / vibrate), swipe sideways to switch between live items, swipe up to dismiss, swipe down to expand. With two things going on, the next one shows in a side bubble right of the capsule; tap it to switch |
| Look | Height, side width, camera gap, left/right and up/down nudge, expanded max width, card corner radius, springy or smooth animation, island colour (five dark colours, or a dark tone of your wallpaper colour), accent from album art, glow outline, always-visible pill |
| Where | Lock screen on/off, hide in fullscreen apps and landscape, hide in apps you pick, hide in common banking, payment and password apps (built-in list, best effort, off until you turn it on). When Android already shows a status bar chip (answered calls, Live Updates) that item stays off the island and the capsule grows to the right only |
| Privacy | On a locked phone the island follows Android's lock screen settings: private text becomes the app name, secret notifications stay hidden, and only call and alarm buttons work |

## Setup on the phone

1. Install `app-release.apk` (allow installs from your browser or Files app).
2. Open Free Island and tap the four Setup rows in order. Sideloaded apps need **App info → ⋮ → Allow restricted settings** before Accessibility can be turned on.
3. Tap **Demo every feature** to see a timer, call, download and navigation.
4. Optional: to stop Android's own pop-ups showing as well, turn off "Pop on screen" for chosen apps in system notification settings.

## Build

```bash
export JAVA_HOME=~/.local/android/jdk-17.0.20.1+1 ANDROID_HOME=~/.local/android/sdk
~/.local/android/gradle-8.13/bin/gradle assembleRelease   # sideload APK
~/.local/android/gradle-8.13/bin/gradle bundleRelease     # Play AAB
```

Release builds are signed with the Play upload key when `~/.config/free-island/keystore.properties` exists (or the file named by `FREE_ISLAND_KEYSTORE`), otherwise with the local debug key. An update installs over an older build only when both carry the same key. Privacy policy: [docs/privacy.md](docs/privacy.md).

## Architecture

The product's interaction and accessibility bar is in [UX](docs/ux.md).

Read [GLOSSARY.md](GLOSSARY.md) first: it names every part of the island and the rules, and the code uses the same words. The design decisions are in [docs/adr](docs/adr):

- [0001](docs/adr/0001-accessibility-overlay.md): the island is an accessibility overlay, because a normal overlay draws under the status bar.
- [0002](docs/adr/0002-no-internet-permission.md): no internet permission.
- [0003](docs/adr/0003-pure-island-state-machine.md): `Island` is a pure state machine fed Events, so the rules are unit-tested on the JVM.
- [0004](docs/adr/0004-foreground-app-only.md): the accessibility service reads only the foreground app's name, never window content.
- [0005](docs/adr/0005-min-sdk-34.md) and [0006](docs/adr/0006-application-id.md): minimum Android 14, and an app id tied to the owner's domain, not the product name.

How the parts fit:

```text
IslandListener (notifications, kindOf) ─┐
MediaWatcher (media sessions) ──────────┼─> IslandService ─ Events ─> Island ─ IslandState ─> IslandView
SystemEvents (battery, ringer, BT) ─────┘   (window, locked,                                     │
                                             blocked) <──────────── UserIntents ─────────────────┘
```

`Island` and `kindOf` have no Android calls; `IslandTest` and `ClassifyTest` cover them.

## Licence

MIT. See [LICENSE](LICENSE).
