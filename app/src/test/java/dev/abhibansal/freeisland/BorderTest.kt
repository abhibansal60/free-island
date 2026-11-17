package dev.abhibansal.freeisland

import org.junit.Assert.*
import org.junit.Test

class BorderTest {
    @Test fun `new posts mint arrivals but refresh swipe expiry and unlock do not`() {
        var now = 0L
        val island = Island({ IslandSettings() }, { now }, "island")
        fun post(key: String, kind: Kind = Kind.NOTIF) = island.on(Event.Posted(Live(key, kind, "pkg", null, key)))
        post("timer", Kind.TIMER)
        assertEquals(1L, island.state().arrival)
        post("timer", Kind.TIMER)
        assertEquals(1L, island.state().arrival)
        post("message")
        assertEquals(2L, island.state().arrival)
        now = 5000; island.on(Event.Tick)
        island.on(Event.Swipe(-1, 0))
        assertEquals(2L, island.state().arrival)
        island.on(Event.Locked(true)); post("private")
        island.on(Event.Locked(false))
        assertEquals(2L, island.state().arrival)
        island.on(Event.Blocked(true)); post("hidden")
        island.on(Event.Blocked(false))
        assertEquals(2L, island.state().arrival)
        island.on(Event.Tap); post("card")
        assertEquals(2L, island.state().arrival)
    }

    @Test fun `burst and static arrivals are discarded without replay or cooldown extension`() {
        val gate = BorderArrival()
        assertFalse(gate.consume(1, false, 0))
        assertFalse(gate.consume(1, true, 1))
        assertTrue(gate.consume(2, true, 2))
        assertFalse(gate.consume(3, true, 4999))
        assertFalse(gate.consume(3, true, 9000))
        assertTrue(gate.consume(4, true, 9001))
        assertFalse(gate.consume(5, false, 15000))
        assertTrue(gate.consume(6, true, 15001))
    }

    @Test fun `redaction clears private colour and metrics including urgent Lives and unread dot`() {
        for (kind in listOf(Kind.NOTIF, Kind.CALL, Kind.ALARM)) {
            val live = Live("private", kind, "app", null, "Secret", text = "Private", badge = "42%",
                accent = 0xFFCC22AA.toInt(), chronoBase = 123, progress = 42, progressMax = 100,
                lockscreen = Lockscreen.REDACT, publicTitle = "Public app")
            val public = live.onLockscreen()
            assertEquals("Public app", public.title)
            assertNull(public.accent); assertNull(public.badge); assertNull(public.text)
            assertEquals(0L, public.chronoBase); assertEquals(0, public.progressMax)
            val island = Island({ IslandSettings() }, { 0 }, "island")
            island.on(Event.Posted(live)); island.on(Event.Locked(true))
            if (kind == Kind.NOTIF) assertEquals(0xFFFFFFFF.toInt(), island.state().unreadColor)
            island.on(Event.Locked(false))
            assertEquals(live.accent, island.state().live?.accent)
            island.on(Event.Locked(true))
            island.on(Event.Posted(live.copy(key = "hidden", lockscreen = Lockscreen.HIDE)))
            assertNotEquals("hidden", island.state().live?.key)
            assertNull(live.copy(publicTitle = null).onLockscreen().art)
            assertEquals("app", live.copy(publicTitle = null).onLockscreen().title)
        }
    }
}
