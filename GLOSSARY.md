# Free Island

An Android app that turns the front-camera hole into a live island showing what is happening on the phone.

## The island

**Island**:
The black shape around the camera hole that Free Island draws over the status bar.
_Avoid_: Dynamic Island (Apple trademark), notch, overlay

**Pill**:
The island at rest, with nothing to show (`Mode.IDLE`). It may carry the unread dot.
_Avoid_: idle bubble

**Capsule**:
The island widened to show one live item in a line: icon left, badge or timer right (`Mode.COMPACT`).
_Avoid_: mini, compact view

**Card**:
The island grown into a panel with text, art and buttons (`Mode.EXPANDED`).
_Avoid_: popup window, expanded view

**Shortcuts**:
The card opened from the pill or the music card: quick tiles (Screenshot, Flashlight, Music, Volume, and Scan QR when PhonePe is installed) and picked apps. Volume opens Android's panel and is hidden while locked.

**My UPI QR**:
An opt-in shortcut that shows the reusable payment QR the user imported to receive money. It opens a full-size viewer while the phone is unlocked.

**Side bubble**:
A small round bubble right of the capsule showing the next ongoing Live, the one a left swipe brings. Tap it to switch. It is not shown under a popup, beside an Android status bar chip, or for a Live the lock screen hides.
_Avoid_: satellite, split island, second capsule

**Unread dot**:
A coloured dot on the pill for a popup that expired unseen; it uses the item's accent.
_Avoid_: LED (the setting is still called `led`)

**Accent**:
The colour drawn from an item's album art or app icon, raised until it reads on black.

## What it shows

**Live**:
One thing happening now (a call, a song, a timer, a new message), built from a notification, a media session or a system event.
_Avoid_: item, entry, notification (a Live may not come from one)

**Kind**:
What a Live is (CALL, ALARM, NOTIF, EVENT, STATUS, NAV, LIVE, TIMER, MEDIA, PROGRESS, ONGOING). Its priority decides which Live wins the capsule.

**Popup**:
A Live that shows for a few seconds and then leaves (NOTIF, EVENT).
_Avoid_: toast, heads-up (that is Android's own banner)

**Ongoing**:
A Live that stays until its source ends it: calls, timers, navigation, downloads, Live Updates. The user swipes sideways between ongoing Lives.

**Listed ongoing**:
An ongoing notification the island has no kind for (a VPN, sync, a recorder), shown only for apps the user lists under "Also show ongoing notifications from" (Kind ONGOING, lowest priority when the capsule picks by itself; swiping can still select it). It follows the Notifications switch, the blocked-app list and the lock screen rules like any notification and never overrides a typed kind.
_Avoid_: generic ongoing

**Live Update**:
An ongoing notification requesting Android's Live Update presentation or providing short critical status text (rides, deliveries, flights), tracked as Kind LIVE. If Android promotes it to a status bar chip, the island leaves it to that chip (ADR 0007). Otherwise the capsule shows the source's short status, or progress percentage. Estimates change only when the source updates them. Unpromoted updates follow the notification switch and blocked-app list.

## Rules

**Lockscreen rule**:
How a Live may appear on a locked phone: SHOW, REDACT (app name and icon only) or HIDE. It follows Android's own lock screen settings.

**Locked**:
The keyguard is up or the screen is off. Buttons need an unlock, except on calls and alarms.

**Blocked**:
The island must not show at all: landscape on a phone, a fullscreen app (status bar hidden), an app the user hid it in, screen recording or sharing.

**Event**:
Something the island's rules react to (a Live posted, a tap, time passing). Input to the `Island` state machine.
_Avoid_: action, message

**UserIntent**:
What the user did on the island view (tap, swipe, reply). The service turns it into Android calls and Events.
_Avoid_: gesture, command

## Tools

**Poster**:
The companion debug app (`tools/poster`) that posts demo notifications, plays demo music and shows a clean backdrop (the Stage) for tests and store assets.
