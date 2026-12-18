package dev.saberlights.core.map

import kotlin.math.abs

/**
 * Colores del mapa a juego con una carátula: se buscan los tonos dominantes
 * de la imagen y se convierten en una paleta visible en el juego (sables y
 * luces saturados y luminosos, aunque la carátula sea oscura o pastel).
 *
 * Lógica pura sobre píxeles ARGB ya decodificados y reducidos; la parte de
 * Android solo decodifica la imagen a miniatura y pasa los píxeles.
 */
object CoverColors {

    private const val HUE_BINS = 36 // cubos de 10 grados

    /**
     * Paleta desde los píxeles de la carátula, o null si no hay color que
     * aprovechar (imagen en blanco y negro o casi vacía).
     */
    fun fromPixels(pixels: IntArray): MapColors? {
        if (pixels.isEmpty()) return null
        val weight = DoubleArray(HUE_BINS)
        val satSum = DoubleArray(HUE_BINS)
        val valSum = DoubleArray(HUE_BINS)
        var colorful = 0
        for (p in pixels) {
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val (h, s, v) = Rgb(r, g, b).toHsv()
            // Fuera negros, blancos y grises: no dicen el color de la portada.
            if (s < 0.22f || v < 0.12f) continue
            colorful++
            val bin = ((h / 10f).toInt() % HUE_BINS + HUE_BINS) % HUE_BINS
            val w = s.toDouble() * (0.35 + 0.65 * v)
            weight[bin] += w
            satSum[bin] += s * w
            valSum[bin] += v * w
        }
        // Si casi nada tiene color, no se inventa una paleta.
        if (colorful < pixels.size / 50) return null

        // Suaviza el histograma con los vecinos para no partir un tono en dos.
        val smooth = DoubleArray(HUE_BINS) { i ->
            weight[(i + HUE_BINS - 1) % HUE_BINS] * 0.5 + weight[i] +
                weight[(i + 1) % HUE_BINS] * 0.5
        }
        val first = smooth.indices.maxByOrNull { smooth[it] } ?: return null
        if (smooth[first] <= 0.0) return null

        fun hueOf(bin: Int) = bin * 10f + 5f
        fun avgSat(bin: Int) = if (weight[bin] > 0) (satSum[bin] / weight[bin]).toFloat() else 0.8f
        fun avgVal(bin: Int) = if (weight[bin] > 0) (valSum[bin] / weight[bin]).toFloat() else 0.9f

        // Segundo tono: el más fuerte que se separe del primero al menos 40°.
        val second = smooth.indices
            .filter { hueDistance(hueOf(it), hueOf(first)) >= 40f }
            .maxByOrNull { smooth[it] }
            ?.takeIf { smooth[it] >= smooth[first] * 0.18 }

        val hueA = hueOf(first)
        // Sin segundo tono claro, el complementario mantiene el contraste
        // entre sable izquierdo y derecho que el juego necesita.
        val hueB = second?.let { hueOf(it) } ?: (hueA + 180f) % 360f
        val satA = avgSat(first).coerceIn(0.62f, 1f)
        val satB = (second?.let { avgSat(it) } ?: satA).coerceIn(0.62f, 1f)
        val valA = avgVal(first).coerceIn(0.78f, 1f)
        val valB = (second?.let { avgVal(it) } ?: valA).coerceIn(0.78f, 1f)

        val saberA = Rgb.fromHsv(hueA, satA, valA)
        val saberB = Rgb.fromHsv(hueB, satB, valB)
        // Paredes: un tercer tono si lo hay; si no, el principal más claro.
        val third = smooth.indices
            .filter {
                hueDistance(hueOf(it), hueA) >= 40f && hueDistance(hueOf(it), hueB) >= 40f
            }
            .maxByOrNull { smooth[it] }
            ?.takeIf { smooth[it] >= smooth[first] * 0.12 }
        val obstacles = third?.let {
            Rgb.fromHsv(hueOf(it), avgSat(it).coerceIn(0.55f, 1f), avgVal(it).coerceIn(0.8f, 1f))
        } ?: saberA.lighter(0.25f)

        return MapColors(
            saberLeft = saberA,
            saberRight = saberB,
            lightLeft = saberA,
            lightRight = saberB,
            obstacles = obstacles,
        )
    }

    private fun hueDistance(a: Float, b: Float): Float {
        val d = abs(a - b) % 360f
        return if (d > 180f) 360f - d else d
    }
}
