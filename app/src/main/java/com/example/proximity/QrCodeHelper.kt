package com.example.proximity

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.data.model.normalizeUsernameInput
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.security.SecureRandom

data class ParsedTransferQr(
    val username: String,
    val amount: Long?,
    val code: String?,
)

object QrCodeHelper {
    private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generateProximityCode(): String = buildString(6) {
        repeat(6) {
            append(CODE_CHARS[random.nextInt(CODE_CHARS.length)])
        }
    }

    fun buildPayPayload(username: String, amount: Long = 0L, code: String = ""): String {
        val builder = Uri.Builder()
            .scheme("elabtransfer")
            .authority("pay")
            .appendQueryParameter("u", normalizeUsernameInput(username))
        if (amount > 0L) builder.appendQueryParameter("a", amount.toString())
        if (code.isNotBlank()) builder.appendQueryParameter("c", code.trim().uppercase())
        return builder.build().toString()
    }

    fun parsePayPayload(raw: String): ParsedTransferQr? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // Direct 6-char proximity code
        if (trimmed.matches(Regex("^[A-Za-z0-9]{6}$"))) {
            return ParsedTransferQr(username = "", amount = null, code = trimmed.uppercase())
        }

        // Deep-link URI format: elabtransfer://pay?u=username&a=100&c=AB12CD
        if (trimmed.startsWith("elabtransfer://", ignoreCase = true)) {
            val uri = Uri.parse(trimmed)
            val user = normalizeUsernameInput(uri.getQueryParameter("u").orEmpty())
            val amount = uri.getQueryParameter("a")?.toLongOrNull()?.takeIf { it > 0L }
            val code = uri.getQueryParameter("c")?.trim()?.uppercase()?.takeIf { it.length == 6 }
            if (user.isNotBlank() || code != null) {
                return ParsedTransferQr(username = user, amount = amount, code = code)
            }
        }

        // Fallback: plain username (@username or username)
        val normalized = normalizeUsernameInput(trimmed)
        if (normalized.matches(Regex("^[a-z0-9_]{3,20}$"))) {
            return ParsedTransferQr(username = normalized, amount = null, code = null)
        }
        return null
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank() || sizePx <= 0) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            val darkColor = Color.parseColor("#064E3B")
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (bitMatrix[x, y]) darkColor else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (_: Exception) {
            null
        }
    }
}
