package dev.abhibansal.freeisland

import android.content.Context
import android.graphics.drawable.Drawable

data class Shortcut(val pkg: String, val label: CharSequence, val icon: Drawable)

/** Skip removed or unavailable apps while preserving the user's stable package order. */
internal fun Context.loadShortcuts(packages: Set<String>): List<Shortcut> = packages.sorted().mapNotNull { pkg ->
    runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        Shortcut(pkg, packageManager.getApplicationLabel(info), packageManager.getApplicationIcon(info))
    }.getOrNull()
}
