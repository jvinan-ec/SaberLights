package dev.saberlights.core.mapping

/**
 * Estilo de baile elegido a mano al crear un mapa: cómo te hace moverte,
 * no solo qué bloques pone. [NONE] es la opción neutra por defecto: el
 * mapa nace como siempre, sin ritmo impuesto. La app ya no recomienda
 * estilo al seleccionar la canción (probado en Quest: no combinaba bien);
 * el estilo solo se aplica si el usuario lo elige.
 */
enum class DanceStyle(val label: String, val detail: String) {
    NONE("Sin estilo", "El mapa de siempre, sin ritmo impuesto"),
    FLUID("Fluido", "Amplio y suave, como bailar"),
    LATIN("Latino", "Pasos laterales y agacharse al ritmo"),
    BOXING("Boxeo", "Golpes cortos y esquivas laterales"),
    AGGRESSIVE("Agresivo", "Cortes grandes, dobles y torres");

    companion object {
        /**
         * Lee el estilo guardado. «AUTOMATIC» era la opción de la
         * v0.15.0/0.15.5 y migra a [NONE]; cualquier valor desconocido o
         * ausente también cae en [NONE], sin romper los ajustes.
         */
        fun fromName(name: String?): DanceStyle =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

/**
 * Multiplicadores que un estilo aplica sobre el generador actual. Todo vale
 * 1.0 en Sin estilo, así el comportamiento de siempre no cambia si no
 * se elige estilo a mano. Las separaciones mínimas de cada dificultad
 * no se tocan nunca: la densidad sube solo dentro de lo jugable.
 */
data class DanceParams(
    /** Notas objetivo (antes de aplicar las separaciones mínimas). */
    val density: Double = 1.0,
    val pure: Double = 1.0,
    val diagonal: Double = 1.0,
    val horizontal: Double = 1.0,
    /** >1 favorece columnas exteriores, <1 las interiores. */
    val outer: Double = 1.0,
    /** >1 favorece la fila de arriba, <1 la de abajo. */
    val top: Double = 1.0,
    val doubles: Double = 1.0,
    val stacks: Double = 1.0,
    /** Pasos laterales marcados: alternar columna exterior/interior al ritmo. */
    val sideSteps: Boolean = false,
    /** Probabilidades de paredes de agacharse y de esquivar en los huecos. */
    val crouchWalls: Double = 1.0,
    val dodgeWalls: Double = 1.0,
    /** Pilares/raíles laterales en las partes con energía. */
    val sideWalls: Double = 1.0,
    val bombs: Double = 1.0,
    val arcs: Double = 1.0,
    val chains: Double = 1.0,
) {
    companion object {
        fun of(style: DanceStyle): DanceParams = when (style) {
            DanceStyle.NONE -> DanceParams()
            // Movimientos amplios y suaves, cruces elegantes, casi sin
            // agacharse: diagonales y laterales, columnas exteriores,
            // menos dobles/torres y más arcos que unen el gesto.
            DanceStyle.FLUID -> DanceParams(
                density = 0.92, pure = 0.75, diagonal = 1.5, horizontal = 1.3,
                outer = 1.35, top = 1.1, doubles = 0.65, stacks = 0.6,
                crouchWalls = 0.35, dodgeWalls = 0.3, sideWalls = 0.8,
                bombs = 0.6, arcs = 1.5, chains = 0.6,
            )
            // Pasos laterales con el ritmo, agacharse y levantarse,
            // alternancia marcada: laterales, columnas exteriores en los
            // beats fuertes y paredes de agacharse/esquivar frecuentes.
            DanceStyle.LATIN -> DanceParams(
                density = 1.02, pure = 0.85, diagonal = 1.15, horizontal = 1.8,
                outer = 1.45, top = 0.8, doubles = 0.85, stacks = 0.7,
                sideSteps = true,
                crouchWalls = 1.8, dodgeWalls = 1.5, sideWalls = 1.1,
                bombs = 0.8, arcs = 1.1, chains = 0.8,
            )
            // Golpes cortos y rápidos al frente y esquivas laterales:
            // cortes rectos en columnas interiores, fila baja, paredes de
            // esquivar frecuentes y algo más de densidad.
            DanceStyle.BOXING -> DanceParams(
                density = 1.08, pure = 1.7, diagonal = 0.55, horizontal = 0.5,
                outer = 0.65, top = 0.75, doubles = 0.8, stacks = 0.5,
                crouchWalls = 0.6, dodgeWalls = 2.0, sideWalls = 1.2,
                bombs = 1.2, arcs = 0.7, chains = 1.1,
            )
            // Cortes grandes y partes fuertes cargadas: más densidad,
            // dobles y torres, fila alta, más bombas y cadenas. Las
            // separaciones mínimas de la dificultad siguen mandando.
            DanceStyle.AGGRESSIVE -> DanceParams(
                density = 1.12, pure = 1.45, diagonal = 1.1, horizontal = 0.8,
                outer = 1.25, top = 1.3, doubles = 1.8, stacks = 1.9,
                crouchWalls = 1.2, dodgeWalls = 1.4, sideWalls = 1.3,
                bombs = 1.6, arcs = 0.6, chains = 1.6,
            )
        }
    }
}

