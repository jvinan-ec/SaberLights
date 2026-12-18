package dev.saberlights.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.saberlights.core.map.CoverColors
import dev.saberlights.core.map.MapColors

/** Decodifica una carátula a miniatura y saca su paleta de colores. */
object CoverColorsExtractor {

    fun fromBytes(bytes: ByteArray?): MapColors? {
        if (bytes == null || bytes.isEmpty()) return null
        val bitmap = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val small = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
            val pixels = IntArray(64 * 64)
            small.getPixels(pixels, 0, 64, 0, 0, 64, 64)
            if (small !== bitmap) small.recycle()
            CoverColors.fromPixels(pixels)
        } catch (_: Exception) {
            null
        } finally {
            bitmap.recycle()
        }
    }
}
