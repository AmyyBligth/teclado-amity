// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import helium314.keyboard.latin.utils.prefs
import java.io.File

/** Fills the keyboard without stretching the picture, and darkens it so the letters stay readable. */
class CroppedBackground(private val bitmap: Bitmap, private val darken: Float, private val position: Float) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        canvas.drawBitmap(bitmap, crop(bitmap.width, bitmap.height, bounds.width(), bounds.height(), position), bounds, paint)
        canvas.drawColor(Color.argb((darken * 255).toInt(), 0, 0, 0))
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        const val PREF_DARKEN = "resposta_background_darken"
        const val DEFAULT_DARKEN = 0.45f
        const val PREF_POSITION = "resposta_background_position"
        const val DEFAULT_POSITION = 0.5f

        fun crop(imageW: Int, imageH: Int, viewW: Int, viewH: Int, position: Float): Rect {
            val scale = maxOf(viewW.toFloat() / imageW, viewH.toFloat() / imageH)
            val w = (viewW / scale).toInt().coerceIn(1, imageW)
            val h = (viewH / scale).toInt().coerceIn(1, imageH)
            val left = (imageW - w) / 2
            val top = ((imageH - h) * position).toInt()
            return Rect(left, top, left + w, top + h)
        }

        @JvmStatic
        fun load(context: Context, file: File): Drawable? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, options)
            if (options.outWidth <= 0) return null
            options.inJustDecodeBounds = false
            // a full camera photo would take 50 MB in the keyboard process
            val screen = context.resources.displayMetrics.widthPixels
            options.inSampleSize = Integer.highestOneBit((options.outWidth / screen).coerceAtLeast(1))
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            val prefs = context.prefs()
            return CroppedBackground(bitmap, prefs.getFloat(PREF_DARKEN, DEFAULT_DARKEN), prefs.getFloat(PREF_POSITION, DEFAULT_POSITION))
        }
    }
}
