package dev.abhibansal.freeisland

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassifyTest {
    private val on = ClassifySettings()
    private fun kind(f: NotifFacts, s: ClassifySettings = on) = kindOf(f, s)

    @Test fun `plain notification pops up`() = assertEquals(Kind.NOTIF, kind(NotifFacts("chat")))

    @Test fun `music and group summaries are ignored`() {
        assertNull(kind(NotifFacts("spotify", media = true, ongoing = true)))
        assertNull(kind(NotifFacts("chat", groupSummary = true)))
    }

    @Test fun `calls by category or call person`() {
        assertEquals(Kind.CALL, kind(NotifFacts("dialer", category = Notification.CATEGORY_CALL, ongoing = true)))
        assertEquals(Kind.CALL, kind(NotifFacts("whatsapp", callPerson = true, ongoing = true)))
        assertNull(kind(NotifFacts("dialer", callPerson = true, ongoing = true), on.copy(calls = false)))
    }

    @Test fun `ongoing navigation, timer and progress`() {
        assertEquals(Kind.NAV, kind(NotifFacts("maps", category = Notification.CATEGORY_NAVIGATION, ongoing = true)))
        assertEquals(Kind.TIMER, kind(NotifFacts("clock", chronometer = true, ongoing = true)))
        assertEquals(Kind.PROGRESS, kind(NotifFacts("files", progressMax = 100, ongoing = true)))
        assertEquals(Kind.PROGRESS, kind(NotifFacts("files", indeterminate = true, ongoing = true)))
    }

    @Test fun `an unrecognised ongoing notification shows only for an app the user listed`() {
        val vpn = NotifFacts("vpn", ongoing = true)
        assertNull(kind(vpn))
        assertEquals(Kind.ONGOING, kind(vpn, on.copy(ongoingApps = setOf("vpn"))))
        assertNull(kind(vpn, on.copy(ongoingApps = setOf("vpn"), blocked = setOf("vpn"))))
        assertNull(kind(vpn, on.copy(ongoingApps = setOf("vpn"), notifs = false)))
        assertNull(kind(NotifFacts("vpn", ongoing = true, liveRequest = true), on.copy(ongoingApps = setOf("vpn"), notifs = false)))
    }

    @Test fun `a listed app keeps its typed kinds, and Live Updates and music stay as they were`() {
        val listed = on.copy(ongoingApps = setOf("app"))
        assertEquals(Kind.CALL, kind(NotifFacts("app", callPerson = true, ongoing = true), listed))
        assertEquals(Kind.PROGRESS, kind(NotifFacts("app", progressMax = 100, ongoing = true), listed))
        assertEquals(Kind.LIVE, kind(NotifFacts("app", promoted = true, ongoing = true), listed))
        assertNull(kind(NotifFacts("app", media = true, ongoing = true), listed))
        assertEquals(Kind.NOTIF, kind(NotifFacts("app"), listed))
    }

    @Test fun `a call that is not ongoing is a normal notification`() {
        // A missed call or a chat tagged as a call must not open as ringing, or skip lock screen redaction.
        assertEquals(Kind.NOTIF, kind(NotifFacts("voip", category = Notification.CATEGORY_CALL)))
        assertEquals(Kind.NOTIF, kind(NotifFacts("voip", callPerson = true)))
    }

    @Test fun `non-ongoing chronometer is a normal notification`() =
        assertEquals(Kind.NOTIF, kind(NotifFacts("app", chronometer = true)))

    @Test fun `other ongoing notifications are ignored`() = assertNull(kind(NotifFacts("vpn", ongoing = true)))

    @Test fun `blocked apps and switched-off features are ignored`() {
        assertNull(kind(NotifFacts("spam"), on.copy(blocked = setOf("spam"))))
        assertNull(kind(NotifFacts("chat"), on.copy(notifs = false)))
        assertNull(kind(NotifFacts("clock", chronometer = true, ongoing = true), on.copy(timers = false)))
    }

    @Test fun `ringing alarm, switched off with alarms`() {
        assertEquals(Kind.ALARM, kind(NotifFacts("clock", category = Notification.CATEGORY_ALARM, ongoing = true)))
        assertEquals(Kind.NOTIF, kind(NotifFacts("clock", category = Notification.CATEGORY_ALARM)))
        assertNull(kind(NotifFacts("clock", category = Notification.CATEGORY_ALARM, ongoing = true), on.copy(alarms = false)))
    }

    @Test fun `promoted ongoing notifications are live updates`() {
        assertEquals(Kind.LIVE, kind(NotifFacts("uber", ongoing = true, promoted = true)))
        // A more specific kind wins over the generic live update.
        // A Live Update with a progress bar (a ride, a delivery) stays a Live Update, so its short status shows.
        assertEquals(Kind.LIVE, kind(NotifFacts("uber", progressMax = 100, ongoing = true, promoted = true)))
        assertEquals(Kind.TIMER, kind(NotifFacts("clock", chronometer = true, ongoing = true, promoted = true)))
    }

    @Test fun `unpromoted live requests persist and respect notification preferences`() {
        val request = NotifFacts("delivery", ongoing = true, liveRequest = true)
        assertEquals(Kind.LIVE, kind(request))
        assertEquals(Kind.LIVE, kind(request.copy(progressMax = 100)))
        assertEquals(Kind.TIMER, kind(request.copy(chronometer = true)))
        assertEquals(Kind.NAV, kind(request.copy(category = Notification.CATEGORY_NAVIGATION)))
        assertEquals(Kind.NOTIF, kind(request.copy(ongoing = false)))
        assertNull(kind(request, on.copy(notifs = false)))
        assertNull(kind(request, on.copy(blocked = setOf("delivery"))))
        assertEquals(Kind.PROGRESS, kind(request.copy(progressMax = 100), on.copy(notifs = false)))
        assertEquals(Kind.PROGRESS, kind(request.copy(progressMax = 100), on.copy(blocked = setOf("delivery"))))
        assertNull(kind(request.copy(media = true)))
        assertNull(kind(request.copy(groupSummary = true)))
        // Promoted updates still clear space for Android's chip with notifications off.
        assertEquals(Kind.LIVE, kind(request.copy(promoted = true), on.copy(notifs = false)))
    }

    @Test fun `percent badge for setProgress and ProgressStyle`() {
        assertEquals("42%", percent(42, 100))
        assertNull(percent(0, 0))

        // ProgressStyle's max is the sum of its segment lengths, often milliseconds: 7 h into a 12 h flight.
        assertEquals("58%", percent(25_200_000, 43_200_000))
        // Apps overshoot or go negative; Android's bar clamps, so does the badge.
        assertEquals("100%", percent(130, 100))
        assertEquals("0%", percent(-5, 100))
    }

    @Test fun `percent always rounds down and clamps even at integer limits`() {
        val bounds = listOf(Int.MIN_VALUE, -101, -1, 0, 1, 99, 100, 101, 25_200_000, 43_200_000, Int.MAX_VALUE - 1, Int.MAX_VALUE)
        for (max in bounds) for (progress in bounds) {
            val badge = percent(progress, max)
            if (max <= 0) {
                assertNull(badge)
            } else {
                val label = "progress=$progress max=$max badge=$badge"
                val shown = requireNotNull(badge).removeSuffix("%").toLong()
                val numerator = 100L * progress.coerceIn(0, max)
                assertTrue(label, badge.endsWith('%') && shown in 0..100)
                assertTrue(label, shown * max <= numerator && numerator < (shown + 1) * max)
            }
        }
    }
}
