package dev.abhibansal.freeisland

enum class Mode { HIDDEN, IDLE, COMPACT, EXPANDED }

data class IslandState(
    val mode: Mode,
    val live: Live?,
    /** The Side bubble: the ongoing Live a left swipe would bring, while the Capsule has room to show it. */
    val next: Live? = null,
    /** How many ongoing items there are, for the swipe hint dots. */
    val count: Int = 0,
    val index: Int = 0,
    val unreadColor: Int? = null,
    val shortcuts: List<Shortcut> = emptyList(),
    val flashOn: Boolean = false,
    /** PhonePe is installed, so the Scan QR tile can open its scanner. */
    val canScan: Boolean = false,
    /** Android shows a status bar chip left of the camera, so the capsule grows right only. */
    val chip: Boolean = false,
    /** Controls that open settings are hidden while the phone is locked. */
    val locked: Boolean = false,
    /** Changes only when a newly posted Live wins an unlocked Capsule. */
    val arrival: Long = 0,
    val hasUpiQr: Boolean = false,
    /** Flashlight strength steps and the current step; a slider shows only when [flashMax] is above 1. */
    val flashMax: Int = 1,
    val flashLevel: Int = 1,
)

/** The settings the island's rules read. */
data class IslandSettings(
    val popupExpanded: Boolean = false,
    val popupMs: Long = 5_000,
    val showIdle: Boolean = true,
    val led: Boolean = true,
    /** Android's own media-on-lock-screen setting is unreadable, so the island has its own. */
    val musicOnLock: Boolean = true,
    val sideBubble: Boolean = true,
)

sealed interface Event {
    data class Posted(val live: Live) : Event
    data class Removed(val key: String) : Event
    /** Latest music. Shown in the capsule when [show], or for [Island.PAUSED_MS] after it pauses; kept either way for the Music tile. */
    data class Media(val live: Live?, val show: Boolean) : Event
    /** The phone is locked: private text and buttons must not show. */
    data class Locked(val on: Boolean) : Event
    /** Landscape, a hidden app, the lock screen or a screenshot: the island must not show. */
    data class Blocked(val on: Boolean) : Event
    data object Tap : Event
    /** dx: -1 left, 1 right. dy: -1 up, 1 down. */
    data class Swipe(val dx: Int, val dy: Int) : Event
    data object Outside : Event
    data object Collapse : Event
    /** The user opened, answered or replied to [live]; it is done. */
    data class Handled(val live: Live) : Event
    data object Shortcuts : Event
    /** Music tile: expand the last song, if there is one. */
    data object Music : Event
    /** Time passed; popups may expire. */
    data object Tick : Event
}

/**
 * Decides what the island shows. Feed it [Event]s, read [state].
 * No Android calls: the service turns system callbacks into events and draws the state.
 */
class Island(private val settings: () -> IslandSettings, private val now: () -> Long, private val self: String) {
    private enum class Card { LIVE, MUSIC, SHORTCUTS }

    private val ongoing = LinkedHashMap<String, Live>()
    private var popup: Live? = null
    private var popupUntil = 0L
    private var selected: String? = null
    private var card: Card? = null
    private val expanded get() = card != null
    /** Notifications not yet seen; the newest one the lock state allows colours the dot. */
    private val unread = LinkedHashMap<String, Live>()
    private var blocked = false
    private var locked = false
    /** When paused music leaves the capsule, or 0 while it plays or is gone. */
    private var pausedUntil = 0L
    private var arrival = 0L

    /** The last song seen, playing or paused. */
    var lastMedia: Live? = null
        private set

    fun on(event: Event) {
        when (event) {
            is Event.Posted -> {
                val fresh = !ongoing.containsKey(event.live.key) && !unread.containsKey(event.live.key) && popup?.key != event.live.key
                post(event.live)
                if (fresh && !locked && !blocked && !expanded && current()?.key == event.live.key) arrival++
            }
            is Event.Removed -> {
                val shownOnCard = if (expanded && card != Card.SHORTCUTS) current()?.key else null
                removeOngoing(event.key)
                unread.remove(event.key)
                if (popup?.key == event.key) popup = null
                // A card whose item ended (call hung up elsewhere, alarm stopped) closes. It must not turn into
                // whatever else is ongoing (a paused song).
                if (shownOnCard == event.key) collapse()
            }
            is Event.Media -> {
                lastMedia = event.live
                when {
                    event.live == null -> removeOngoing(MEDIA_KEY)
                    event.show -> { ongoing[MEDIA_KEY] = event.live; pausedUntil = 0 }
                    // Pausing keeps the song in reach for a while, so play is one tap away.
                    MEDIA_KEY in ongoing -> { ongoing[MEDIA_KEY] = event.live; if (pausedUntil == 0L) pausedUntil = now() + PAUSED_MS }
                }
            }
            is Event.Locked -> locked = event.on
            is Event.Blocked -> {
                if (event.on && !blocked) collapse()
                blocked = event.on
            }
            Event.Tap -> expand()
            is Event.Swipe -> swipe(event.dx, event.dy)
            Event.Outside -> if (expanded) collapse()
            Event.Collapse -> collapse()
            is Event.Handled -> {
                if (popup?.key == event.live.key) popup = null
                unread.remove(event.live.key)
                collapse()
            }
            Event.Shortcuts -> card = Card.SHORTCUTS
            Event.Music -> if (lastMedia?.let(::visible) == true && current()?.let(::ringsOnIsland) != true) {
                card = Card.MUSIC
                popup = null
            }
            Event.Tick -> {
                if (!expanded && popup != null && now() >= popupUntil) popup = null
                if (pausedUntil != 0L && now() >= pausedUntil) removeOngoing(MEDIA_KEY)
            }
        }
        // A card with nothing left to show closes, whatever emptied it (an item ended, or became an Android chip
        // as an outgoing call does). Left open it would fall back to the shortcuts menu.
        if (expanded && card != Card.SHORTCUTS && current() == null) collapse()
    }

    /**
     * A locked phone keeps only a call's or alarm's buttons; opening, replying or clearing anything else needs an
     * unlock, as in Android's shade. The island's own items (flashlight, system events) still open.
     */
    fun allows(intent: UserIntent): Boolean {
        if (intent is UserIntent.Quick && (intent.action == "volume" || intent.action == MY_UPI_QR)) return !locked
        val live = when (intent) {
            is UserIntent.Open -> intent.live.takeIf { it.pkg != self }
            is UserIntent.Action -> intent.live
            is UserIntent.Reply -> intent.live
            is UserIntent.Dismiss -> intent.live
            else -> null
        }
        return !locked || live == null || live.kind == Kind.CALL || live.kind == Kind.ALARM
    }

    /** When to send the next [Event.Tick], or null if nothing will expire. */
    fun wakeAt(): Long? = listOfNotNull(popupUntil.takeIf { popup != null && !expanded }, pausedUntil.takeIf { it != 0L }).minOrNull()

    fun state(): IslandState {
        val list = ordered()
        val live = current(list.firstOrNull())?.let { if (locked) it.onLockscreen() else it }
        val led = if (settings().led) unread.values.lastOrNull(::visible)?.let { if (locked && it.lockscreen == Lockscreen.REDACT) WHITE else it.accent ?: WHITE } else null
        val mode = when {
            blocked -> Mode.HIDDEN
            expanded -> Mode.EXPANDED
            live != null -> Mode.COMPACT
            settings().showIdle || led != null -> Mode.IDLE
            else -> Mode.HIDDEN
        }
        val index = list.indexOfFirst { it.key == live?.key }
        val chip = ongoing.values.any { it.promoted && visible(it) }
        // Only beside a Capsule showing an ongoing Live: a Popup is passing through, and the space right of the
        // camera is where the Capsule grows while Android shows a chip (ADR 0007).
        val next = if (mode == Mode.COMPACT && popup == null && !chip && index >= 0 && list.size > 1 && settings().sideBubble)
            list[(index + 1) % list.size].let { if (locked) it.onLockscreen() else it } else null
        return IslandState(
            mode = mode,
            live = live,
            next = next,
            count = if (popup == null) list.size else 0,
            index = index.coerceAtLeast(0),
            unreadColor = led,
            chip = chip,
            locked = locked,
            arrival = arrival,
        )
    }

    private fun post(live: Live) {
        if (live.kind.popup) {
            // A finished download or ended ride comes back as a plain notification under the same key.
            removeOngoing(live.key)
            popup = live
            popupUntil = now() + settings().popupMs
            if (live.kind == Kind.NOTIF) {
                unread[live.key] = live
                // A card opened under a block would never expire and would open, stale, when the block ends.
                if (!expanded && settings().popupExpanded && visible(live) && !blocked) card = Card.LIVE
            }
            return
        }
        val shownOnCard = expanded && card != Card.SHORTCUTS && current()?.key == live.key
        // A queued download can become ongoing under its original notification key.
        if (popup?.key == live.key) {
            if (shownOnCard) collapse()
            popup = null
        }
        unread.remove(live.key)
        val before = ongoing.put(live.key, live)
        // An item Android shows as a chip is off the island (ADR 0007): it never opens the card, and a card showing
        // it closes. Left open, the card would fall back to the last song.
        if (live.promoted) { if (shownOnCard) collapse(); return }
        if (before == null && ringsOnIsland(live) && visible(live)) {
            card = Card.LIVE
            selected = live.key
            popup = null
        }
        if (shownOnCard && live.kind == Kind.CALL && live.chronoBase != 0L && before?.chronoBase == 0L) card = null
    }

    private fun ringsOnIsland(live: Live) = live.kind == Kind.ALARM ||
        live.kind == Kind.CALL && live.chronoBase == 0L && !live.banner

    private fun removeOngoing(key: String) {
        ongoing.remove(key)
        if (selected == key) selected = null
        if (key == MEDIA_KEY) pausedUntil = 0
    }

    private fun expand() {
        unread.clear()
        val live = current()
        if (live == null) card = Card.SHORTCUTS
        else if (!expanded) card = if (live.kind == Kind.MEDIA) Card.MUSIC else Card.LIVE
    }

    private fun swipe(dx: Int, dy: Int) {
        when {
            dy < 0 -> if (expanded) collapse() else { popup = null; unread.clear() }
            dy > 0 -> expand()
            else -> {
                popup = null
                val list = ordered()
                if (list.size < 2) return
                val key = current(list.first())?.key
                val i = list.indexOfFirst { it.key == key }.coerceAtLeast(0)
                selected = list[(i + (if (dx > 0) -1 else 1) + list.size) % list.size].key
                if (card == Card.MUSIC) card = Card.LIVE
            }
        }
    }

    private fun collapse() {
        if (expanded) popup = null
        card = null
    }

    private fun visible(l: Live) =
        !locked || l.lockscreen != Lockscreen.HIDE && (l.kind != Kind.MEDIA || settings().musicOnLock)

    /** Items Android already shows as a status bar chip stay off the island (ADR 0007). */
    private fun eligible(live: Live) = !live.promoted && visible(live)

    private fun ordered() = ongoing.values.filter(::eligible).sortedByDescending { it.kind.priority }

    private fun topOngoing(): Live? {
        var top: Live? = null
        for (live in ongoing.values) {
            if ((top == null || live.kind.priority > top.kind.priority) && eligible(live)) top = live
        }
        return top
    }

    private fun current(top: Live? = topOngoing()): Live? {
        // A popup shows unless something more urgent (a call) is going on.
        popup?.takeIf(::visible)?.let { p -> if (top == null || top.kind.priority <= p.kind.priority) return p }
        if (card == Card.SHORTCUTS) return null
        if (card == Card.MUSIC) return lastMedia?.takeIf(::visible)
        selected?.let { k -> ongoing[k]?.takeIf(::eligible)?.let { return it } }
        return top ?: lastMedia?.takeIf { expanded && visible(it) }
    }

    companion object {
        const val MEDIA_KEY = "media"
        const val PAUSED_MS = 3 * 60_000L
        private const val WHITE = 0xFFFFFFFF.toInt()
    }
}
