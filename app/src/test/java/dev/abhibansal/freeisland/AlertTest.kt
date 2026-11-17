package dev.abhibansal.freeisland

import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertTest {
    private val loud = AlertFacts(importance = NotificationManager.IMPORTANCE_HIGH)

    @Test fun `a default or higher notification pops up`() = assertTrue(popsUp(loud))

    @Test fun `low importance, Do Not Disturb and peek suppression hold it back`() {
        assertFalse(popsUp(loud.copy(importance = NotificationManager.IMPORTANCE_LOW)))
        assertFalse(popsUp(loud.copy(matchesFilter = false)))
        assertFalse(popsUp(loud.copy(peekSuppressed = true)))
    }

    @Test fun `a notification its app posted as silent does not pop up`() =
        assertFalse(popsUp(loud.copy(silent = true)))

    @Test fun `group alert behaviour decides between summary and children`() {
        val child = loud.copy(group = "g")
        assertTrue(popsUp(child))
        assertFalse(popsUp(child.copy(groupAlert = Notification.GROUP_ALERT_SUMMARY)))
        assertTrue(popsUp(child.copy(groupAlert = Notification.GROUP_ALERT_CHILDREN)))
        val summary = child.copy(summary = true)
        assertFalse(popsUp(summary.copy(groupAlert = Notification.GROUP_ALERT_CHILDREN)))
        assertTrue(popsUp(summary.copy(groupAlert = Notification.GROUP_ALERT_SUMMARY)))
        assertTrue(popsUp(loud.copy(groupAlert = Notification.GROUP_ALERT_SUMMARY)))
    }

    @Test fun `Android shows a banner only for high importance alerts with banners on`() {
        assertTrue(showsBanner(loud, bannersOn = true))
        assertFalse(showsBanner(loud, bannersOn = false))
        assertFalse(showsBanner(loud.copy(importance = NotificationManager.IMPORTANCE_DEFAULT), bannersOn = true))
        assertFalse(showsBanner(loud.copy(peekSuppressed = true), bannersOn = true))
    }
}
