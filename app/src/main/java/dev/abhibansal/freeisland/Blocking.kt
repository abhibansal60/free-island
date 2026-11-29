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

/**
 * Password managers, banks and payment apps. Best effort, not a security boundary: Android still draws its own banners,
 * and an app missing here is one the user adds under "Hide the island in these apps".
 */
val SENSITIVE_APPS = setOf(
    "com.x8bit.bitwarden", "com.onepassword.android", "com.agilebits.onepassword", "com.lastpass.lpandroid",
    "com.dashlane", "proton.android.pass", "com.kunzisoft.keepass.free", "com.kunzisoft.keepass.libre",
    "com.sbi.lotusintouch", "com.snapwork.hdfc", "com.csam.icici.bank.imobile", "com.axis.mobile",
    "com.msf.kbank.mobile", "in.org.npci.upiapp", "net.one97.paytm", "com.phonepe.app",
    "com.google.android.apps.nbu.paisa.user", "com.google.android.apps.walletnfcrel",
    "com.chase.sig.android", "com.infonow.bofa", "com.wf.wellsfargomobile", "com.revolut.revolut",
    "co.uk.getmondo", "com.paypal.android.p2pmobile",
)

/** Whether the island stays off in [pkg]: an app the user picked, or a sensitive one while that switch is on. */
fun hiddenIn(pkg: String, picked: Set<String>, sensitive: Boolean) = pkg in picked || (sensitive && pkg in SENSITIVE_APPS)
