package dev.saberlights.core.mapping

/**
 * A qué ritmo salen los cubitos al crear el mapa.
 *
 * - [HITS]: los golpes fuertes de la música, como siempre.
 * - [VOICE]: las sílabas de la voz estimada por dominancia del canal
 *   central estéreo; en los silencios entre frases no salen cubitos.
 * - [DRUMS]: bombo y caja, golpe constante sin pausas.
 *
 * Voz y batería se probaron en Quest el 2026-12-23 con stems de Demucs
 * (voz la mejor, batería al ritmo a ratos, guitarra descartada por no ir
 * en ritmo). En el dispositivo no hay Demucs: se usa DSP ligero validado
 * contra esos stems, así que se nota la diferencia pero no es idéntico.
 */
enum class RhythmSource(val label: String, val detail: String) {
    HITS("Golpes fuertes", "El ritmo de siempre"),
    VOICE("Voz", "Cubitos solo cuando canta"),
    DRUMS("Batería", "Bombo y caja sin pausas");

    companion object {
        fun fromName(name: String?): RhythmSource =
            entries.firstOrNull { it.name == name } ?: HITS
    }
}
