package dev.saberlights.core.mapping

/**
 * A qué ritmo salen los cubitos al crear el mapa.
 *
 * - [HITS]: los golpes fuertes de la música, como siempre.
 * - [VOICE]: las sílabas de la voz estimada por dominancia del canal
 *   central estéreo; en los silencios entre frases no salen cubitos.
 *
 * La voz se probó en Quest el 2026-12-23 con stems de Demucs
 * (voz la mejor; batería y guitarra descartadas por no ir
 * en ritmo). En el dispositivo no hay Demucs: se usa DSP ligero validado
 * contra esos stems, así que se nota la diferencia pero no es idéntico.
 */
enum class RhythmSource(val label: String, val detail: String) {
    HITS("Ritmo normal", "El ritmo de siempre"),
    VOICE("Ritmo voz", "Cubitos solo cuando canta");

    companion object {
        fun fromName(name: String?): RhythmSource =
            entries.firstOrNull { it.name == name } ?: HITS
    }
}
