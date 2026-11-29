package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

/** What a locked phone may reveal about notifications it must hide. */
class IslandLockTest {
    private var settings = IslandSettings()
    private val island = Island(settings = { settings }, now = { 0L }, self = "island")

    private fun notif(key: String, accent: Int, lockscreen: Lockscreen) =
        Live(key, Kind.NOTIF, "pkg", icon = null, title = key, accent = accent, lockscreen = lockscreen)

    @Test fun `the unread dot ignores hidden notifications while locked`() {
        island.on(Event.Posted(notif("shown", 1, Lockscreen.SHOW)))
        island.on(Event.Posted(notif("secret", 2, Lockscreen.HIDE)))
        island.on(Event.Swipe(dx = 0, dy = -1))
        island.on(Event.Posted(notif("secret", 2, Lockscreen.HIDE)))
        island.on(Event.Locked(true))
        assertNull(island.state().unreadColor)
        island.on(Event.Locked(false))
        assertEquals(2, island.state().unreadColor)
    }

    @Test fun `the dot falls back to the newest visible notification`() {
        island.on(Event.Posted(notif("shown", 1, Lockscreen.REDACT)))
        island.on(Event.Posted(notif("secret", 2, Lockscreen.HIDE)))
        island.on(Event.Locked(true))
        assertEquals(0xFFFFFFFF.toInt(), island.state().unreadColor)
    }

    @Test fun `expanded popup style does not open a card for a hidden notification`() {
        settings = IslandSettings(popupExpanded = true)
        island.on(Event.Locked(true))
        island.on(Event.Posted(notif("secret", 2, Lockscreen.HIDE)))
        assertEquals(Mode.IDLE, island.state().mode)
        island.on(Event.Posted(notif("shown", 1, Lockscreen.SHOW)))
        assertEquals(Mode.EXPANDED, island.state().mode)
    }

    private fun song() = Live(Island.MEDIA_KEY, Kind.MEDIA, "player", icon = null, title = "song", playing = true)

    @Test fun `volume settings need an unlock while media playback controls do not`() {
        val volume = UserIntent.Quick("volume")
        assertTrue(island.allows(volume))
        island.on(Event.Locked(true))
        assertFalse(island.allows(volume))
        assertTrue(island.state().locked)
        assertTrue(island.allows(UserIntent.Media("playpause")))
        island.on(Event.Locked(false))
        assertTrue(island.allows(volume))
        assertFalse(island.state().locked)
    }

    @Test fun `my UPI QR needs an unlocked phone`() {
        val showQr = UserIntent.Quick(MY_UPI_QR)
        assertTrue(island.allows(showQr))
        island.on(Event.Locked(true))
        assertFalse(island.allows(showQr))
        island.on(Event.Locked(false))
        assertTrue(island.allows(showQr))
    }

    @Test fun `a private message redacts the sender conversation and avatar together`() {
        val avatar = android.graphics.drawable.ColorDrawable()
        val appIcon = android.graphics.drawable.ColorDrawable()
        val message = Live("chat", Kind.NOTIF, "chat.app", icon = avatar, title = "Priya · Weekend plans",
            text = "Dinner at eight?", lockscreen = Lockscreen.REDACT, publicTitle = "Chat", publicIcon = appIcon)
        island.on(Event.Posted(message))
        island.on(Event.Locked(true))
        assertEquals("Chat", island.state().live?.title)
        assertNull(island.state().live?.text)
        assertTrue(island.state().live?.icon === appIcon)
        island.on(Event.Locked(false))
        assertEquals("Priya · Weekend plans", island.state().live?.title)
        assertTrue(island.state().live?.icon === avatar)
        island.on(Event.Posted(message.copy(lockscreen = Lockscreen.HIDE)))
        island.on(Event.Locked(true))
        assertNull(island.state().live)
    }

    @Test fun `music stays on the locked island unless music on lock screen is off`() {
        island.on(Event.Media(song(), show = true))
        island.on(Event.Locked(true))
        assertEquals(Island.MEDIA_KEY, island.state().live?.key)
        settings = settings.copy(musicOnLock = false)
        assertNull(island.state().live)
        island.on(Event.Locked(false))
        assertEquals(Island.MEDIA_KEY, island.state().live?.key)
    }

    @Test fun `the music tile does not open a hidden song on a locked phone`() {
        settings = settings.copy(musicOnLock = false)
        island.on(Event.Media(song(), show = false))
        island.on(Event.Locked(true))
        island.on(Event.Shortcuts)
        island.on(Event.Music)
        assertNull(island.state().live)
    }

    @Test fun `a locked phone keeps only a call's or alarm's buttons`() {
        @Suppress("DEPRECATION") val action = android.app.Notification.Action(0, "Mark read", null)
        val msg = notif("msg", 1, Lockscreen.SHOW)
        val intents = { l: Live -> listOf(UserIntent.Open(l), UserIntent.Dismiss(l), UserIntent.Action(l, action), UserIntent.Reply(l, action, "hi")) }
        island.on(Event.Locked(true))
        intents(msg).forEach { assertFalse("$it", island.allows(it)) }
        for (kind in listOf(Kind.CALL, Kind.ALARM)) intents(msg.copy(kind = kind)).forEach { assertTrue("$it", island.allows(it)) }
        assertTrue(island.allows(UserIntent.Tap))
        assertTrue(island.allows(UserIntent.Media("playpause")))
        island.on(Event.Locked(false))
        intents(msg).forEach { assertTrue("$it", island.allows(it)) }
    }

    @Test fun `the island's own items still open on a locked phone, but take no other buttons`() {
        val flash = Live("flash", Kind.STATUS, "island", icon = null, title = "Flashlight on")
        island.on(Event.Locked(true))
        assertTrue(island.allows(UserIntent.Open(flash)))
        assertFalse(island.allows(UserIntent.Dismiss(flash)))
    }
}
