package dev.abhibansal.freeisland

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

internal fun runUpiQrCheck(context: Context) {
    val payload = "upi://pay?pa=freeisland.demo@example&pn=Free%20Island%20Demo&cu=INR"
    val qr = checkNotNull(UpiQr.parse(payload))
    val file = File.createTempFile("upi-demo", ".png", context.cacheDir)
    val code = qr.bitmap()
    try {
        file.outputStream().use { check(code.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val decoded = UpiQr.fromImage(context, Uri.fromFile(file))
        check(decoded?.payload == payload) { "receive code changed on scan" }
        check(decoded?.payee == qr.payee) { "wrong receive ID on scan" }
        check(code.getPixel(0, 0) == android.graphics.Color.WHITE) { "QR needs a white border" }
    } finally {
        code.recycle()
        file.delete()
    }
}
