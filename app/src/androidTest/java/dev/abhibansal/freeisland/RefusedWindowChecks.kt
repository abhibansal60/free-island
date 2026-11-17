package dev.abhibansal.freeisland

import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/**
 * An island whose window Android refused must survive a settings change. The service here was never bound, so it has
 * no window token and WindowManager refuses its overlay, as it does when the service is switched off and on fast.
 */
internal fun runRefusedWindowChecks(instrumentation: Instrumentation) {
    val context = instrumentation.targetContext
    val sp = PreferenceManager.getDefaultSharedPreferences(context)
    var failure: Throwable? = null
    instrumentation.runOnMainSync {
        val bound = IslandService.instance
        val boundFailed = IslandService.windowFailed
        val had = sp.contains("f_media")
        val media = sp.getBoolean("f_media", true)
        val service = IslandService()
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }.invoke(service, context)
        failure = runCatching {
            IslandService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
            check(IslandService.windowFailed) { "Android was expected to refuse an overlay that has no service token" }
            // commit() on the main thread tells listeners before it returns, so a listener's crash lands here.
            sp.edit(commit = true) { putBoolean("f_media", !media) }
        }.exceptionOrNull()
        service.onDestroy()
        sp.edit(commit = true) { if (had) putBoolean("f_media", media) else remove("f_media") }
        IslandService.instance = bound
        IslandService.windowFailed = boundFailed
    }
    failure?.let { throw IllegalStateException("a settings change reached an island whose window was refused", it) }
}
