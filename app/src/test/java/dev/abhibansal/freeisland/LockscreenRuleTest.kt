package dev.abhibansal.freeisland

import android.app.Notification.VISIBILITY_PRIVATE
import android.app.Notification.VISIBILITY_PUBLIC
import android.app.Notification.VISIBILITY_SECRET
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_LOW
import android.app.NotificationManager.IMPORTANCE_MIN
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Lockscreen rule against SystemUI's KeyguardNotificationVisibilityProvider and needsRedaction. */
class LockscreenRuleTest {
    private val plain = LockFacts()
    private fun rule(f: LockFacts) = lockscreenOf(f)

    @Test fun `a private notification shows while sensitive content is allowed`() =
        assertEquals(Lockscreen.SHOW, rule(plain))

    @Test fun `a private notification is redacted when sensitive content is off`() =
        assertEquals(Lockscreen.REDACT, rule(plain.copy(allowPrivate = false)))

    @Test fun `a public notification shows even with sensitive content off`() =
        assertEquals(Lockscreen.SHOW, rule(plain.copy(visibility = VISIBILITY_PUBLIC, allowPrivate = false)))

    @Test fun `a secret notification is hidden`() =
        assertEquals(Lockscreen.HIDE, rule(plain.copy(visibility = VISIBILITY_SECRET)))

    @Test fun `lock screen notifications off hides everything`() =
        assertEquals(Lockscreen.HIDE, rule(plain.copy(visibility = VISIBILITY_PUBLIC, showNotifications = false)))

    @Test fun `work profile notifications are redacted, even public ones`() {
        assertEquals(Lockscreen.REDACT, rule(plain.copy(otherProfile = true)))
        assertEquals(Lockscreen.REDACT, rule(plain.copy(otherProfile = true, visibility = VISIBILITY_PUBLIC)))
        assertEquals(Lockscreen.HIDE, rule(plain.copy(otherProfile = true, visibility = VISIBILITY_SECRET)))
    }

    @Test fun `a channel set to private redacts whatever the notification says`() {
        assertEquals(Lockscreen.REDACT, rule(plain.copy(channelVisibility = VISIBILITY_PRIVATE)))
        assertEquals(Lockscreen.REDACT, rule(plain.copy(channelVisibility = VISIBILITY_PRIVATE, visibility = VISIBILITY_PUBLIC)))
    }

    @Test fun `secret wins over a channel override`() {
        assertEquals(Lockscreen.HIDE, rule(plain.copy(visibility = VISIBILITY_SECRET, channelVisibility = VISIBILITY_PUBLIC)))
        assertEquals(Lockscreen.HIDE, rule(plain.copy(channelVisibility = VISIBILITY_SECRET)))
    }

    @Test fun `silent notifications follow the show silent setting, minimum importance never shows`() {
        val silent = plain.copy(importance = IMPORTANCE_LOW)
        assertEquals(Lockscreen.SHOW, rule(silent))
        assertEquals(Lockscreen.HIDE, rule(silent.copy(showSilent = false)))
        assertEquals(Lockscreen.HIDE, rule(plain.copy(importance = IMPORTANCE_MIN)))
        assertEquals(Lockscreen.SHOW, rule(plain.copy(importance = IMPORTANCE_DEFAULT, showSilent = false)))
    }

    @Test fun `calls and alarms show however quiet their channel is`() =
        assertEquals(Lockscreen.SHOW, rule(plain.copy(importance = IMPORTANCE_MIN, showSilent = false, urgent = true)))
}
