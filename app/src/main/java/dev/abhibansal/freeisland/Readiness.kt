package dev.abhibansal.freeisland

/** What the setup screen can truthfully say about the island. */
enum class Readiness { BLOCKED, OFF, STARTING, FAILED, NEEDS_NOTIFS, NOTIFS_CONNECTING, READY }

/**
 * Facts read when the setup screen asks; none is stored. A switch that is on is not a running service:
 * Android binds both services asynchronously, the island's window attaches after its service connects,
 * and Android can drop the notification listener while access stays granted.
 */
data class ReadyFacts(
    /** Free Island is on in Accessibility settings. */
    val islandEnabled: Boolean,
    /** The island's window is attached. */
    val islandShown: Boolean,
    /** The service connected but Android refused its window. */
    val islandFailed: Boolean,
    /** Notification access is granted. */
    val notifsGranted: Boolean,
    /** The notification listener is connected. */
    val notifsConnected: Boolean,
    val advancedProtection: Boolean,
)

fun readiness(f: ReadyFacts): Readiness = when {
    f.islandShown -> when {
        !f.notifsGranted -> Readiness.NEEDS_NOTIFS
        !f.notifsConnected -> Readiness.NOTIFS_CONNECTING
        else -> Readiness.READY
    }
    f.advancedProtection -> Readiness.BLOCKED
    !f.islandEnabled -> Readiness.OFF
    f.islandFailed -> Readiness.FAILED
    else -> Readiness.STARTING
}

/**
 * Lets the visible setup screen redraw when a service connects or disconnects or the island's window comes or
 * goes. One watcher, set only while that screen is started. Main thread only.
 */
object ReadinessWatch {
    private var watcher: (() -> Unit)? = null
    val watching get() = watcher != null

    fun watch(onChange: () -> Unit) { watcher = onChange }
    fun unwatch(onChange: () -> Unit) { if (watcher === onChange) watcher = null }
    fun changed() { watcher?.invoke() }
}
