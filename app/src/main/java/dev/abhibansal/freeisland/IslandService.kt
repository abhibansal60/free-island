package dev.abhibansal.freeisland

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.RemoteInput
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import android.service.notification.NotificationListenerService
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.content.res.AppCompatResources

/** Owns the island window and decides what it shows. */
class IslandService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager
    private lateinit var root: IslandRoot
    private lateinit var view: IslandView
    private lateinit var lp: WindowManager.LayoutParams
    /** Pill x offset from screen centre that sits on the camera, in px. */
    private var camX = 0

    private lateinit var island: Island
    private val appHider by lazy { AppHider({ prefs.apps(Prefs.APPS_HIDE) }, { prefs.hideSensitive }, packageName, ::imePackages) }
    private lateinit var fullscreen: FullscreenWatch
    /**
     * Read live, not cached: a stale value would show private content on the lock screen. Screen-off counts as
     * locked until the user unlocks, since the keyguard often isn't up yet when SCREEN_OFF arrives.
     */
    private val locked get() = screenOff || getSystemService(KeyguardManager::class.java).isKeyguardLocked
    private var screenOff = false
    private var hasUpiQr = false
    /** Android 15+ hides notifications from screen shares and recordings; the island must too. */
    private var recorded = false
    private var screenshotting = false
    private val tick = Runnable { on(Event.Tick) }
    private var demoCleanup: Runnable? = null

    private lateinit var media: MediaWatcher
    private lateinit var events: SystemEvents
    private lateinit var torch: Torch
    private val accents = Accents()

    // region lifecycle
    override fun onServiceConnected() {
        instance = this
        prefs = Prefs(this)
        hasUpiQr = UpiQrStore(this).load() != null
        wm = getSystemService(WindowManager::class.java)
        fullscreen = FullscreenWatch(wm, handler, ::render)
        island = Island(settings = { prefs.islandSettings() }, now = SystemClock::uptimeMillis, self = packageName)
        view = IslandView(this, ::handle)
        root = IslandRoot(this, view, isCard = { island.state().mode == Mode.EXPANDED },
            onOutside = { on(Event.Outside) }, onBack = { on(Event.Collapse) },
            // A tap on a player's fullscreen button, or one that brings the bars back.
            onAnyTouch = { fullscreen.check(600) },
            // The same as swiping the Capsule left.
            onNext = { handle(UserIntent.Swipe(-1, 0)) })
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "FreeIsland"
        }
        position()
        // Android can revoke the service while it connects (switched off and on fast); the window token is then
        // dead and addView throws. Crashing here would take the listener down too, so stop and let Android rebind.
        if (runCatching { wm.addView(root, lp) }.isFailure) { instance = null; windowFailed = true; ReadinessWatch.changed(); return }
        events = SystemEvents(this, prefs, ::post).also { it.register() }
        media = MediaWatcher(this, handler, prefs, accents::of, ::on)
        registerScreenReceiver()
        watchRecording()
        torch = Torch(this, handler, ::updateFlash)
        // Only now: a settings change reaches media and torch, which a refused window never creates.
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        media.setup()
        // Android can drop a notification listener (updates, low memory); ask for it back.
        IslandListener.instance?.resync() ?: runCatching {
            NotificationListenerService.requestRebind(ComponentName(this, IslandListener::class.java))
        }
        // addView attaches asynchronously; render() deliberately skips an unattached window.
        root.post { render() }
    }

    override fun onDestroy() {
        instance = null
        windowFailed = false
        ReadinessWatch.changed()
        // Android can destroy the service before it ever connected.
        if (!::events.isInitialized) { super.onDestroy(); return }
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        runCatching { unregisterReceiver(screenReceiver) }
        if (Build.VERSION.SDK_INT >= 35) runCatching { wm.removeScreenRecordingCallback(recordingCallback) }
        events.unregister()
        media.release()
        if (::torch.isInitialized) torch.release()
        runCatching { wm.removeView(root) }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    fun shown() = ::root.isInitialized && root.isAttachedToWindow

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        fullscreen.afterAppSwitch()
        val pkg = event.packageName?.toString() ?: return
        if (appHider.windowOpened(pkg)) render()
    }

    private fun imePackages() = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::island.isInitialized) return
        view.cancelDecoration()
        position(); render()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == null || key == "f_media" || key == "f_paused") media.update()
        if (key == null || key == "f_flash") updateFlash()
        if (key == null || key == "f_notifs" || key == Prefs.APPS_BLOCK || key == Prefs.APPS_ONGOING) IslandListener.instance?.resync()
        if (key == null || key == Prefs.APPS_HIDE || key == "hide_sensitive") appHider.prefsChanged()
        view.cancelDecoration()
        position(); render()
    }

    fun onListenerReady() = handler.post { media.setup() }
    // endregion

    // region position
    /** Centres the pill on the camera hole, then applies the user's nudge. */
    private fun position() {
        val dp = resources.displayMetrics.density
        val metrics = wm.currentWindowMetrics
        val screenW = metrics.bounds.width()
        val cut = metrics.windowInsets.displayCutout?.boundingRectTop?.takeIf { !it.isEmpty }
        val h = (prefs.height * dp).toInt()
        camX = (cut?.let { it.centerX() - screenW / 2 } ?: 0) + (prefs.offsetX * dp).toInt()
        // No top cutout (tablets, upside down): sit in the middle of the status bar.
        val camY = cut?.centerY() ?: (metrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top / 2).coerceAtLeast(h / 2)
        view.cameraGap = cut?.let { it.width() + (8 * dp).toInt() } ?: 0
        root.slop = ((48 * dp).toInt() - h + 1).coerceAtLeast(0) / 2
        lp.y = camY - h / 2 - root.slop + (prefs.offsetY * dp).toInt()
        if (root.isAttachedToWindow) wm.updateViewLayout(root, lp)
    }
    // endregion

    // region state
    fun post(live: Live) = handler.post { on(Event.Posted(live.copy(accent = live.accent ?: accents.of(live)))) }

    fun remove(key: String) = handler.post { on(Event.Removed(key)) }

    private fun on(event: Event) {
        // Notification posts must see current keyguard state before minting an arrival token.
        island.on(Event.Locked(locked))
        island.on(event)
        render()
    }

    /** Draws the island's state and fits the window around it. */
    private fun render() {
        // No window (startup, or addView failed while Android revoked the service): nothing to draw into.
        if (!::island.isInitialized || !::root.isInitialized || !root.isAttachedToWindow) return
        // Tablets live in landscape, so only phones count it as "watching a video or playing".
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            resources.configuration.smallestScreenWidthDp < 600
        val locked = locked
        island.on(Event.Locked(locked))
        island.on(Event.Blocked(blocked(BlockFacts(
            screenshotting = screenshotting, recorded = recorded, hiddenForApp = appHider.hidden,
            landscape = landscape, hideLandscape = prefs.hideLandscape,
            fullscreen = fullscreen.on, hideFullscreen = prefs.hideFullscreen,
            locked = locked, showOnLockscreen = prefs.lockscreen,
            carMode = getSystemService(UiModeManager::class.java).currentModeType == Configuration.UI_MODE_TYPE_CAR,
            quietDriving = prefs.quietDriving,
        ))))
        val state = island.state()
        val mode = state.mode
        view.render(state.copy(
            shortcuts = if (mode == Mode.EXPANDED && state.live == null) loadShortcuts(prefs.apps(Prefs.APPS_SHORTCUTS)) else emptyList(),
            flashOn = torch.on,
            flashMax = torch.maxLevel,
            flashLevel = if (mode == Mode.EXPANDED && state.live?.key == "flash" && torch.maxLevel > 1) torch.level() else 1,
            hasUpiQr = hasUpiQr,
            canScan = mode == Mode.EXPANDED && state.live == null && phonePeScanIntent().resolveActivity(packageManager) != null,
        ))
        handler.removeCallbacks(tick)
        island.wakeAt()?.let { handler.postAtTime(tick, it) }
        // The overlay only takes focus from a touch that lands while it is focusable, so a card that can
        // reply turns focusable before the Reply tap. Focus stays with the app until the card is touched.
        keyboard(mode == Mode.EXPANDED && state.live?.actions.orEmpty().any { it.remoteInputs != null })
        // Expanded cards centre on the screen; the pill follows the camera but never leaves the screen.
        val screenW = wm.currentWindowMetrics.bounds.width()
        val room = ((screenW - view.targetWidth) / 2).coerceAtLeast(0)
        val centre = if (mode == Mode.EXPANDED) 0 else (camX + view.shiftX).coerceIn(-room, room)
        view.cameraOffset = camX - centre
        // The Capsule never moves for the Side bubble: it shows only where its whole touch target fits to the right.
        root.showNext(state.next?.takeIf { bubbleFits(screenW, view.targetWidth, centre, root.bubbleSpace()) }, state.locked)
        // The bubble widens the window to the right only, so the window's centre moves right by half of it.
        val x = centre + root.bubbleWidth / 2
        val flags = if (mode != Mode.HIDDEN) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags != lp.flags || x != lp.x) { lp.flags = flags; lp.x = x; wm.updateViewLayout(root, lp) }
    }

    internal fun refreshUpiQr(available: Boolean) {
        hasUpiQr = available
        render()
    }

    // endregion

    // region user intents
    private fun handle(intent: UserIntent) {
        if (intent !is UserIntent.Open && !allowed(intent)) {
            if (intent is UserIntent.Quick && intent.action == "volume")
                Toast.makeText(this, R.string.volume_unlock, Toast.LENGTH_SHORT).show()
            return
        }
        when (intent) {
            UserIntent.Tap -> on(Event.Tap)
            UserIntent.DoubleTap -> quick(prefs.doubleTap)
            UserIntent.LongPress -> quick(prefs.longPress)
            is UserIntent.Swipe -> on(Event.Swipe(intent.dx, intent.dy))
            is UserIntent.Open -> open(intent.live)
            is UserIntent.Dismiss -> {
                intent.live.sbnKey?.let { IslandListener.instance?.cancelNotification(it) }
                on(Event.Handled(intent.live))
            }
            is UserIntent.Action -> done(intent.live, dispatch(this, intent.action.actionIntent))
            is UserIntent.Reply -> reply(intent)
            is UserIntent.Media -> media.command(intent.cmd)
            is UserIntent.Seek -> media.controller?.transportControls?.seekTo(intent.ms)
            is UserIntent.FlashLevel -> torch.setLevel(intent.level)
            is UserIntent.Launch -> if (launch(this, intent.pkg)) on(Event.Collapse) else failed()
            is UserIntent.Quick -> quick(intent.action)
        }
    }

    private fun open(live: Live) {
        if (!allowed(UserIntent.Open(live))) return on(Event.Collapse)
        val opened = when {
            // Tapping the flashlight item turns it off; the island's other own items just close.
            live.pkg == packageName -> { if (live.key == "flash") quick("flashlight"); true }
            live.contentIntent != null -> dispatch(this, live.contentIntent)
            else -> launch(this, live.pkg)
        }
        done(live, opened)
    }

    private fun reply(r: UserIntent.Reply) {
        val inputs = r.action.remoteInputs ?: return
        val fill = Intent()
        val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, r.text) } }
        RemoteInput.addResultsToIntent(inputs, fill, results)
        done(r.live, dispatch(this, r.action.actionIntent, fill))
    }

    /**
     * Android took the action, so [live] is done. Refused, the card and any typed reply stay for a retry while the
     * notification is still there; the message names nothing from it, as it may show on a locked phone.
     */
    private fun done(live: Live, sent: Boolean) = if (sent) on(Event.Handled(live)) else failed()

    /** A toast would be dropped: the app has no notification permission, and Android hides background toasts then. */
    private fun failed() = view.failed(getString(R.string.action_failed))

    /** The lock state is read live: the island's copy is only as fresh as the last render. */
    private fun allowed(intent: UserIntent): Boolean {
        island.on(Event.Locked(locked))
        return island.allows(intent)
    }

    /** Runs a tile or gesture action; the same names are used by the double-tap and long-press settings. */
    private fun quick(action: String) {
        when (action) {
            "screenshot" -> {
                screenshotting = true
                on(Event.Collapse)
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 350)
                handler.postDelayed({ screenshotting = false; render() }, 1500)
            }
            "flashlight" -> torch.toggle()
            "playpause" -> media.command("playpause")
            "volume" -> {
                // Recheck the keyguard at execution time, including shortcuts assigned to a gesture.
                if (allowed(UserIntent.Quick("volume"))) {
                    openVolumePanel(this)
                } else Toast.makeText(this, R.string.volume_unlock, Toast.LENGTH_SHORT).show()
                on(Event.Collapse)
            }
            // Redraw so the panel tile updates even when the ringer popup is turned off.
            "ringer" -> { toggleRinger(this); render() }
            "music" -> if (island.lastMedia != null) on(Event.Music) else media.command("playpause")
            "open" -> island.state().live?.let { open(it) } ?: on(Event.Shortcuts)
            "shortcuts" -> on(Event.Shortcuts)
            MY_UPI_QR -> if (hasUpiQr && allowed(UserIntent.Quick(MY_UPI_QR))) {
                if (openUpiQrViewer()) on(Event.Collapse)
                else failed()
            }
            "scan" -> { runCatching { startActivity(phonePeScanIntent()) }; on(Event.Collapse) }
        }
    }

    private fun keyboard(on: Boolean) {
        val flags = if (on) lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (flags != lp.flags) { lp.flags = flags; wm.updateViewLayout(root, lp) }
    }
    // endregion

    /** Shows sample ongoing items so every capsule type can be tried without a real call or timer. */
    fun demo() {
        val items = demoItems(this)
        items.forEach { post(it) }
        demoCleanup?.let { handler.removeCallbacks(it) }
        demoCleanup = Runnable { items.forEach { remove(it.key) } }.also { handler.postDelayed(it, 20_000) }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOff = true
                    // Lock screen settings may have changed since items were posted; re-read their rules.
                    IslandListener.instance?.resync()
                }
                Intent.ACTION_USER_PRESENT -> screenOff = false
                // Screen on without a keyguard (no lock set): there will be no USER_PRESENT.
                Intent.ACTION_SCREEN_ON -> if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) screenOff = false
            }
            on(if (intent.action == Intent.ACTION_SCREEN_OFF) Event.Collapse else Event.Tick)
        }
    }

    private val recordingCallback = java.util.function.Consumer<Int> { state ->
        handler.post { recorded = state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE; render() }
    }

    private fun watchRecording() {
        if (Build.VERSION.SDK_INT < 35) return
        val state = runCatching { wm.addScreenRecordingCallback(mainExecutor, recordingCallback) }.getOrNull()
        recorded = state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT).forEach { addAction(it) }
        }
        filter.addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        registerReceiver(screenReceiver, filter, RECEIVER_EXPORTED)
    }

    private fun updateFlash() {
        if (torch.on && prefs.flash) post(Live("flash", Kind.STATUS, packageName, AppCompatResources.getDrawable(this, R.drawable.ic_flash), "Flashlight on", badge = "On"))
        else on(Event.Removed("flash"))
    }
    // endregion

    companion object {
        // Cleared in onDestroy; the service is the island and lives as long as it is enabled.
        @SuppressLint("StaticFieldLeak")
        var instance: IslandService? = null
        /** Android refused the window of the service now connected. */
        var windowFailed = false
    }
}

