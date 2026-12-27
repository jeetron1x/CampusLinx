package com.campuslinx.unofficial.coop

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * QR text format shared by the friend code and the party invite:
 *   campuslinx:friend:ABCD2345    (my friend code)
 *   campuslinx:party:WXYZ2345     (a party invite, valid 10 minutes)
 *
 * The QR only carries what is printed next to it; the actual lookup always goes through
 * Firestore rules (codes / invites can only be read one exact code at a time).
 */
object CoopQr {
    const val FRIEND_PREFIX = "campuslinx:friend:"
    const val INVITE_PREFIX = "campuslinx:party:"

    fun friendText(code: String): String = FRIEND_PREFIX + code

    fun inviteText(code: String): String = INVITE_PREFIX + code

    /**
     * Scanned text -> friend code. Accepts "campuslinx:friend:CODE" or a plain 8-char code
     * (spaces and dashes are ignored). Returns null for anything else, including a party
     * invite QR and arbitrary text such as a web link.
     */
    fun parseFriend(text: String): String? {
        val t = text.trim()
        if (t.startsWith(INVITE_PREFIX, ignoreCase = true)) return null
        val raw = if (t.startsWith(FRIEND_PREFIX, ignoreCase = true)) t.substring(FRIEND_PREFIX.length) else t
        return strictCode(raw)
    }

    /** Scanned text -> party invite code. Only accepts "campuslinx:party:CODE". */
    fun parseInvite(text: String): String? {
        val t = text.trim()
        if (!t.startsWith(INVITE_PREFIX, ignoreCase = true)) return null
        return strictCode(t.substring(INVITE_PREFIX.length))
    }

    /** Exactly 8 letters/digits (after dropping spaces and dashes) from the code alphabet. */
    private fun strictCode(raw: String): String? {
        val cleaned = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return if (cleaned.length == CoopMath.CODE_LENGTH && CoopMath.isCode(cleaned)) cleaned else null
    }

    /**
     * Draws [text] as a QR code (black on white, quiet zone of 1 module) as an ImageBitmap of
     * [sizePx] x [sizePx]. Returns null if encoding fails for any reason.
     */
    fun bitmap(text: String, sizePx: Int = 512): ImageBitmap? {
        if (text.isEmpty() || sizePx <= 0) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    pixels[row + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }.getOrNull()
    }
}
