package dev.abhibansal.freeisland

import android.media.AudioManager.RINGER_MODE_NORMAL
import android.media.AudioManager.RINGER_MODE_SILENT
import android.media.AudioManager.RINGER_MODE_VIBRATE
import org.junit.Assert.assertEquals
import org.junit.Test

class RingerTest {
    @Test fun `ring goes to vibrate`() = assertEquals(RINGER_MODE_VIBRATE, nextRinger(RINGER_MODE_NORMAL))

    @Test fun `vibrate and silent go back to ring`() {
        assertEquals(RINGER_MODE_NORMAL, nextRinger(RINGER_MODE_VIBRATE))
        assertEquals(RINGER_MODE_NORMAL, nextRinger(RINGER_MODE_SILENT))
    }
}
