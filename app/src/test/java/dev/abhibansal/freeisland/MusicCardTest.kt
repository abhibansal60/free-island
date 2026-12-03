package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicCardTest {
    private val song = live(Island.MEDIA_KEY, Kind.MEDIA)

    private fun live(key: String, kind: Kind) = Live(key, kind, "test", icon = null, title = key)

    @Test fun `the Music tile opens the song with another Live already present`() {
        for (kind in listOf(Kind.NAV, Kind.TIMER, Kind.PROGRESS)) for (show in listOf(false, true)) {
            val island = Island({ IslandSettings() }, { 0L }, "island")
            island.on(Event.Posted(live("other", kind)))
            island.on(Event.Media(song, show))
            island.on(Event.Shortcuts)
            island.on(Event.Music)

            assertEquals(Mode.EXPANDED, island.state().mode)
            assertEquals("kind=$kind show=$show", song, island.state().live)
        }
    }

    @Test fun `an open Music card keeps the song until its session ends`() {
        for (open in listOf(Event.Music, Event.Tap)) for (kind in listOf(Kind.NAV, Kind.TIMER, Kind.PROGRESS)) {
            val island = Island({ IslandSettings() }, { 0L }, "island")
            val other = live("other", kind)
            island.on(Event.Media(song, show = true))
            island.on(open)
            island.on(Event.Posted(other))

            val nextSong = song.copy(title = "next song")
            island.on(Event.Media(nextSong, show = true))
            assertEquals(Mode.EXPANDED, island.state().mode)
            assertEquals("open=$open kind=$kind", nextSong, island.state().live)

            island.on(Event.Media(null, show = false))
            assertEquals(Mode.COMPACT, island.state().mode)
            assertEquals(other, island.state().live)
        }
    }

    @Test fun `urgent Lives take over Music only when the island handles the ringing UI`() {
        val ringing = listOf(live("call", Kind.CALL), live("alarm", Kind.ALARM))
        val androidHandles = listOf(live("call", Kind.CALL).copy(banner = true), live("call", Kind.CALL).copy(promoted = true))
        for (urgent in ringing + androidHandles) {
            val island = Island({ IslandSettings() }, { 0L }, "island")
            island.on(Event.Media(song, show = false))
            island.on(Event.Music)
            island.on(Event.Posted(urgent))

            val expected = if (urgent in ringing) urgent else song
            assertEquals(expected, island.state().live)
            island.on(Event.Music)
            assertEquals(expected, island.state().live)
        }
    }

    @Test fun `an explicit horizontal swipe leaves the Music card for the next ongoing Live`() {
        val island = Island({ IslandSettings() }, { 0L }, "island")
        val navigation = live("nav", Kind.NAV)
        island.on(Event.Media(song, show = true))
        island.on(Event.Posted(navigation))
        island.on(Event.Music)
        assertEquals(song, island.state().live)
        island.on(Event.Swipe(-1, 0))
        assertEquals(Mode.EXPANDED, island.state().mode)
        assertEquals(navigation, island.state().live)
    }

    @Test fun `locking closes Music when its song becomes hidden even if navigation remains visible`() {
        val island = Island({ IslandSettings(musicOnLock = false) }, { 0L }, "island")
        val navigation = live("nav", Kind.NAV)
        island.on(Event.Media(song, show = true))
        island.on(Event.Posted(navigation))
        island.on(Event.Music)
        island.on(Event.Locked(true))

        assertEquals(Mode.COMPACT, island.state().mode)
        assertEquals(navigation.key, island.state().live?.key)
    }
}
