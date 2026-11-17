package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** An item changing under the same key, or ending. */
class IslandUpdateTest {
    private var clock = 0L
    private val island = Island(settings = { IslandSettings(popupMs = 5_000) }, now = { clock }, self = "island")

    private fun live(key: String, kind: Kind) = Live(key, kind, "pkg", icon = null, title = key)
    private fun shown() = island.state().live?.key

    @Test fun `a download that finishes as a notification leaves the ongoing list`() {
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        island.on(Event.Posted(live("dl", Kind.NOTIF)))
        assertEquals(Kind.NOTIF, island.state().live?.kind)
        clock = 5_000; island.on(Event.Tick)
        assertNull(shown())
    }

    @Test fun `a removed item's swipe selection does not come back with its key`() {
        island.on(Event.Posted(live("nav", Kind.NAV)))
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Swipe(dx = -1, dy = 0))
        assertEquals("timer", shown())
        island.on(Event.Removed("timer"))
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        assertEquals("nav", shown())
    }
}
