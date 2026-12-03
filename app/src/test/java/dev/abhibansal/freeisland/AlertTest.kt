package dev.abhibansal.freeisland

import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertTest {
    @Test fun `every alert suppression rule independently vetoes popups and banners`() {
        val flags = listOf(false, true)
        val groupRules = mapOf(
            Notification.GROUP_ALERT_ALL to setOf("single", "child", "summary"),
            Notification.GROUP_ALERT_SUMMARY to setOf("single", "summary"),
            Notification.GROUP_ALERT_CHILDREN to setOf("single", "child"),
        )
        for (importance in NotificationManager.IMPORTANCE_NONE..NotificationManager.IMPORTANCE_MAX) {
            for ((groupAlert, allowedRoles) in groupRules) for (role in listOf("single", "child", "summary")) {
                for (matchesFilter in flags) for (peekSuppressed in flags) for (silent in flags) {
                    val facts = AlertFacts(importance, matchesFilter, peekSuppressed, silent,
                        group = "g".takeUnless { role == "single" }, summary = role == "summary", groupAlert = groupAlert)
                    val expected = role in allowedRoles && matchesFilter && !peekSuppressed && !silent
                    assertEquals(facts.toString(), expected && importance >= NotificationManager.IMPORTANCE_DEFAULT, popsUp(facts))
                    for (bannersOn in flags) assertEquals(facts.toString(),
                        expected && bannersOn && importance >= NotificationManager.IMPORTANCE_HIGH, showsBanner(facts, bannersOn))
                }
            }
        }
    }
}
