package dev.abhibansal.freeisland

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.core.graphics.ColorUtils
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer

private const val MAX_PAYLOAD = 1024
private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
private const val MAX_IMAGE_EDGE = 2560

/** One reusable receive code. Keep the original text so its encoded fields survive display. */
internal class UpiQr private constructor(val payload: String, val payee: String, val name: String?) {
    fun bitmap(): Bitmap {
        val hints = mutableMapOf<EncodeHintType, Any>(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 4,
        )
        if (payload.any { it.code > 127 }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 640, 640, hints)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }

    companion object {
        private val payeePattern = Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}@[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")
        private val reusableFields = setOf("pa", "pn", "cu", "mc", "mode", "purpose", "orgid", "sign", "qrMedium", "aid")

        fun parse(payload: String): UpiQr? {
            if (payload.toByteArray().size !in 1..MAX_PAYLOAD) return null
            val uri = runCatching { URI(payload) }.getOrNull() ?: return null
            if (uri.scheme != "upi" || uri.rawAuthority != "pay" ||
                !uri.rawPath.isNullOrEmpty() || uri.rawFragment != null
            ) return null
            val fields = mutableMapOf<String, String>()
            for (field in uri.rawQuery?.split('&') ?: return null) {
                val equals = field.indexOf('=')
                if (equals <= 0) return null
                val key = field.substring(0, equals)
                if (key !in reusableFields || key in fields) return null
                fields[key] = URLDecoder.decode(field.substring(equals + 1), Charsets.UTF_8)
            }
            val payee = fields["pa"]?.takeIf(payeePattern::matches) ?: return null
            if (fields["cu"]?.let { it != "INR" } == true) return null
            val name = fields["pn"]?.trim()?.takeIf { it.isNotEmpty() }
            if (name != null && (name.length > 128 || name.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })) return null
            return UpiQr(payload, payee, name)
        }

        fun fromImage(context: Context, uri: Uri): UpiQr? {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_IMAGE_BYTES + 1) }
                ?: return null
            if (bytes.size !in 1..MAX_IMAGE_BYTES) return null
            val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val edge = maxOf(info.size.width, info.size.height)
                if (edge > MAX_IMAGE_EDGE) {
                    val scale = MAX_IMAGE_EDGE.toDouble() / edge
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
            return try {
                val pixels = IntArray(image.width * image.height)
                image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                if (image.hasAlpha()) for (index in pixels.indices) {
                    val pixel = pixels[index]
                    if (Color.alpha(pixel) != 255) pixels[index] = ColorUtils.compositeColors(pixel, Color.WHITE)
                }
                val source = RGBLuminanceSource(image.width, image.height, pixels)
                val result = QRCodeMultiReader().decodeMultiple(
                    BinaryBitmap(HybridBinarizer(source)),
                    mapOf(DecodeHintType.TRY_HARDER to true),
                ).singleOrNull()
                result?.text?.let(::parse)
            } catch (_: NotFoundException) {
                null
            } finally {
                image.recycle()
            }
        }
    }
}

internal class UpiQrStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "my-upi-qr"))

    fun load(): UpiQr? = runCatching {
        file.openRead().use { UpiQr.parse(it.readNBytes(MAX_PAYLOAD + 1).toString(Charsets.UTF_8)) }
    }.getOrNull()

    fun save(qr: UpiQr) {
        val output = file.startWrite()
        try {
            output.write(qr.payload.toByteArray())
            output.fd.sync()
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
        if (load()?.payload != qr.payload) throw IOException("QR write did not take effect")
    }

    fun remove() {
        file.delete()
        if (file.baseFile.exists()) throw IOException("QR removal did not take effect")
    }
}
