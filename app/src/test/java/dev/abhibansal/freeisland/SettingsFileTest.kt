package dev.abhibansal.freeisland

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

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
        "outline" to true,
    )

    @Test fun `settings survive a save and load`() = assertEquals(prefs, readSettings(writeSettings(prefs)))

    @Test fun `a broken or foreign file loads only what it understands`() {
        val text = "height=i:abc\nled=b:true\nwho knows\nBAD KEY=b:true\nmax_lines=i:6\ncolour=x:red\nfont=s:serif\n"
        assertEquals(mapOf("led" to true, "max_lines" to 6), readSettings(text))
    }

    // A wrong type stored under a real key throws ClassCastException on every start, until Clear storage.
    @Test fun `a value of the wrong type for its setting is skipped`() {
        val text = "height=s:tall\nled=i:1\nbg=b:true\napps_hide=s:com.example\nmorph=set:smooth\nside=i:60\n"
        assertEquals(mapOf("side" to 60), readSettings(text))
    }

    @Test fun `a number outside its slider is skipped`() {
        val text = "height=i:-5\nmax_width=i:100000\noffset_y=i:150\nmax_lines=i:0\n"
        assertEquals(mapOf("offset_y" to 150), readSettings(text))
    }

    /** A setting added to the screen without a load rule would be saved and then silently dropped. */
    @Test fun `every setting on the screen loads at both ends of its range`() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/xml/prefs.xml")).getElementsByTagName("*")
        var checked = 0
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as Element
            val key = node.getAttribute("app:key")
            val values: List<Any> = when (node.tagName) {
                "SwitchPreferenceCompat" -> listOf(true, false)
                "SeekBarPreference" -> listOf(node.getAttribute("app:min").toInt(), node.getAttribute("android:max").toInt())
                "ListPreference" -> listOf("any")
                else -> continue
            }
            for (v in values) {
                assertEquals("$key=$v", mapOf(key to v), readSettings(writeSettings(mapOf(key to v))))
                checked++
            }
        }
        assert(checked > 40) { "read only $checked values from prefs.xml" }
    }
}
