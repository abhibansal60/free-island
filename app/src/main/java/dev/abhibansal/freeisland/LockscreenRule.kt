package dev.abhibansal.freeisland

import android.app.Notification
import android.app.NotificationManager
import android.service.notification.NotificationListenerService

/** The settings and notification fields Android's lock screen reads. */
data class LockFacts(
    /** lock_screen_show_notifications */
    val showNotifications: Boolean = true,
    /** lock_screen_allow_private_notifications ("Sensitive notifications") */
    val allowPrivate: Boolean = true,
    /** lock_screen_show_silent_notifications */
    val showSilent: Boolean = true,
    val visibility: Int = Notification.VISIBILITY_PRIVATE,
    /** The user's per-channel override, or VISIBILITY_NO_OVERRIDE. */
    val channelVisibility: Int = NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE,
    val importance: Int = NotificationManager.IMPORTANCE_DEFAULT,
    /** Posted by a work profile, whose own lock screen settings this app can't read. */
    val otherProfile: Boolean = false,
    /** A call or alarm, which Android shows over the lock screen in its own UI. */
    val urgent: Boolean = false,
)

/**
 * How a notification may appear on a locked phone, in SystemUI's order: KeyguardNotificationVisibilityProvider
 * decides what hides, NotificationLockscreenUserManagerImpl.needsRedaction what is redacted.
 */
fun lockscreenOf(f: LockFacts): Lockscreen {
    val quiet = f.importance < NotificationManager.IMPORTANCE_DEFAULT
    return when {
        !f.showNotifications -> Lockscreen.HIDE
        f.visibility == Notification.VISIBILITY_SECRET || f.channelVisibility == Notification.VISIBILITY_SECRET -> Lockscreen.HIDE
        !f.urgent && quiet && (f.importance <= NotificationManager.IMPORTANCE_MIN || !f.showSilent) -> Lockscreen.HIDE
        f.otherProfile -> Lockscreen.REDACT
        f.channelVisibility == Notification.VISIBILITY_PRIVATE -> Lockscreen.REDACT
        f.visibility == Notification.VISIBILITY_PRIVATE && !f.allowPrivate -> Lockscreen.REDACT
        else -> Lockscreen.SHOW
    }
}
