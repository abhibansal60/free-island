package dev.abhibansal.freeisland

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Side bubble shows only where it fits right of the Capsule, so the Capsule never leaves the camera for it. */
class SideBubbleTest {
    @Test fun `fits beside a default Capsule on a centred camera`() {
        assertTrue(bubbleFits(screen = 411, capsule = 128, centre = 0, bubble = 48))
    }

    @Test fun `a wide Capsule on a narrow screen leaves no room`() {
        assertFalse(bubbleFits(screen = 360, capsule = 288, centre = 0, bubble = 48))
        assertTrue(bubbleFits(screen = 360, capsule = 264, centre = 0, bubble = 48))
    }

    @Test fun `a camera near the right edge leaves no room, one near the left does`() {
        assertFalse(bubbleFits(screen = 411, capsule = 128, centre = 141, bubble = 48))
        assertTrue(bubbleFits(screen = 411, capsule = 128, centre = -141, bubble = 48))
    }
}
