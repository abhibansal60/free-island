package dev.abhibansal.freeisland

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * A notification can outlive its PendingIntents: the app cancels them, or is updated, while the card is still up.
 * Android then refuses the send, and the island must hear that instead of treating the action as done.
 */
internal fun runDispatchChecks(context: Context) {
    fun pi(code: Int) = PendingIntent.getBroadcast(context, code,
        Intent("dev.abhibansal.freeisland.test.DISPATCH").setPackage(context.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    check(dispatch(context, pi(1))) { "a live action was reported as not sent" }
    check(dispatch(context, pi(1), Intent().putExtra("reply", "ok"))) { "a live reply was reported as not sent" }
    val dead = pi(2).also { it.cancel() }
    check(!dispatch(context, dead)) { "a cancelled action was reported as sent" }
    check(!dispatch(context, dead, Intent().putExtra("reply", "lost"))) { "a cancelled reply was reported as sent" }
}
