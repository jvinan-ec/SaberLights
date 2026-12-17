package dev.saberlights.core

import kotlin.math.roundToInt

/**
 * Recorte de la música al crear un mapa: quedarse solo con el trozo que se
 * quiere jugar (quitar una intro larga, quedarse con el estribillo…).
 *
 * El recorte se aplica sobre el PCM ya decodificado en memoria; el archivo
 * original del móvil nunca se modifica. Los fundidos evitan que el trozo
 * empiece o acabe de golpe.
 */
data class TrimSpec(
    val startSec: Double,
    val endSec: Double,
    /** Fundido de entrada y salida, en segundos (0 = sin fundido). */
    val fadeSec: Double = 0.0,
) {
    val durationSec: Double get() = endSec - startSec

    /** ¿Recorta algo de verdad respecto a la canción entera? */
    fun isActive(songDurationSec: Double): Boolean =
        startSec > 0.05 || endSec < songDurationSec - 0.05 || fadeSec > 0.0
}

object Trim {

    /** Duración mínima del trozo: por debajo no da para un mapa jugable. */
    const val MIN_DURATION_SEC = 10.0

    /**
     * Valida el recorte contra la duración de la canción.
     * Devuelve el mensaje de error en español, o null si es válido.
     */
    fun validate(spec: TrimSpec, songDurationSec: Double): String? = when {
        songDurationSec <= 0.0 -> "La canción todavía no está cargada."
        spec.startSec < 0.0 || spec.endSec > songDurationSec + 0.05 ->
            "El recorte se sale de la canción."
        spec.endSec <= spec.startSec ->
            "El final del recorte tiene que ir después del inicio."
        spec.durationSec < MIN_DURATION_SEC ->
            "El trozo es demasiado corto: deja al menos ${MIN_DURATION_SEC.toInt()} segundos."
        spec.fadeSec < 0.0 || spec.fadeSec * 2 > spec.durationSec ->
            "El fundido es demasiado largo para ese trozo."
        else -> null
    }

    /** Primer frame (muestra por canal) del trozo. */
    fun startFrame(spec: TrimSpec, sampleRate: Int, totalFrames: Int): Int =
        (spec.startSec * sampleRate).roundToInt().coerceIn(0, totalFrames)

    /** Frame siguiente al último del trozo. */
    fun endFrame(spec: TrimSpec, sampleRate: Int, totalFrames: Int): Int =
        (spec.endSec * sampleRate).roundToInt().coerceIn(0, totalFrames)

    /**
     * Extrae el trozo de un PCM 16 bits entrelazado y le aplica los fundidos.
     * Devuelve un array nuevo; el original queda intacto. Se procesa frame a
     * frame sin copias intermedias, así que una canción larga no dispara la
     * memoria más allá del propio trozo.
     */
    fun apply(samples: ShortArray, channels: Int, sampleRate: Int, spec: TrimSpec): ShortArray {
        require(channels >= 1) { "Canales no válidos" }
        val totalFrames = samples.size / channels
        val from = startFrame(spec, sampleRate, totalFrames)
        val to = endFrame(spec, sampleRate, totalFrames)
        require(to > from) { "El recorte queda vacío" }
        val frames = to - from
        val out = ShortArray(frames * channels)
        val fadeFrames = (spec.fadeSec * sampleRate).roundToInt()
            .coerceIn(0, frames / 2)
        for (f in 0 until frames) {
            // Ganancia del fundido: rampa lineal al entrar y al salir.
            var gain = 1.0
            if (fadeFrames > 0) {
                if (f < fadeFrames) gain = minOf(gain, f.toDouble() / fadeFrames)
                val fromEnd = frames - 1 - f
                if (fromEnd < fadeFrames) gain = minOf(gain, fromEnd.toDouble() / fadeFrames)
            }
            val src = (from + f) * channels
            val dst = f * channels
            if (gain == 1.0) {
                for (c in 0 until channels) out[dst + c] = samples[src + c]
            } else {
                for (c in 0 until channels) {
                    out[dst + c] = (samples[src + c] * gain).roundToInt()
                        .coerceIn(-32768, 32767).toShort()
                }
            }
        }
        return out
    }

    /** "1:23" o "1:23.5" → segundos; null si no se entiende. También acepta "83". */
    fun parseTime(text: String): Double? {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return null
        val parts = t.split(":")
        return when (parts.size) {
            1 -> t.toDoubleOrNull()?.takeIf { it >= 0.0 }
            2 -> {
                val min = parts[0].trim().toIntOrNull() ?: return null
                val sec = parts[1].trim().toDoubleOrNull() ?: return null
                if (min < 0 || sec < 0.0 || sec >= 60.0) null else min * 60.0 + sec
            }
            else -> null
        }
    }

    /** Segundos → "1:23" (con décimas solo si las hay: "1:23.5"). */
    fun formatTime(sec: Double): String {
        val total = sec.coerceAtLeast(0.0)
        val min = (total / 60).toInt()
        val rest = total - min * 60
        val whole = rest.toInt()
        val tenth = ((rest - whole) * 10).roundToInt()
        return if (tenth == 0) "%d:%02d".format(min, whole)
        else "%d:%02d.%d".format(min, whole, tenth)
    }
}
