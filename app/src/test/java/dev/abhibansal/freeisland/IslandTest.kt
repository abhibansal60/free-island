package dev.abhibansal.freeisland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class IslandTest {
    private var clock = 0L
    private var settings = IslandSettings(popupMs = 5_000)
    private val island = Island(settings = { settings }, now = { clock }, self = "island")

    private fun live(key: String, kind: Kind, chronoBase: Long = 0L, accent: Int? = null) =
        Live(key, kind, "pkg", icon = null, title = key, chronoBase = chronoBase, accent = accent)

    @Suppress("DEPRECATION")
    private val reply = android.app.Notification.Action(0, "Reply", null)

    private fun mode() = island.state().mode
    private fun shown() = island.state().live?.key

    @Test fun `notification shows as a capsule and expires`() {
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        assertEquals(Mode.COMPACT, mode())
        assertEquals(5_000L, island.wakeAt())
        clock = 4_999; island.on(Event.Tick)
        assertEquals("msg", shown())
        clock = 5_000; island.on(Event.Tick)
        assertNull(shown())
    }

    @Test fun `expanded popup does not expire, collapsing dismisses it`() {
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        island.on(Event.Tap)
        assertNull(island.wakeAt())
        clock = 60_000; island.on(Event.Tick)
        assertEquals(Mode.EXPANDED, mode())
        assertEquals("msg", shown())
        island.on(Event.Outside)
        assertNull(shown())
    }

    @Test fun `expanded popup setting opens notifications expanded`() {
        settings = settings.copy(popupExpanded = true)
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        assertEquals(Mode.EXPANDED, mode())
    }

    @Test fun `ringing call expands and beats a popup, answering shrinks it`() {
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        island.on(Event.Posted(live("call", Kind.CALL)))
        assertEquals(Mode.EXPANDED, mode())
        assertEquals("call", shown())
        island.on(Event.Posted(live("call", Kind.CALL, chronoBase = 1_000)))
        assertEquals(Mode.COMPACT, mode())
        island.on(Event.Posted(live("msg2", Kind.NOTIF)))
        assertEquals("call", shown())
    }

    @Test fun `a card closes when its item ends, even with music paused in the background`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        island.on(Event.Posted(live("alarm", Kind.ALARM)))
        assertEquals(Mode.EXPANDED, mode())
        assertEquals("alarm", shown())
        island.on(Event.Removed("alarm"))
        assertEquals(Mode.COMPACT, mode())
    }

    @Test fun `a card closes when its item goes away, instead of turning into shortcuts`() {
        island.on(Event.Posted(live("call", Kind.CALL)))
        assertEquals(Mode.EXPANDED, mode())
        island.on(Event.Removed("call"))
        assertEquals(Mode.IDLE, mode())
    }

    @Test fun `open shortcuts stay open when an item goes away`() {
        island.on(Event.Posted(live("timer", Kind.TIMER, chronoBase = 1_000)))
        island.on(Event.Shortcuts)
        island.on(Event.Removed("timer"))
        assertEquals(Mode.EXPANDED, mode())
        assertNull(shown())
    }

    @Test fun `tap on the idle pill opens shortcuts`() {
        assertEquals(Mode.IDLE, mode())
        island.on(Event.Tap)
        assertEquals(Mode.EXPANDED, mode())
        assertNull(shown())
    }

    @Test fun `music tile brings back paused music`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        assertEquals(Mode.IDLE, mode())
        island.on(Event.Tap)
        assertNull(shown())
        island.on(Event.Music)
        assertEquals(Island.MEDIA_KEY, shown())
    }

    @Test fun `playing music shows in the capsule`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        assertEquals(Mode.COMPACT, mode())
        island.on(Event.Media(null, show = false))
        assertEquals(Mode.IDLE, mode())
    }

    @Test fun `paused music stays in the capsule for a while, then leaves`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        clock = 1_000; island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        assertEquals(Island.MEDIA_KEY, shown())
        assertEquals(1_000 + Island.PAUSED_MS, island.wakeAt())
        clock = 1_000 + Island.PAUSED_MS - 1; island.on(Event.Tick)
        assertEquals(Island.MEDIA_KEY, shown())
        clock = 1_000 + Island.PAUSED_MS; island.on(Event.Tick)
        assertEquals(Mode.IDLE, mode())
    }

    @Test fun `music played again after a pause stays`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        assertNull(island.wakeAt())
        clock = Island.PAUSED_MS * 2; island.on(Event.Tick)
        assertEquals(Island.MEDIA_KEY, shown())
    }

    @Test fun `a paused song's card stays open past the pause time`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = true))
        island.on(Event.Tap)
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        clock = Island.PAUSED_MS; island.on(Event.Tick)
        assertEquals(Mode.EXPANDED, mode())
        assertEquals(Island.MEDIA_KEY, shown())
    }

    @Test fun `sideways swipe cycles ongoing items by priority`() {
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(live("nav", Kind.NAV)))
        assertEquals("nav", shown())
        assertEquals(3, island.state().count)
        island.on(Event.Swipe(-1, 0))
        assertEquals("timer", shown())
        island.on(Event.Swipe(-1, 0))
        assertEquals("dl", shown())
        island.on(Event.Swipe(-1, 0))
        assertEquals("nav", shown())
        island.on(Event.Swipe(1, 0))
        assertEquals("dl", shown())
    }

    @Test fun `swipe up dismisses the popup and the unread dot`() {
        settings = settings.copy(showIdle = false)
        island.on(Event.Posted(live("msg", Kind.NOTIF, accent = 7)))
        island.on(Event.Swipe(0, -1))
        assertNull(island.state().unreadColor)
        assertEquals(Mode.HIDDEN, mode())
    }

    @Test fun `unread dot keeps the hidden island visible until tapped`() {
        settings = settings.copy(showIdle = false)
        island.on(Event.Posted(live("msg", Kind.NOTIF, accent = 7)))
        clock = 5_000; island.on(Event.Tick)
        assertEquals(Mode.IDLE, mode())
        assertEquals(7, island.state().unreadColor)
        island.on(Event.Tap)
        island.on(Event.Collapse)
        assertEquals(Mode.HIDDEN, mode())
    }

    @Test fun `led setting off hides the dot`() {
        settings = settings.copy(led = false, showIdle = false)
        island.on(Event.Posted(live("msg", Kind.NOTIF, accent = 7)))
        clock = 5_000; island.on(Event.Tick)
        assertEquals(Mode.HIDDEN, mode())
    }

    @Test fun `removed notification leaves the island`() {
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        island.on(Event.Removed("msg"))
        assertNull(shown())
        assertNull(island.state().unreadColor)
    }

    @Test fun `handling a popup dismisses it`() {
        val msg = live("msg", Kind.NOTIF)
        island.on(Event.Posted(msg))
        island.on(Event.Tap)
        island.on(Event.Handled(msg))
        assertEquals(Mode.IDLE, mode())
        assertNull(shown())
    }

    @Test fun `answering an auto-opened card clears its unread dot and no other`() {
        settings = settings.copy(popupExpanded = true)
        val first = live("first", Kind.NOTIF, accent = 3)
        val second = live("second", Kind.NOTIF, accent = 7)
        island.on(Event.Posted(first))
        island.on(Event.Posted(second))
        island.on(Event.Handled(second))
        assertEquals(3, island.state().unreadColor)
        island.on(Event.Handled(first))
        assertNull(island.state().unreadColor)
    }

    @Test fun `blocked island hides and collapses`() {
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Tap)
        island.on(Event.Blocked(true))
        assertEquals(Mode.HIDDEN, mode())
        island.on(Event.Blocked(false))
        assertEquals(Mode.COMPACT, mode())
    }

    @Test fun `a popup that arrives while blocked expires instead of opening as a card later`() {
        settings = settings.copy(popupExpanded = true)
        island.on(Event.Blocked(true))
        island.on(Event.Posted(live("msg", Kind.NOTIF, accent = 7)))
        assertEquals(5_000L, island.wakeAt())
        clock = 5_000; island.on(Event.Tick)
        island.on(Event.Blocked(false))
        assertEquals(Mode.IDLE, mode())
        assertEquals(7, island.state().unreadColor)
    }

    @Test fun `a call that rings while blocked still opens when the block ends`() {
        settings = settings.copy(popupExpanded = true)
        island.on(Event.Blocked(true))
        island.on(Event.Posted(live("call", Kind.CALL)))
        island.on(Event.Blocked(false))
        assertEquals(Mode.EXPANDED, mode())
        assertEquals("call", shown())
    }

    @Test fun `system events pop up, status stays`() {
        island.on(Event.Posted(live("charging", Kind.EVENT)))
        island.on(Event.Posted(live("flash", Kind.STATUS)))
        assertEquals("charging", shown())
        clock = 5_000; island.on(Event.Tick)
        assertEquals("flash", shown())
    }

    @Test fun `locked phone hides private text and every button but a call's`() {
        island.on(Event.Locked(true))
        val appIcon = android.graphics.drawable.ColorDrawable()
        island.on(Event.Posted(live("msg", Kind.NOTIF).copy(text = "secret plans", actions = listOf(reply),
            badge = "Mum", icon = android.graphics.drawable.ColorDrawable(),
            lockscreen = Lockscreen.REDACT, publicTitle = "WhatsApp", publicIcon = appIcon)))
        val shown = island.state().live!!
        assertEquals("WhatsApp", shown.title)
        assertNull(shown.text)
        assertNull(shown.badge)
        assertSame(appIcon, shown.icon)
        assertEquals(emptyList<Any>(), shown.actions)

        island.on(Event.Posted(live("call", Kind.CALL, chronoBase = 1_000).copy(actions = listOf(reply))))
        assertEquals(1, island.state().live!!.actions.size)

        island.on(Event.Locked(false))
        island.on(Event.Removed("call"))
        assertEquals("secret plans", island.state().live!!.text)
    }

    @Test fun `secret notifications never show on a locked phone`() {
        island.on(Event.Locked(true))
        island.on(Event.Posted(live("bank", Kind.NOTIF).copy(lockscreen = Lockscreen.HIDE)))
        assertNull(shown())
        island.on(Event.Locked(false))
        assertEquals("bank", shown())
    }

    @Test fun `ringing call stays a capsule while Android shows its own call banner`() {
        island.on(Event.Posted(live("call", Kind.CALL).copy(banner = true)))
        assertEquals(Mode.COMPACT, mode())
        assertEquals("call", shown())
    }

    @Test fun `items Android already shows as a chip stay off the island`() {
        island.on(Event.Posted(live("t3", Kind.LIVE).copy(promoted = true)))
        assertNull(shown())
        assertEquals(Mode.IDLE, mode())
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        assertEquals("dl", shown())
        assertEquals(1, island.state().count)
        assertEquals(true, island.state().chip)
    }

    @Test fun `unpromoted delivery stays beside answered call and follows source updates`() {
        island.on(Event.Posted(live("call", Kind.CALL).copy(promoted = true)))
        island.on(Event.Posted(live("delivery", Kind.LIVE).copy(badge = "8 min")))
        assertEquals("delivery", shown())
        assertEquals(Mode.COMPACT, mode())
        assertEquals(true, island.state().chip)
        island.on(Event.Posted(live("delivery", Kind.LIVE).copy(badge = "5 min")))
        assertEquals("5 min", island.state().live!!.badge)
        island.on(Event.Posted(live("delivery", Kind.LIVE).copy(promoted = true)))
        assertNull(shown())
        assertEquals(Mode.IDLE, mode())
        island.on(Event.Removed("delivery"))
        assertNull(shown())
    }

    @Test fun `an answered call leaves the island to Android's call chip`() {
        island.on(Event.Posted(live("call", Kind.CALL)))
        island.on(Event.Posted(live("call", Kind.CALL, chronoBase = 1_000).copy(promoted = true)))
        assertNull(shown())
    }

    @Test fun `a call Android shows as a chip never opens the island, so no menu appears`() {
        island.on(Event.Posted(live("call", Kind.CALL).copy(promoted = true)))
        assertEquals(Mode.IDLE, mode())
        assertNull(shown())
    }

    @Test fun `a call Android shows as a chip does not open the last song's card`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        island.on(Event.Posted(live("call", Kind.CALL).copy(promoted = true)))
        assertEquals(Mode.IDLE, mode())
        assertNull(shown())
    }

    @Test fun `answering a call closes its card instead of showing the last song`() {
        island.on(Event.Media(live(Island.MEDIA_KEY, Kind.MEDIA), show = false))
        island.on(Event.Posted(live("call", Kind.CALL)))
        assertEquals(Mode.EXPANDED, mode())
        island.on(Event.Posted(live("call", Kind.CALL, chronoBase = 1_000).copy(promoted = true)))
        assertEquals(Mode.IDLE, mode())
    }

    @Test fun `an open card whose item leaves the island closes instead of showing shortcuts`() {
        island.on(Event.Posted(live("call", Kind.CALL)))
        assertEquals(Mode.EXPANDED, mode())
        island.on(Event.Posted(live("call", Kind.CALL).copy(promoted = true)))
        assertEquals(Mode.IDLE, mode())
    }

    @Test fun `ringing alarm opens expanded`() {
        island.on(Event.Posted(live("alarm", Kind.ALARM)))
        assertEquals(Mode.EXPANDED, mode())
        assertEquals("alarm", shown())
    }

    // region Side bubble
    private fun next() = island.state().next?.key

    @Test fun `the side bubble shows the ongoing Live a left swipe brings`() {
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        assertNull(next())
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        assertEquals("timer", shown())
        assertEquals("dl", next())
        island.on(Event.Swipe(-1, 0))
        assertEquals("dl", shown())
        assertEquals("timer", next())
        island.on(Event.Removed("timer"))
        assertNull(next())
    }

    @Test fun `an ongoing item from a listed app yields the capsule to typed kinds`() {
        island.on(Event.Posted(live("vpn", Kind.ONGOING)))
        assertEquals("vpn", shown())
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        assertEquals("dl", shown())
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        assertEquals("timer", shown())
        island.on(Event.Removed("timer")); island.on(Event.Removed("dl"))
        assertEquals("vpn", shown())
    }

    @Test fun `a listed ongoing item is one swipe away from a typed one`() {
        island.on(Event.Posted(live("vpn", Kind.ONGOING)))
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        island.on(Event.Swipe(-1, 0))
        assertEquals("vpn", shown())
    }

    @Test fun `with three ongoing Lives the bubble is always the next one in swipe order`() {
        listOf("nav" to Kind.NAV, "timer" to Kind.TIMER, "dl" to Kind.PROGRESS).forEach { (k, kind) -> island.on(Event.Posted(live(k, kind))) }
        repeat(3) {
            val expected = next()
            island.on(Event.Swipe(-1, 0))
            assertEquals(expected, shown())
        }
    }

    @Test fun `no side bubble under a popup, on a card, while blocked or when switched off`() {
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        island.on(Event.Posted(live("msg", Kind.NOTIF)))
        assertNull(next())
        clock = 5_000; island.on(Event.Tick)
        assertEquals("dl", next())
        island.on(Event.Tap)
        assertNull(next())
        island.on(Event.Collapse)
        island.on(Event.Blocked(true))
        assertNull(next())
        island.on(Event.Blocked(false))
        settings = settings.copy(sideBubble = false)
        assertNull(next())
    }

    @Test fun `no side bubble while Android shows a status bar chip`() {
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(live("dl", Kind.PROGRESS)))
        island.on(Event.Posted(live("ride", Kind.LIVE).copy(promoted = true)))
        assertNull(next())
        island.on(Event.Removed("ride"))
        assertEquals("dl", next())
    }

    @Test fun `a locked phone redacts the side bubble and drops a hidden Live from it`() {
        val secret = live("otp", Kind.PROGRESS).copy(lockscreen = Lockscreen.HIDE)
        val private = live("dl", Kind.PROGRESS).copy(lockscreen = Lockscreen.REDACT, publicTitle = "Files", badge = "42%")
        island.on(Event.Posted(live("timer", Kind.TIMER)))
        island.on(Event.Posted(private))
        island.on(Event.Locked(true))
        assertEquals("Files", island.state().next?.title)
        assertNull(island.state().next?.badge)
        island.on(Event.Removed("dl"))
        island.on(Event.Posted(secret))
        assertNull(next())
        island.on(Event.Locked(false))
        assertEquals("otp", next())
    }
    // endregion
}
