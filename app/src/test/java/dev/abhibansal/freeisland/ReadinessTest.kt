package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessTest {
    private val ready = ReadyFacts(
        islandEnabled = true, islandShown = true, islandFailed = false,
        notifsGranted = true, notifsConnected = true, advancedProtection = false,
    )
    private val off = ready.copy(islandEnabled = false, islandShown = false, notifsGranted = false, notifsConnected = false)

    private fun all() = (0 until 64).map { b ->
        fun bit(i: Int) = b and (1 shl i) != 0
        ReadyFacts(bit(0), bit(1), bit(2), bit(3), bit(4), bit(5))
    }

    @Test fun `ready only when the window is up and the listener is granted and connected`() = all().forEach {
        assertEquals(it.toString(), it.islandShown && it.notifsGranted && it.notifsConnected, readiness(it) == Readiness.READY)
    }

    @Test fun `a grant alone never claims ready`() {
        assertEquals(Readiness.STARTING, readiness(ready.copy(islandShown = false)))
        assertEquals(Readiness.NOTIFS_CONNECTING, readiness(ready.copy(notifsConnected = false)))
    }

    @Test fun `granted access is never asked for again`() = all().filter { it.notifsGranted }.forEach {
        assertTrue(it.toString(), readiness(it) != Readiness.NEEDS_NOTIFS)
    }

    @Test fun `advanced protection is named only while the island is not running`() = all().forEach {
        assertEquals(it.toString(), it.advancedProtection && !it.islandShown, readiness(it) == Readiness.BLOCKED)
    }

    @Test fun `each lifecycle step`() {
        assertEquals("denied", Readiness.OFF, readiness(off))
        assertEquals("notifications denied", Readiness.NEEDS_NOTIFS, readiness(ready.copy(notifsGranted = false, notifsConnected = false)))
        assertEquals("switched on, binding", Readiness.STARTING, readiness(off.copy(islandEnabled = true)))
        assertEquals("connected, window not attached yet", Readiness.STARTING, readiness(ready.copy(islandShown = false)))
        assertEquals("window refused", Readiness.FAILED, readiness(ready.copy(islandShown = false, islandFailed = true)))
        assertEquals("window refused, then switched off", Readiness.OFF, readiness(off.copy(islandFailed = true)))
        assertEquals("listener dropped", Readiness.NOTIFS_CONNECTING, readiness(ready.copy(notifsConnected = false)))
        assertEquals("listener back", Readiness.READY, readiness(ready))
        assertEquals("destroyed before connecting", Readiness.STARTING, readiness(ready.copy(islandShown = false, notifsConnected = false)))
        assertEquals("advanced protection", Readiness.BLOCKED, readiness(ready.copy(islandShown = false, advancedProtection = true)))
    }

    @Test fun `the watcher is told about changes only until it stops watching`() {
        var calls = 0
        val watcher = { calls++; Unit }
        val other = { Unit }
        ReadinessWatch.watch(watcher)
        ReadinessWatch.changed()
        ReadinessWatch.unwatch(other)
        assertTrue("another screen's stop must not remove this one", ReadinessWatch.watching)
        ReadinessWatch.unwatch(watcher)
        ReadinessWatch.changed()
        assertEquals(1, calls)
        assertFalse(ReadinessWatch.watching)
    }
}
