package dev.saberlights.core.map

/**
 * Eventos de luz "clásicos" (los que entienden los entornos clásicos de Beat Saber,
 * en mapas v2 y v3). Referencia: BSMG Wiki, "Map format".
 */
object EventType {
    const val BACK_LASERS = 0
    const val RING_LIGHTS = 1
    const val LEFT_LASERS = 2
    const val RIGHT_LASERS = 3
    const val CENTER_LIGHTS = 4
    /** Solo v2: en v3 el boost va en su propio array. */
    const val BOOST_V2 = 5
    const val RING_SPIN = 8
    const val RING_ZOOM = 9
    const val LEFT_LASER_SPEED = 12
    const val RIGHT_LASER_SPEED = 13

    /** Tipos que este generador sustituye. El resto (rotación 360, BPM, etc.) se conserva. */
    val REPLACED: Set<Int> = (0..13).toSet()

    val LIGHT_LANES = listOf(BACK_LASERS, RING_LIGHTS, LEFT_LASERS, RIGHT_LASERS, CENTER_LIGHTS)
}

enum class LightColor { RED, BLUE;
    fun other() = if (this == RED) BLUE else RED
}

/** Valores de los eventos de luz. */
object LightValue {
    const val OFF = 0

    fun on(c: LightColor) = if (c == LightColor.BLUE) 1 else 5
    fun flash(c: LightColor) = if (c == LightColor.BLUE) 2 else 6
    fun fade(c: LightColor) = if (c == LightColor.BLUE) 3 else 7
    fun transition(c: LightColor) = if (c == LightColor.BLUE) 4 else 8
}

/** Nota con color: 0 = roja (sable izquierdo), 1 = azul (sable derecho). */
data class NoteRef(val beat: Double, val color: Int)

data class LightEvent(
    val beat: Double,
    val type: Int,
    val value: Int,
    val floatValue: Double = 1.0,
)

data class BoostEvent(val beat: Double, val on: Boolean)

data class LightShow(val events: List<LightEvent>, val boosts: List<BoostEvent>) {
    val size get() = events.size + boosts.size
}
