package dev.abhibansal.freeisland

/** Which app is in front, and whether the island must stay off in it. */
class AppHider(
    private val picked: () -> Set<String>,
    private val sensitive: () -> Boolean,
    private val self: String,
    private val imePackages: () -> List<String>,
) {
    var hidden = false
        private set
    private var foreground: String? = null

    /** An app window opened. True when [hidden] changed. */
    fun windowOpened(pkg: String): Boolean {
        // The shade, keyboards and the island itself are not "the app you are in".
        if (pkg == self || pkg == "com.android.systemui") return false
        // Asking for the keyboards is a binder call, so only when the app in front changed.
        if (pkg != foreground) { if (pkg in imePackages()) return false; foreground = pkg }
        return update()
    }

    /** The hide list or the banking switch changed: apply it to the app in front at once, not at the next window change. */
    fun prefsChanged() = update()

    private fun update(): Boolean {
        val pkg = foreground ?: return false
        val hide = hiddenIn(pkg, picked(), sensitive())
        if (hide == hidden) return false
        hidden = hide
        return true
    }
}
