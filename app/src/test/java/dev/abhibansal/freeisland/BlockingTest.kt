package dev.abhibansal.freeisland

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockingTest {
    private val clear = BlockFacts()

    @Test fun `nothing in the way shows the island`() = assertFalse(blocked(clear))

    @Test fun `car mode hides the island while quiet while driving is on`() {
        assertTrue(blocked(clear.copy(carMode = true)))
        assertFalse(blocked(clear.copy(carMode = true, quietDriving = false)))
    }

    @Test fun `a fullscreen app hides the island while hide in fullscreen is on`() {
        assertTrue(blocked(clear.copy(fullscreen = true)))
        assertFalse(blocked(clear.copy(fullscreen = true, hideFullscreen = false)))
    }

    @Test fun `screen capture, hidden apps, landscape and the lock screen still hide it`() {
        assertTrue(blocked(clear.copy(screenshotting = true)))
        assertTrue(blocked(clear.copy(recorded = true)))
        assertTrue(blocked(clear.copy(hiddenForApp = true)))
        assertTrue(blocked(clear.copy(landscape = true)))
        assertFalse(blocked(clear.copy(landscape = true, hideLandscape = false)))
        assertTrue(blocked(clear.copy(locked = true, showOnLockscreen = false)))
        assertFalse(blocked(clear.copy(locked = true)))
    }
}
