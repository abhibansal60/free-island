package dev.abhibansal.freeisland

import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

/**
 * The setup screen against the real services: Android drops the notification listener while access stays granted,
 * then binds it again, while the screen is visible and on a fresh open. Needs both services on and access granted
 * (`am instrument -e readiness 1`, after tools/smoke.sh has turned them on).
 */
internal fun runReadinessChecks(instrumentation: Instrumentation) {
    val context = instrumentation.targetContext
    fun waitFor(what: String, seconds: Int = 30, done: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + seconds * 1000L
        while (!done()) {
            check(SystemClock.uptimeMillis() < end) { "timed out waiting for $what" }
            SystemClock.sleep(100)
        }
        instrumentation.waitForIdleSync()
    }
    fun open() = instrumentation.startActivitySync(
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    fun MainActivity.pref(key: String): Preference {
        var pref: Preference? = null
        instrumentation.runOnMainSync {
            pref = (supportFragmentManager.findFragmentById(android.R.id.content) as PreferenceFragmentCompat).findPreference(key)
        }
        return pref!!
    }
    fun MainActivity.status() = pref("status").summary.toString()
    fun MainActivity.expect(state: String, prefix: String) =
        check(status().startsWith(prefix)) { "$state: status said \"${status()}\"" }

    waitFor("the island and the listener to connect") { IslandService.instance != null && IslandListener.instance != null }
    var screen = open()
    waitFor("the island's window", 10) { screen.status().startsWith("Ready") }
    instrumentation.runOnMainSync { screen.finish() }

    fun drop() {
        instrumentation.runOnMainSync { IslandListener.instance!!.requestUnbind() }
        waitFor("Android to drop the listener") { IslandListener.instance == null }
    }
    fun rebind() {
        NotificationListenerService.requestRebind(ComponentName(context, IslandListener::class.java))
        waitFor("Android to bind the listener again") { IslandListener.instance != null }
    }
    drop()
    screen = open()
    screen.expect("opened while the listener is dropped", "On. Notifications are connecting")
    check(screen.pref("perm_notif").title.toString().endsWith("✓")) { "access is still granted, so step 2 stays done" }
    check(ReadinessWatch.watching) { "a visible setup screen must be watching" }
    rebind()
    screen.expect("listener connected while visible", "Ready")
    drop()
    screen.expect("listener dropped while visible", "On. Notifications are connecting")
    // Tapping step 2 asks Android for the listener back; it must not send the user to grant access again.
    val step2 = screen.pref("perm_notif")
    instrumentation.runOnMainSync { step2.onPreferenceClickListener!!.onPreferenceClick(step2) }
    waitFor("step 2 to bind the listener again") { IslandListener.instance != null }
    screen.expect("listener back while visible", "Ready")

    instrumentation.runOnMainSync { screen.finish() }
    waitFor("the setup screen to stop watching", 10) { !ReadinessWatch.watching }
}

/** Live notification preferences must remove and restore an already admitted fallback without a source update. */
internal fun runLivePreferenceChecks(instrumentation: Instrumentation) {
    val context = instrumentation.targetContext
    val sp = Prefs(context).sp
    val oldNotifs = sp.getBoolean("f_notifs", true)
    val oldBlocked = sp.getStringSet(Prefs.APPS_BLOCK, emptySet())!!.toSet()
    val poster = "dev.abhibansal.poster"
    val field = IslandService::class.java.getDeclaredField("island").apply { isAccessible = true }
    fun showsDelivery(): Boolean {
        var shown = false
        instrumentation.runOnMainSync {
            val state = (field.get(IslandService.instance!!) as Island).state()
            shown = state.live?.pkg == poster && state.live?.badge.toString() == "8 min"
        }
        return shown
    }
    fun expect(shown: Boolean) {
        val end = SystemClock.uptimeMillis() + 10_000
        while (showsDelivery() != shown) {
            check(SystemClock.uptimeMillis() < end) { "live preference: expected delivery shown=$shown" }
            SystemClock.sleep(100)
        }
    }
    fun post(kind: String) = context.startActivity(Intent().setClassName(poster, "$poster.Post")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("kind", kind))
    try {
        instrumentation.runOnMainSync {
            sp.edit().putBoolean("f_notifs", true).putStringSet(Prefs.APPS_BLOCK, oldBlocked - poster).commit()
        }
        post("live_plain")
        expect(true)
        instrumentation.runOnMainSync { sp.edit().putBoolean("f_notifs", false).commit() }
        expect(false)
        instrumentation.runOnMainSync { sp.edit().putBoolean("f_notifs", true).commit() }
        expect(true)
        instrumentation.runOnMainSync { sp.edit().putStringSet(Prefs.APPS_BLOCK, oldBlocked + poster).commit() }
        expect(false)
        instrumentation.runOnMainSync { sp.edit().putStringSet(Prefs.APPS_BLOCK, oldBlocked - poster).commit() }
        expect(true)
    } finally {
        post("cancel")
        instrumentation.runOnMainSync {
            sp.edit().putBoolean("f_notifs", oldNotifs).putStringSet(Prefs.APPS_BLOCK, oldBlocked).commit()
        }
    }
}
