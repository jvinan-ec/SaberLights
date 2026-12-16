package dev.saberlights.core.map

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Color RGB con canales de 0 a 1 (el rango que usa Beat Saber). */
data class Rgb(val r: Float, val g: Float, val b: Float) {

    val hex: String get() = "#%02X%02X%02X".format(to255(r), to255(g), to255(b))

    /** Mezcla con blanco: 0 = igual, 1 = blanco. */
    fun lighter(amount: Float) = Rgb(r + (1 - r) * amount, g + (1 - g) * amount, b + (1 - b) * amount)

    /** Tono (0-360), saturación y brillo (0-1). */
    fun toHsv(): FloatArray {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0) it + 360f else it }
        val s = if (mx == 0f) 0f else d / mx
        return floatArrayOf(h, s, mx)
    }

    companion object {
        private fun to255(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()

        fun fromHex(hex: String): Rgb? {
            val h = hex.trim().removePrefix("#")
            if (h.length != 6) return null
            val v = h.toLongOrNull(16) ?: return null
            return Rgb(((v shr 16) and 0xFF) / 255f, ((v shr 8) and 0xFF) / 255f, (v and 0xFF) / 255f)
        }

        fun fromHsv(h: Float, s: Float, v: Float): Rgb {
            val hh = ((h % 360f) + 360f) % 360f
            val c = v * s
            val x = c * (1 - abs((hh / 60f) % 2f - 1))
            val m = v - c
            val (r, g, b) = when {
                hh < 60 -> Triple(c, x, 0f)
                hh < 120 -> Triple(x, c, 0f)
                hh < 180 -> Triple(0f, c, x)
                hh < 240 -> Triple(0f, x, c)
                hh < 300 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            return Rgb(r + m, g + m, b + m)
        }
    }
}

/** Qué color se edita en la app. */
enum class ColorSlot(val label: String) {
    SABER_LEFT("Sable izquierdo"),
    SABER_RIGHT("Sable derecho"),
    LIGHT_LEFT("Luces A"),
    LIGHT_RIGHT("Luces B"),
    OBSTACLES("Paredes"),
}

/**
 * Colores de un mapa. Las luces "rojas" del show usan [lightLeft] y las "azules" [lightRight].
 * Durante el boost el juego cambia a [boostLeft] / [boostRight].
 */
data class MapColors(
    val saberLeft: Rgb,
    val saberRight: Rgb,
    val lightLeft: Rgb,
    val lightRight: Rgb,
    val obstacles: Rgb,
    val boostLeft: Rgb = lightLeft.lighter(0.35f),
    val boostRight: Rgb = lightRight.lighter(0.35f),
) {
    operator fun get(slot: ColorSlot): Rgb = when (slot) {
        ColorSlot.SABER_LEFT -> saberLeft
        ColorSlot.SABER_RIGHT -> saberRight
        ColorSlot.LIGHT_LEFT -> lightLeft
        ColorSlot.LIGHT_RIGHT -> lightRight
        ColorSlot.OBSTACLES -> obstacles
    }

    /** Cambia un color. Si es de luces, el color de boost se recalcula a partir de él. */
    fun with(slot: ColorSlot, c: Rgb): MapColors = when (slot) {
        ColorSlot.SABER_LEFT -> copy(saberLeft = c)
        ColorSlot.SABER_RIGHT -> copy(saberRight = c)
        ColorSlot.LIGHT_LEFT -> copy(lightLeft = c, boostLeft = c.lighter(0.35f))
        ColorSlot.LIGHT_RIGHT -> copy(lightRight = c, boostRight = c.lighter(0.35f))
        ColorSlot.OBSTACLES -> copy(obstacles = c)
    }

    /** Texto compacto para guardar la elección en el móvil. */
    fun serialize(): String = listOf(saberLeft, saberRight, lightLeft, lightRight, obstacles, boostLeft, boostRight)
        .joinToString(",") { it.hex }

    companion object {
        fun deserialize(s: String?): MapColors? {
            val parts = s?.split(",")?.map { Rgb.fromHex(it) ?: return null } ?: return null
            if (parts.size != 7) return null
            return MapColors(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5], parts[6])
        }

        private fun h(s: String) = Rgb.fromHex(s)!!

        /** Paletas predefinidas. */
        val PRESETS: List<Pair<String, MapColors>> = listOf(
            "Clásico" to MapColors(h("#C81414"), h("#288ED2"), h("#C81414"), h("#288ED2"), h("#FF3030")),
            "Neón" to MapColors(h("#FF00D4"), h("#00F0FF"), h("#FF00D4"), h("#00F0FF"), h("#B000FF")),
            "Synthwave" to MapColors(h("#FF2A6D"), h("#05D9E8"), h("#D300C5"), h("#01A9F4"), h("#FF8A00")),
            "Fuego" to MapColors(h("#FF3B00"), h("#FFC400"), h("#FF2200"), h("#FF8800"), h("#FF5500")),
            "Hielo" to MapColors(h("#7FDBFF"), h("#FFFFFF"), h("#3D9BFF"), h("#B8F3FF"), h("#6FC3FF")),
            "Matrix" to MapColors(h("#00FF41"), h("#B6FF00"), h("#00C832"), h("#7DFF6A"), h("#00FF41")),
            "Atardecer" to MapColors(h("#FF6B35"), h("#9B5DE5"), h("#FF4D6D"), h("#7B2FF7"), h("#FFB347")),
            "Oro y plata" to MapColors(h("#FFC83D"), h("#D9E2EC"), h("#FFB000"), h("#C0CCDA"), h("#FFD86B")),
        )

        val DEFAULT: MapColors get() = PRESETS.first().second
    }
}
