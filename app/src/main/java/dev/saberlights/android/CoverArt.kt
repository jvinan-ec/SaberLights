package dev.saberlights.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import dev.saberlights.core.map.Rgb
import java.io.ByteArrayOutputStream

/** Portada 512x512 con los colores del mapa y el título de la canción. */
object CoverArt {

    fun render(title: String, artist: String, left: Rgb, right: Rgb): ByteArray {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val l = left.argb()
        val r = right.argb()

        c.drawColor(Color.rgb(8, 9, 16))
        // Dos resplandores, uno de cada color
        c.drawCircle(120f, 120f, 380f, Paint().apply {
            shader = RadialGradient(120f, 120f, 380f, withAlpha(l, 170), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        })
        c.drawCircle(400f, 400f, 380f, Paint().apply {
            shader = RadialGradient(400f, 400f, 380f, withAlpha(r, 170), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        })
        // Dos "sables" cruzados
        val saber = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 14f; strokeCap = Paint.Cap.ROUND }
        saber.shader = LinearGradient(60f, 452f, 452f, 60f, l, Color.WHITE, Shader.TileMode.CLAMP)
        c.drawLine(70f, 442f, 300f, 212f, saber)
        saber.shader = LinearGradient(452f, 452f, 60f, 60f, r, Color.WHITE, Shader.TileMode.CLAMP)
        c.drawLine(442f, 442f, 212f, 212f, saber)

        // Título y artista
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(12f, 0f, 0f, Color.BLACK)
        }
        val layout = StaticLayout.Builder.obtain(title.ifBlank { "Sin título" }, 0, title.ifBlank { "Sin título" }.length, titlePaint, size - 64)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(3)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        c.save()
        c.translate(32f, 40f)
        layout.draw(c)
        c.restore()
        if (artist.isNotBlank()) {
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 255, 255, 255)
                textSize = 32f
                setShadowLayer(10f, 0f, 0f, Color.BLACK)
            }
            c.drawText(
                android.text.TextUtils.ellipsize(artist, artistPaint, (size - 64).toFloat(), android.text.TextUtils.TruncateAt.END).toString(),
                32f, 40f + layout.height + 44f, artistPaint,
            )
        }

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun Rgb.argb() = Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    private fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
}
