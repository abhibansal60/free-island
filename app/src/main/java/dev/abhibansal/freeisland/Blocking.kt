package dev.abhibansal.freeisland

/** Everything that can keep the island off the screen, read by the service on every render. */
data class BlockFacts(
    val screenshotting: Boolean = false,
    /** The screen is being recorded or shared (Android 15+). */
    val recorded: Boolean = false,
    val hiddenForApp: Boolean = false,
    /** A phone (not a tablet) held sideways. */
    val landscape: Boolean = false,
    val hideLandscape: Boolean = true,
    /** The app in front hid the status bar (videos, games, readers). */
    val fullscreen: Boolean = false,
    val hideFullscreen: Boolean = true,
    val locked: Boolean = false,
    val showOnLockscreen: Boolean = true,
    /** UiModeManager reports car mode, which Android Auto turns on. */
    val carMode: Boolean = false,
    val quietDriving: Boolean = true,
)

fun blocked(f: BlockFacts) = f.screenshotting || f.recorded || f.hiddenForApp ||
    (f.hideLandscape && f.landscape) || (f.hideFullscreen && f.fullscreen) || (f.locked && !f.showOnLockscreen) || (f.quietDriving && f.carMode)
