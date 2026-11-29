package dev.abhibansal.freeisland

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri

data class Shortcut(val pkg: String, val label: CharSequence, val icon: Drawable)

/** Skip removed or unavailable apps while preserving the user's stable package order. */
internal fun Context.loadShortcuts(packages: Set<String>): List<Shortcut> = packages.sorted().mapNotNull { pkg ->
    runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        Shortcut(pkg, packageManager.getApplicationLabel(info), packageManager.getApplicationIcon(info))
    }.getOrNull()
}

/** PhonePe's own Scan any QR shortcut opens this link and honors PhonePe's app lock. */
internal fun phonePeScanIntent() = Intent(Intent.ACTION_VIEW, Uri.parse("phonepe://native?id=scanQR"))
    .setPackage("com.phonepe.app").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal fun Context.openUpiQrViewer(): Boolean =
    runCatching { startActivity(UpiQrActivity.viewer(this)) }.isSuccess
