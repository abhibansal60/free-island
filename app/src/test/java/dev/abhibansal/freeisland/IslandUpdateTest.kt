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

    @Test fun `a ringing call that ends closes its card instead of opening shortcuts`() {
        island.on(Event.Posted(live("call", Kind.CALL)))
        assertEquals(Mode.EXPANDED, island.state().mode)
        island.on(Event.Removed("call"))
        assertEquals(Mode.IDLE, island.state().mode)
    }

    @Test fun `an alarm stopped elsewhere closes its card back to the running timer`() {
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(live("alarm", Kind.ALARM)))
        island.on(Event.Removed("alarm"))
        assertEquals(Mode.COMPACT, island.state().mode)
        assertEquals("timer", shown())
    }

    @Test fun `a notification that becomes a download shows the download, not the old popup`() {
        island.on(Event.Posted(live("dl", Kind.NOTIF)))
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        assertEquals(Kind.PROGRESS, island.state().live?.kind)
        assertNull(island.state().unreadColor)
    }

    @Test fun `an open popup card that becomes a download closes instead of jumping to another item`() {
        val island = Island(settings = { IslandSettings(popupExpanded = true) }, now = { clock }, self = "island")
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(live("dl", Kind.NOTIF)))
        assertEquals(Mode.EXPANDED, island.state().mode)
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        assertEquals(Mode.COMPACT, island.state().mode)
    }
}
