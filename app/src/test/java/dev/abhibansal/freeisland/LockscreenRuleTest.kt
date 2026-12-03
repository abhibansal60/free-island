package dev.abhibansal.freeisland

import android.app.Notification.VISIBILITY_PRIVATE
import android.app.Notification.VISIBILITY_PUBLIC
import android.app.Notification.VISIBILITY_SECRET
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.NotificationManager.IMPORTANCE_MAX
import android.app.NotificationManager.IMPORTANCE_MIN
import android.app.NotificationManager.IMPORTANCE_NONE
import android.app.NotificationManager.IMPORTANCE_UNSPECIFIED
import android.service.notification.NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
import dev.abhibansal.freeisland.Lockscreen.HIDE
import dev.abhibansal.freeisland.Lockscreen.REDACT
import dev.abhibansal.freeisland.Lockscreen.SHOW
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Lockscreen rule against SystemUI's KeyguardNotificationVisibilityProvider and needsRedaction. */
class LockscreenRuleTest {
    @Test fun `the strongest lock screen restriction wins`() {
        val flags = listOf(false, true)
        val visibilities = listOf(VISIBILITY_PUBLIC, VISIBILITY_PRIVATE, VISIBILITY_SECRET)
        val channelVisibilities = visibilities + VISIBILITY_NO_OVERRIDE
        val importanceLevels = (IMPORTANCE_NONE..IMPORTANCE_MAX).toList() + IMPORTANCE_UNSPECIFIED

        for (show in flags) for (allowPrivate in flags) for (showSilent in flags) {
            for (otherProfile in flags) for (urgent in flags) for (importance in importanceLevels) {
                for (visibility in visibilities) for (channelVisibility in channelVisibilities) {
                    val facts = LockFacts(show, allowPrivate, showSilent, visibility, channelVisibility,
                        importance, otherProfile, urgent)
                    val appRule = when (visibility) {
                        VISIBILITY_SECRET -> HIDE
                        VISIBILITY_PRIVATE -> if (allowPrivate) SHOW else REDACT
                        else -> SHOW
                    }
                    val channelRule = when (channelVisibility) {
                        VISIBILITY_SECRET -> HIDE
                        VISIBILITY_PRIVATE -> REDACT
                        else -> SHOW
                    }
                    val minimum = if (showSilent) IMPORTANCE_MIN + 1 else IMPORTANCE_DEFAULT
                    val alertRule = if (urgent || importance >= minimum) SHOW else HIDE
                    val userRule = if (show) SHOW else HIDE
                    val profileRule = if (otherProfile) REDACT else SHOW
                    assertEquals(facts.toString(), maxOf(appRule, channelRule, alertRule, userRule, profileRule),
                        lockscreenOf(facts))
                }
            }
        }
    }
}
