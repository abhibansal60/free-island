package dev.abhibansal.freeisland

import android.app.Notification

/** Everything the user can do on the island. */
sealed interface UserIntent {
    data object Tap : UserIntent
    data object DoubleTap : UserIntent
    data object LongPress : UserIntent
    /** dx: -1 left, 1 right. dy: -1 up, 1 down. */
    data class Swipe(val dx: Int, val dy: Int) : UserIntent
    data class Open(val live: Live) : UserIntent
    data class Action(val live: Live, val action: Notification.Action) : UserIntent
    /** Clear the notification from the shade too. */
    data class Dismiss(val live: Live) : UserIntent
    data class Reply(val live: Live, val action: Notification.Action, val text: String) : UserIntent
    /** prev, next or playpause. */
    data class Media(val cmd: String) : UserIntent
    data class Seek(val ms: Long) : UserIntent
    data class Launch(val pkg: String) : UserIntent
    /** Flashlight strength, 1 up to the phone's maximum. */
    data class FlashLevel(val level: Int) : UserIntent
    /** A quick tile or gesture action: screenshot, flashlight, ringer, music, playpause, volume, scan, open, shortcuts. */
    data class Quick(val action: String) : UserIntent
}
