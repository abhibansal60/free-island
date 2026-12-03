package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPropertyTest {
    private val flags = listOf(false, true)
    private val left = Event.Swipe(-1, 0)
    private val right = Event.Swipe(1, 0)

    private fun live(key: String, kind: Kind) = Live(key, kind, "pkg", icon = null, title = key)

    @Test fun `swiping visits every eligible Live once in stable priority order`() {
        val variants = listOf(Kind.NAV, Kind.TIMER, Kind.PROGRESS, Kind.ONGOING).map { live("", it) } +
            listOf(live("", Kind.NAV).copy(lockscreen = Lockscreen.HIDE), live("", Kind.LIVE).copy(promoted = true))
        for (a in variants) for (b in variants) for (c in variants) for (locked in flags) for (sideBubble in flags) {
            val island = Island({ IslandSettings(sideBubble = sideBubble) }, { 0 }, "island")
            val posted = listOf(a, b, c).mapIndexed { index, item -> item.copy(key = index.toString()) }
            val label = "posted=$posted locked=$locked sideBubble=$sideBubble"
            island.on(Event.Locked(locked))
            posted.forEach { island.on(Event.Posted(it)) }

            // Use explicit tie-breaking in the oracle, independent of sort stability.
            val order = posted.filter { !it.promoted && (!locked || it.lockscreen != Lockscreen.HIDE) }
                .sortedWith(compareByDescending<Live> { it.kind.priority }.thenBy { it.key })
            val chip = posted.any { it.promoted }
            val initial = island.state()
            assertEquals(label, chip, initial.chip)
            assertEquals(label, order.size, initial.count)
            assertEquals(label, order.firstOrNull()?.key, initial.live?.key)
            assertEquals(label, if (order.isEmpty()) Mode.IDLE else Mode.COMPACT, initial.mode)
            for ((index, expected) in order.withIndex()) {
                val state = island.state()
                val next = order[(index + 1) % order.size].key
                assertEquals(label, expected.key, state.live?.key)
                assertEquals(label, index, state.index)
                assertEquals(label, next.takeIf { sideBubble && !chip && order.size > 1 }, state.next?.key)
                island.on(left)
                assertEquals(label, next, island.state().live?.key)
                island.on(right)
                assertEquals(label, state, island.state())
                island.on(left)
            }
            assertEquals(label, initial, island.state())
        }
    }

    @Test fun `ending an ongoing Live clears its selection even when the key is reused`() {
        for (kind in listOf(Kind.TIMER, Kind.PROGRESS, Kind.ONGOING)) for (endsAsPopup in flags) {
            var clock = 0L
            val island = Island({ IslandSettings() }, { clock }, "island")
            val selected = live("selected", kind)
            island.on(Event.Posted(live("nav", Kind.NAV)))
            island.on(Event.Posted(selected))
            island.on(left)
            assertEquals(selected, island.state().live)
            if (endsAsPopup) {
                island.on(Event.Posted(selected.copy(kind = Kind.NOTIF)))
                clock = requireNotNull(island.wakeAt())
                island.on(Event.Tick)
            } else {
                island.on(Event.Removed(selected.key))
            }
            assertEquals(1, island.state().count)
            island.on(Event.Posted(selected))
            assertEquals("kind=$kind endsAsPopup=$endsAsPopup", "nav", island.state().live?.key)
            assertNull(island.state().unreadColor)
        }
    }

    @Test fun `a popup upgraded under the same key drops its timer and unread mark`() {
        for (expanded in flags) for (locked in flags) for (blocked in flags) for (privacy in Lockscreen.entries) {
            val island = Island({ IslandSettings(popupExpanded = expanded) }, { 0 }, "island")
            val popup = live("upgrade", Kind.NOTIF).copy(lockscreen = privacy)
            island.on(Event.Locked(locked))
            island.on(Event.Blocked(blocked))
            island.on(Event.Posted(popup))
            island.on(Event.Posted(popup.copy(kind = Kind.PROGRESS)))
            assertNull(island.wakeAt())
            assertNull(island.state().unreadColor)
            island.on(Event.Blocked(false))
            island.on(Event.Locked(false))
            assertEquals(Mode.COMPACT, island.state().mode)
            assertEquals(Kind.PROGRESS, island.state().live?.kind)
        }
    }

    @Test fun `media that leaves the capsule loses its swipe selection`() {
        for (expires in flags) {
            var clock = 0L
            val island = Island({ IslandSettings() }, { clock }, "island")
            val song = live(Island.MEDIA_KEY, Kind.MEDIA)
            island.on(Event.Posted(live("nav", Kind.NAV)))
            island.on(Event.Media(song, show = true))
            island.on(left)
            assertEquals(song.key, island.state().live?.key)
            if (expires) {
                island.on(Event.Media(song, show = false))
                clock = requireNotNull(island.wakeAt())
                island.on(Event.Tick)
            } else {
                island.on(Event.Media(null, show = false))
            }
            assertEquals(1, island.state().count)
            island.on(Event.Media(song, show = true))
            assertEquals("expires=$expires", "nav", island.state().live?.key)
        }
    }

    @Test fun `a ringing Live takes over Shortcuts when Android leaves it to the island`() {
        val ringing = listOf(Kind.CALL to false, Kind.CALL to true, Kind.ALARM to false)
        for ((kind, banner) in ringing) for (locked in flags) for (promoted in flags) for (hidden in flags) {
            val island = Island({ IslandSettings() }, { 0 }, "island")
            val urgent = live("urgent", kind).copy(promoted = promoted, banner = banner,
                lockscreen = if (hidden) Lockscreen.HIDE else Lockscreen.SHOW)
            val opens = !promoted && !banner && !(hidden && locked)
            island.on(Event.Locked(locked))
            island.on(Event.Shortcuts)
            island.on(Event.Posted(urgent))
            assertEquals(Mode.EXPANDED, island.state().mode)
            assertEquals(urgent.key.takeIf { opens }, island.state().live?.key)
            island.on(Event.Removed(urgent.key))
            assertEquals(if (opens) Mode.IDLE else Mode.EXPANDED, island.state().mode)
        }
    }

    @Test fun `a blocked popup expires and only an unseen visible notification leaves a dot`() {
        for (expanded in flags) for (locked in flags) for (privacy in Lockscreen.entries) {
            for (handled in flags) for (timeout in listOf(1L, 5_000L, 15_000L)) {
                var clock = 100L
                val settings = IslandSettings(popupExpanded = expanded, popupMs = timeout)
                val island = Island({ settings }, { clock }, "island")
                val popup = live("popup", Kind.NOTIF).copy(lockscreen = privacy, accent = 7)
                island.on(Event.Locked(locked))
                island.on(Event.Blocked(true))
                island.on(Event.Posted(popup))
                assertEquals(Mode.HIDDEN, island.state().mode)
                val deadline = clock + timeout
                assertEquals(deadline, island.wakeAt())
                clock = deadline - 1
                island.on(Event.Tick)
                assertEquals(deadline, island.wakeAt())
                if (handled) island.on(Event.Handled(popup))
                clock = deadline
                island.on(Event.Tick)
                island.on(Event.Blocked(false))
                assertEquals(Mode.IDLE, island.state().mode)
                assertNull(island.wakeAt())
                assertEquals(when {
                    handled || locked && privacy == Lockscreen.HIDE -> null
                    locked && privacy == Lockscreen.REDACT -> 0xFFFFFFFF.toInt()
                    else -> 7
                }, island.state().unreadColor)
            }
        }
    }

    @Test fun `locking closes a music card when the song is hidden`() {
        for (show in flags) for (musicOnLock in flags) for (privacy in Lockscreen.entries) {
            val island = Island({ IslandSettings(musicOnLock = musicOnLock) }, { 0 }, "island")
            val song = live(Island.MEDIA_KEY, Kind.MEDIA).copy(lockscreen = privacy, text = "private song text")
            island.on(Event.Media(song, show))
            island.on(Event.Music)
            assertEquals(Mode.EXPANDED, island.state().mode)
            island.on(Event.Locked(true))
            val state = island.state()
            if (!musicOnLock || privacy == Lockscreen.HIDE) {
                assertEquals(Mode.IDLE, state.mode)
                assertNull(state.live)
                island.on(Event.Locked(false))
                assertTrue(island.state().mode in listOf(Mode.IDLE, Mode.COMPACT))
            } else {
                assertEquals(Mode.EXPANDED, state.mode)
                val shown = requireNotNull(state.live)
                assertEquals(song.key, shown.key)
                if (privacy == Lockscreen.REDACT) {
                    assertEquals(song.pkg, shown.title)
                    assertNull(shown.text)
                }
            }
        }
    }
}
