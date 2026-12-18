package dev.saberlights.core.mapping

/**
 * Cuánto de un extra lleva el mapa. [FEW] es realmente suave (pensado para
 * ritmos tranquilos: casi no impone extras) y [MANY] carga las partes
 * fuertes sin pasar de lo jugable de cada dificultad.
 */
enum class ExtraAmount(val label: String, val factor: Double) {
    NONE("Nada", 0.0),
    FEW("Pocas", 0.35),
    NORMAL("Normales", 1.0),
    MANY("Muchas", 1.8);

    companion object {
        /**
         * Lee la cantidad guardada. Si aún no existe (versiones con
         * interruptores), migra el booleano antiguo: apagado = [NONE],
         * encendido = [NORMAL], sin romper los ajustes.
         */
        fun fromName(name: String?, legacyOn: Boolean = true): ExtraAmount =
            entries.firstOrNull { it.name == name } ?: if (legacyOn) NORMAL else NONE
    }
}

/** Cómo son los arcos: sin arcos, curvos como siempre o lineales (rectos). */
enum class ArcMode(val label: String) {
    NONE("Sin arcos"),
    CURVED("Normales"),
    LINEAR("Lineales");

    companion object {
        fun fromName(name: String?, legacyOn: Boolean = true): ArcMode =
            entries.firstOrNull { it.name == name } ?: if (legacyOn) CURVED else NONE
    }
}
