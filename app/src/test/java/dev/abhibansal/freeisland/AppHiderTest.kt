package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHiderTest {
    private var picked = emptySet<String>()
    private var sensitive = true
    private val hider = AppHider({ picked }, { sensitive }, "island", { listOf("keyboard") })

    @Test fun `opening a banking app hides the island and leaving it shows it again`() {
        assertTrue(hider.windowOpened("in.org.npci.upiapp"))
        assertTrue(hider.hidden)
        assertTrue(hider.windowOpened("com.example.notes"))
        assertFalse(hider.hidden)
    }

    @Test fun `the shade, keyboards and the island itself leave the state alone`() {
        hider.windowOpened("com.dashlane")
        listOf("island", "com.android.systemui", "keyboard").forEach {
            assertFalse(hider.windowOpened(it))
            assertTrue(hider.hidden)
        }
    }

    @Test fun `turning the switch off applies to the app in front at once`() {
        hider.windowOpened("com.dashlane")
        sensitive = false
        assertTrue(hider.prefsChanged())
        assertFalse(hider.hidden)
        sensitive = true
        assertTrue(hider.prefsChanged())
        assertTrue(hider.hidden)
    }

    @Test fun `picking the app in front hides it at once, and nothing changes before any app opened`() {
        assertFalse(hider.prefsChanged())
        hider.windowOpened("com.example.notes")
        picked = setOf("com.example.notes")
        assertTrue(hider.prefsChanged())
        assertTrue(hider.hidden)
    }

    @Test fun `repeated windows in the current app and overlay windows skip the keyboard lookup`() {
        val pickedApp = "com.example.notes"
        val otherApp = "com.example.reader"
        for (firstHidden in listOf(false, true)) for (repetitions in 0..5) {
            val first = if (firstHidden) pickedApp else otherApp
            val second = if (firstHidden) otherApp else pickedApp
            var lookups = 0
            val hider = AppHider({ setOf(pickedApp) }, { false }, "island") {
                lookups++
                listOf("keyboard")
            }

            assertEquals(firstHidden, hider.windowOpened(first))
            repeat(repetitions) {
                for (pkg in listOf(first, "island", "com.android.systemui")) {
                    assertFalse(hider.windowOpened(pkg))
                    assertEquals(firstHidden, hider.hidden)
                }
            }
            assertEquals(1, lookups)
            assertTrue(hider.windowOpened(second))
            assertEquals(!firstHidden, hider.hidden)
            assertEquals(2, lookups)
        }
    }
}
