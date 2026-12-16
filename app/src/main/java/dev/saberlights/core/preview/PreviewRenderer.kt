package dev.saberlights.core.preview

import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.Rgb
import dev.saberlights.core.mapping.Cut
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Imagen en memoria: píxeles ARGB fila a fila. */
class PreviewImage(val width: Int, val height: Int, val pixels: IntArray)

/**
 * Dibuja una dificultad como una imagen: la canción partida en líneas de varios compases.
 * Cada línea tiene arriba una franja con las luces y debajo 4 carriles, uno por columna de la
 * rejilla (los dos de la mano izquierda arriba). La altura de cada nota dentro de su carril
 * indica la fila (arriba, medio, abajo) y la raya blanca, la dirección del corte.
 *
 * Es Kotlin puro: la app solo convierte los píxeles en un Bitmap.
 */
object PreviewRenderer {

    // Medidas en dp (se multiplican por la densidad)
    private const val GUTTER = 24f
    private const val PAD_RIGHT = 6f
    private const val PAD_TOP = 6f
    private const val STRIP = 5f
    private const val STRIP_GAP = 3f
    private const val LANE = 15f
    private const val LINE_GAP = 12f
    private const val BEAT_TARGET = 10f
    private const val NOTE = 6f
    private const val ROW_OFFSET = 4.5f

    private val BG = argb(0x12, 0x14, 0x19)
    /** Carriles: claro/oscuro alternos para distinguir las 4 columnas. */
    private val LANES = intArrayOf(argb(0x1E, 0x21, 0x2A), argb(0x18, 0x1B, 0x22), argb(0x1E, 0x21, 0x2A), argb(0x18, 0x1B, 0x22))
    private val HAND_SPLIT = argb(0x33, 0x39, 0x46)
    private val BEAT_LINE = argb(0x23, 0x27, 0x30)
    private val BAR_LINE = argb(0x36, 0x3C, 0x48)
    private val PHRASE_LINE = argb(0x52, 0x5A, 0x6B)
    private val STRIP_OFF = argb(0x1F, 0x22, 0x2A)
    private val LABEL = argb(0x8A, 0x91, 0xA0)
    private val WHITE = argb(0xFF, 0xFF, 0xFF)
    private val BOMB_FILL = argb(0x2E, 0x31, 0x38)
    private val BOMB_RING = argb(0xA8, 0xAE, 0xBA)

    /** Cuántos compases caben por línea con ese ancho (en dp). */
    fun barsPerLine(widthDp: Float): Int {
        val bars = floor((widthDp - GUTTER - PAD_RIGHT) / (4 * BEAT_TARGET)).toInt().coerceIn(4, 32)
        return if (bars >= 8) bars / 4 * 4 else bars
    }

    /** Alto de la imagen (px) para esa vista previa y ancho. */
    fun heightFor(p: MapPreview, widthPx: Int, density: Float): Int {
        val beatsPerLine = barsPerLine(widthPx / density) * 4
        val lines = ceil(p.totalBeats / beatsPerLine).toInt().coerceAtLeast(1)
        return ((PAD_TOP + lines * lineHeight()) * density).roundToInt()
    }

    private fun lineHeight() = STRIP + STRIP_GAP + 4 * LANE + LINE_GAP

    fun render(p: MapPreview, colors: MapColors, widthPx: Int, density: Float): PreviewImage {
        val s = density
        val beatsPerLine = barsPerLine(widthPx / s) * 4
        val lines = ceil(p.totalBeats / beatsPerLine).toInt().coerceAtLeast(1)
        val height = heightFor(p, widthPx, s)
        val c = Canvas(widthPx, height)
        c.fillRect(0f, 0f, widthPx.toFloat(), height.toFloat(), BG, 1f)

        val left = GUTTER * s
        val beatPx = (widthPx - left - PAD_RIGHT * s) / beatsPerLine
        val noteColor = intArrayOf(colors.saberLeft.argb(), colors.saberRight.argb())
        val lightLeft = colors.lightLeft
        val lightRight = colors.lightRight
        val wallColor = colors.obstacles.argb()

        fun lineOf(beat: Double) = floor(beat / beatsPerLine + 1e-9).toInt().coerceIn(0, lines - 1)
        fun lineTop(line: Int) = (PAD_TOP + line * lineHeight()) * s
        fun lanesTop(line: Int) = lineTop(line) + (STRIP + STRIP_GAP) * s
        fun xOf(beat: Double, line: Int) = (left + (beat - line * beatsPerLine) * beatPx).toFloat()
        // Carril 0 = columna 0 (arriba). Dentro del carril, fila 2 arriba y fila 0 abajo.
        fun yOf(line: Int, col: Int, row: Int) =
            lanesTop(line) + (col * LANE + LANE / 2 + (1 - row) * ROW_OFFSET) * s

        // ---- Fondo de cada línea: carriles, beats, compases y número de compás ----
        for (line in 0 until lines) {
            val start = line * beatsPerLine
            val beats = min(beatsPerLine.toDouble(), p.totalBeats - start)
            if (beats <= 0) break
            val x0 = left
            val x1 = xOf(start + beats, line)
            val top = lanesTop(line)
            for (col in 0..3) {
                c.fillRect(x0, top + col * LANE * s, x1, top + (col + 1) * LANE * s, LANES[col], 1f)
            }
            c.fillRect(x0, top + 2 * LANE * s - 0.5f * s, x1, top + 2 * LANE * s + 0.5f * s, HAND_SPLIT, 1f)
            var b = 0
            while (b <= beats + 1e-6) {
                val beat = start + b
                val color = when {
                    beat % 16 == 0 -> PHRASE_LINE
                    beat % 4 == 0 -> BAR_LINE
                    else -> BEAT_LINE
                }
                val x = xOf(beat.toDouble(), line)
                c.fillRect(x - 0.5f * s, top, x + 0.5f * s, top + 4 * LANE * s, color, 1f)
                b++
            }
            // Franja de luces (apagada si el mapa no tiene)
            c.fillRect(x0, lineTop(line), x1, lineTop(line) + STRIP * s, STRIP_OFF, 1f)
            c.digits((start / 4 + 1).toString(), 3f * s, top + 1.5f * s, max(1, (s * 1.1f).roundToInt()), LABEL)
        }

        // ---- Luces ----
        for (ls in p.lights) {
            if (ls.beat >= p.totalBeats) break
            if (ls.level <= 0.01f) continue
            val line = lineOf(ls.beat)
            val mix = mixRgb(lightRight, lightLeft, ls.red)
            val base = if (ls.boost) mix.lighter(0.25f) else mix
            val k = 0.2f + 0.8f * ls.level
            val x0 = xOf(ls.beat, line)
            val x1 = min(xOf(ls.beat + MapPreviewReader.STEP, line), xOf(((line + 1) * beatsPerLine).toDouble(), line))
            c.fillRect(x0, lineTop(line), x1, lineTop(line) + STRIP * s, Rgb(base.r * k, base.g * k, base.b * k).argb(), 1f)
        }

        // ---- Paredes (pueden cruzar de línea) ----
        for (w in p.walls) {
            var a = w.beat
            while (a < w.endBeat - 1e-6 && a < p.totalBeats) {
                val line = lineOf(a)
                val lineEnd = ((line + 1) * beatsPerLine).toDouble()
                val b = min(w.endBeat, lineEnd)
                val x0 = xOf(a, line)
                val x1 = max(xOf(b, line), x0 + 1.5f * s)
                val y0 = lanesTop(line) + w.x * LANE * s
                val y1 = lanesTop(line) + (w.x + w.width) * LANE * s
                c.fillRect(x0, y0, x1, y1, wallColor, 0.33f)
                c.fillRect(x0, y0, x1, y0 + 1f * s, wallColor, 0.8f)
                c.fillRect(x0, y1 - 1f * s, x1, y1, wallColor, 0.8f)
                if (w.isCrouch) {
                    // Agacharse: rayado horizontal
                    var y = y0 + 3f * s
                    while (y < y1 - 1f * s) { c.fillRect(x0, y, x1, y + 0.8f * s, wallColor, 0.55f); y += 3f * s }
                }
                a = b
            }
        }

        // ---- Arcos ----
        for (arc in p.arcs) {
            val col = noteColor[arc.color.coerceIn(0, 1)]
            val light = blendInt(col, WHITE, 0.35f)
            val lh = lineOf(arc.beat)
            val lt = lineOf(arc.tailBeat)
            val hx = xOf(arc.beat, lh)
            val hy = yOf(lh, arc.x, arc.y)
            val tx = xOf(arc.tailBeat, lt)
            val ty = yOf(lt, arc.tailX, arc.tailY)
            if (lh == lt) {
                val cx = (hx + tx) / 2
                val cy = min(hy, ty) - 7f * s
                var px = hx
                var py = hy
                for (i in 1..24) {
                    val t = i / 24f
                    val qx = (1 - t) * (1 - t) * hx + 2 * (1 - t) * t * cx + t * t * tx
                    val qy = (1 - t) * (1 - t) * hy + 2 * (1 - t) * t * cy + t * t * ty
                    c.line(px, py, qx, qy, 1.4f * s, light, 0.85f)
                    px = qx; py = qy
                }
            } else {
                c.line(hx, hy, xOf(((lh + 1) * beatsPerLine).toDouble(), lh), hy, 1.4f * s, light, 0.85f)
                c.line(xOf((lt * beatsPerLine).toDouble(), lt), ty, tx, ty, 1.4f * s, light, 0.85f)
            }
        }

        // ---- Cadenas: los eslabones ----
        for (ch in p.chains) {
            val col = blendInt(noteColor[ch.color.coerceIn(0, 1)], WHITE, 0.2f)
            for (l in ch.links()) {
                val line = lineOf(l.beat)
                c.fillCircle(xOf(l.beat, line), yOf(line, l.x, l.y), 1.9f * s, col, 1f)
            }
            val line = lineOf(ch.beat)
            if (lineOf(ch.tailBeat) == line) {
                c.line(xOf(ch.beat, line), yOf(line, ch.x, ch.y), xOf(ch.tailBeat, line), yOf(line, ch.tailX, ch.tailY), 1f * s, col, 0.6f)
            }
        }

        // ---- Notas ----
        val half = NOTE / 2 * s
        for (n in p.notes) {
            if (n.beat > p.totalBeats) continue
            val line = lineOf(n.beat)
            val x = xOf(n.beat, line)
            val y = yOf(line, n.x, n.y)
            c.fillRect(x - half, y - half, x + half, y + half, noteColor[n.color.coerceIn(0, 1)], 1f)
            if (n.dir in 0..7) {
                val dx = Cut.dx(n.dir).toFloat()
                val dy = -Cut.dy(n.dir).toFloat()
                val len = sqrt(dx * dx + dy * dy)
                val ux = dx / len
                val uy = dy / len
                // Punta de flecha hacia donde va el corte
                val tipX = x + ux * 2.1f * s
                val tipY = y + uy * 2.1f * s
                val backX = tipX - ux * 2.4f * s
                val backY = tipY - uy * 2.4f * s
                val px = -uy * 1.9f * s
                val py = ux * 1.9f * s
                c.line(backX + px, backY + py, tipX, tipY, 1.2f * s, WHITE, 1f)
                c.line(backX - px, backY - py, tipX, tipY, 1.2f * s, WHITE, 1f)
            } else {
                c.fillCircle(x, y, 1.3f * s, WHITE, 1f)
            }
        }

        // ---- Bombas ----
        for (b in p.bombs) {
            if (b.beat > p.totalBeats) continue
            val line = lineOf(b.beat)
            val x = xOf(b.beat, line)
            val y = yOf(line, b.x, b.y)
            c.fillCircle(x, y, 3.3f * s, BOMB_RING, 1f)
            c.fillCircle(x, y, 2.3f * s, BOMB_FILL, 1f)
        }

        return PreviewImage(widthPx, height, c.px)
    }

    // ---------------- Colores ----------------

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun Rgb.argb(): Int = argb(
        (r.coerceIn(0f, 1f) * 255).roundToInt(), (g.coerceIn(0f, 1f) * 255).roundToInt(), (b.coerceIn(0f, 1f) * 255).roundToInt(),
    )

    private fun mixRgb(a: Rgb, b: Rgb, t: Float) = Rgb(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t)

    private fun blendInt(a: Int, b: Int, t: Float): Int {
        fun ch(v: Int, shift: Int) = (v shr shift) and 0xFF
        fun mix(shift: Int) = (ch(a, shift) + (ch(b, shift) - ch(a, shift)) * t).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    // ---------------- Lienzo ----------------

    private class Canvas(val w: Int, val h: Int) {
        val px = IntArray(w * h)

        fun blend(x: Int, y: Int, color: Int, alpha: Float) {
            if (x < 0 || y < 0 || x >= w || y >= h || alpha <= 0f) return
            val i = y * w + x
            if (alpha >= 1f) { px[i] = color or (0xFF shl 24); return }
            val d = px[i]
            fun ch(v: Int, shift: Int) = (v shr shift) and 0xFF
            fun mix(shift: Int) = (ch(d, shift) + (ch(color, shift) - ch(d, shift)) * alpha).roundToInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }

        fun fillRect(x0: Float, y0: Float, x1: Float, y1: Float, color: Int, alpha: Float) {
            val a = max(0, x0.roundToInt())
            val b = min(w, x1.roundToInt().coerceAtLeast(a + 1))
            val c = max(0, y0.roundToInt())
            val d = min(h, y1.roundToInt().coerceAtLeast(c + 1))
            for (y in c until d) for (x in a until b) blend(x, y, color, alpha)
        }

        fun fillCircle(cx: Float, cy: Float, r: Float, color: Int, alpha: Float) {
            val x0 = max(0, floor(cx - r - 1).toInt())
            val x1 = min(w - 1, ceil(cx + r + 1).toInt())
            val y0 = max(0, floor(cy - r - 1).toInt())
            val y1 = min(h - 1, ceil(cy + r + 1).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                val cov = (r + 0.5f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f)
                if (cov > 0) blend(x, y, color, alpha * cov)
            }
        }

        /** Segmento con grosor y bordes suaves. */
        fun line(ax: Float, ay: Float, bx: Float, by: Float, width: Float, color: Int, alpha: Float) {
            val r = width / 2
            val x0 = max(0, floor(min(ax, bx) - r - 1).toInt())
            val x1 = min(w - 1, ceil(max(ax, bx) + r + 1).toInt())
            val y0 = max(0, floor(min(ay, by) - r - 1).toInt())
            val y1 = min(h - 1, ceil(max(ay, by) + r + 1).toInt())
            val vx = bx - ax
            val vy = by - ay
            val len2 = vx * vx + vy * vy
            for (y in y0..y1) for (x in x0..x1) {
                val pxf = x + 0.5f - ax
                val pyf = y + 0.5f - ay
                val t = if (len2 == 0f) 0f else ((pxf * vx + pyf * vy) / len2).coerceIn(0f, 1f)
                val dx = pxf - vx * t
                val dy = pyf - vy * t
                val cov = (r + 0.5f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f)
                if (cov > 0) blend(x, y, color, alpha * cov)
            }
        }

        /** Números con una fuente de 3×5 píxeles; [k] es el tamaño de cada píxel. */
        fun digits(text: String, x: Float, y: Float, k: Int, color: Int) {
            var cx = x.roundToInt()
            val cy = y.roundToInt()
            for (ch in text) {
                val glyph = FONT[ch] ?: continue
                for (row in 0 until 5) for (col in 0 until 3) {
                    if (glyph[row][col] == '#') {
                        for (yy in 0 until k) for (xx in 0 until k) blend(cx + col * k + xx, cy + row * k + yy, color, 1f)
                    }
                }
                cx += 4 * k
            }
        }
    }

    private val FONT: Map<Char, List<String>> = mapOf(
        '0' to listOf("###", "#.#", "#.#", "#.#", "###"),
        '1' to listOf(".#.", "##.", ".#.", ".#.", "###"),
        '2' to listOf("###", "..#", "###", "#..", "###"),
        '3' to listOf("###", "..#", ".##", "..#", "###"),
        '4' to listOf("#.#", "#.#", "###", "..#", "..#"),
        '5' to listOf("###", "#..", "###", "..#", "###"),
        '6' to listOf("###", "#..", "###", "#.#", "###"),
        '7' to listOf("###", "..#", ".#.", ".#.", ".#."),
        '8' to listOf("###", "#.#", "###", "#.#", "###"),
        '9' to listOf("###", "#.#", "###", "..#", "###"),
    )
}
