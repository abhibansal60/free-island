package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsFileTest {
    private val prefs = mapOf<String, Any>(
        "height" to 40,
        "lockscreen" to false,
        "bg" to "#FF101010",
        "apps_hide" to setOf("com.netflix.mediaclient", "com.google.android.youtube"),
        "apps_block" to emptySet<String>(),
        "card_radius" to 24,
        "morph" to "smooth",
        "hide_sensitive" to false,
    )

    @Test fun `settings survive a save and load`() = assertEquals(prefs, readSettings(writeSettings(prefs)))

    @Test fun `a broken or foreign file loads only what it understands`() {
        val text = "height=i:abc\nled=b:true\nwho knows\nBAD KEY=b:true\nmax_lines=i:6\ncolour=x:red\n"
        assertEquals(mapOf("led" to true, "max_lines" to 6), readSettings(text))
    }
}
