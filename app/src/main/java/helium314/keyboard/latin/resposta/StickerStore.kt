// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import helium314.keyboard.latin.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class StickerProvider : FileProvider()

/** GIFs and stickers the user added from the phone. */
object StickerStore {
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val STICKER_SIZE = 512
    private const val STICKER_MAX_BYTES = 100 * 1024 // WhatsApp limit for a static sticker
    const val MIME_STICKER = "image/webp.wasticker"

    private fun dir(context: Context) = File(context.filesDir, "figurinhas").apply { mkdirs() }

    fun all(context: Context): List<File> =
        dir(context).listFiles { f -> f.extension == "gif" || f.extension == "webp" }.orEmpty().sortedByDescending { it.name }

    fun remove(file: File) = file.delete()

    /** @return false if the file is not a usable image */
    fun add(context: Context, uri: Uri): Boolean {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_BYTES) }
        } catch (_: Exception) { null } ?: return false
        val (extension, content) = when {
            isGif(bytes) -> "gif" to bytes
            isAnimatedWebp(bytes) -> "webp" to bytes
            else -> "webp" to (toSticker(bytes) ?: return false)
        }
        val target = generateSequence(System.currentTimeMillis()) { it + 1 }
            .map { File(dir(context), "$it.$extension") }.first { !it.exists() }
        target.writeBytes(content)
        return true
    }

    private fun InputStream.readAtMost(max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > max) return null
            out.write(buffer, 0, n)
        }
    }

    fun isGif(b: ByteArray) = b.size > 6 && String(b, 0, 4, Charsets.US_ASCII) == "GIF8"

    fun isAnimatedWebp(b: ByteArray) = b.size > 30
            && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" && String(b, 8, 8, Charsets.US_ASCII) == "WEBPVP8X"
            && b[20].toInt() and 0x02 != 0

    /** fits the image in the transparent 512x512 square that sticker apps expect */
    private fun toSticker(bytes: ByteArray): ByteArray? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((maxOf(options.outWidth, options.outHeight) / STICKER_SIZE).coerceAtLeast(1))
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val scale = STICKER_SIZE.toFloat() / maxOf(source.width, source.height)
        val w = source.width * scale
        val h = source.height * scale
        val left = (STICKER_SIZE - w) / 2
        val top = (STICKER_SIZE - h) / 2
        val square = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
        Canvas(square).drawBitmap(source, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var result = ByteArray(0)
        for (quality in intArrayOf(90, 75, 60, 40, 20)) {
            result = ByteArrayOutputStream().also { square.compress(format, quality, it) }.toByteArray()
            if (result.size <= STICKER_MAX_BYTES) break
        }
        return result
    }

    /** the type to announce, or null if the app accepts none */
    fun mimeFor(extension: String, accepted: Array<String>): String? {
        val candidates = if (extension == "gif") listOf("image/gif") else listOf(MIME_STICKER, "image/webp")
        return candidates.firstOrNull { type -> accepted.any { it == type } }
            ?: candidates.last().takeIf { type -> accepted.any { ClipDescription.compareMimeTypes(type, it) } }
    }

    fun send(context: Context, file: File, connection: InputConnection?, editorInfo: EditorInfo?): Boolean {
        if (connection == null || editorInfo == null) return false
        val mime = mimeFor(file.extension, EditorInfoCompat.getContentMimeTypes(editorInfo)) ?: return false
        val uri = FileProvider.getUriForFile(context, context.getString(R.string.sticker_provider_authority), file)
        val content = InputContentInfoCompat(uri, ClipDescription(context.getString(R.string.stickers), arrayOf(mime)), null)
        return InputConnectionCompat.commitContent(connection, editorInfo, content,
            InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
    }
}
