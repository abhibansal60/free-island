package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Test

/** What TalkBack reads for the capsule: the title plus what its right side shows. */
class SpokenTest {
    private fun live(kind: Kind, title: String = "movie.mp4") = Live("k", kind, "pkg", icon = null, title = title)

    @Test fun `a download reads its percent`() =
        assertEquals("movie.mp4, 42%", live(Kind.PROGRESS).copy(badge = "42%", progress = 42, progressMax = 100).spoken(0))

    @Test fun `a download without a max reads as in progress`() =
        assertEquals("movie.mp4, in progress", live(Kind.PROGRESS).copy(indeterminate = true).spoken(0))

    @Test fun `music reads playing or paused`() {
        assertEquals("Song, playing", live(Kind.MEDIA, "Song").copy(playing = true).spoken(0))
        assertEquals("Song, paused", live(Kind.MEDIA, "Song").spoken(0))
    }

    @Test fun `a call reads how long it has run, a countdown how long is left`() {
        assertEquals("Mum, 4:49", live(Kind.CALL, "Mum").copy(chronoBase = 1_000).spoken(1_000 + 289_000))
        assertEquals("Timer, 4:49 left", live(Kind.TIMER, "Timer").copy(chronoBase = 290_000, countDown = true).spoken(1_000))
    }

    @Test fun `a ringing call or a Live Update reads its badge`() {
        assertEquals("Mum, Incoming call", live(Kind.CALL, "Mum").copy(badge = "Incoming call").spoken(0))
        assertEquals("Ride, 3 min", live(Kind.LIVE, "Ride").copy(badge = "3 min").spoken(0))
    }

    @Test fun `a badge that repeats the title is not read twice`() =
        assertEquals("Hi", live(Kind.NOTIF, "Hi").copy(badge = "Hi").spoken(0))
}
