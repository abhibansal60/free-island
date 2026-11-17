package dev.abhibansal.freeisland

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Runs a notification's [pi] for the island. False when Android refuses it (the app cancelled it, or was updated or
 * removed). True means only that Android accepted it, not that the app acted on it.
 */
internal fun dispatch(context: Context, pi: PendingIntent, fill: Intent? = null): Boolean {
    val opts = ActivityOptions.makeBasic()
    // The island is a visible window, so it may start activities; opt in explicitly.
    opts.setPendingIntentBackgroundActivityStartMode(
        if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        else @Suppress("DEPRECATION") ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
    )
    return runCatching { pi.send(context, 0, fill, null, null, null, opts.toBundle()) }.isSuccess
}

/** Opens [pkg]; false when it has no launcher screen (uninstalled since) or Android refuses. */
internal fun launch(context: Context, pkg: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
    return runCatching { context.startActivity(intent) }.isSuccess
}
