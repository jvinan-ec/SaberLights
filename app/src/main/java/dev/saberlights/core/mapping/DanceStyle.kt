package dev.saberlights.core.mapping

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import java.text.Normalizer
import kotlin.math.roundToInt

/**
 * Estilo de baile elegido al crear un mapa: cómo te hace moverte, no solo
 * qué bloques pone. [AUTOMATIC] deja que la app recomiende uno al
 * seleccionar la canción (ver [DanceStyleRecommender]) y genera con ese.
 */
enum class DanceStyle(val label: String, val detail: String) {
    AUTOMATIC("Automático", "La app recomienda según la canción"),
    FLUID("Fluido", "Amplio y suave, como bailar"),
    LATIN("Latino", "Pasos laterales y agacharse al ritmo"),
    BOXING("Boxeo", "Golpes cortos y esquivas laterales"),
    AGGRESSIVE("Agresivo", "Cortes grandes, dobles y torres");

    /** Estilo concreto con el que se genera: Automático usa el recomendado. */
    fun resolve(recommended: DanceStyle?): DanceStyle =
        if (this == AUTOMATIC) recommended?.takeIf { it != AUTOMATIC } ?: FLUID else this

    companion object {
        fun fromName(name: String?): DanceStyle =
            entries.firstOrNull { it.name == name } ?: AUTOMATIC
    }
}

/**
 * Multiplicadores que un estilo aplica sobre el generador actual. Todo vale
 * 1.0 en Automático sin recomendación, así el comportamiento de siempre no
 * cambia si no se elige estilo. Las separaciones mínimas de cada dificultad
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
            DanceStyle.AUTOMATIC -> DanceParams()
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

/** Lo que la app sabe de la canción al seleccionarla, para recomendar estilo. */
data class DanceSongProfile(
    val bpm: Double?,
    /** Energía media normalizada 0-1 (null si no hay análisis). */
    val energy: Double? = null,
    /** Dinámica 0-1: cuánto sube la energía en las partes fuertes. */
    val dynamics: Double? = null,
    /** Golpes detectados por segundo, normalizado 0-1. */
    val onsetDensity: Double? = null,
    val genre: String = "",
    val title: String = "",
    val artist: String = "",
) {
    companion object {
        /** Resume el análisis de audio ya hecho al cargar la canción. */
        fun fromFeatures(
            bpm: Double?,
            features: AudioFeatures?,
            genre: String = "",
            title: String = "",
            artist: String = "",
        ): DanceSongProfile {
            if (features == null || features.frameCount == 0) {
                return DanceSongProfile(bpm, genre = genre, title = title, artist = artist)
            }
            val rms = features.rms
            val mean = rms.average()
            val p50 = AudioAnalyzer.percentileOf(rms, 0.50).toDouble()
            val p90 = AudioAnalyzer.percentileOf(rms, 0.90).toDouble()
            val onsetMean = features.onset.average()
            return DanceSongProfile(
                bpm = bpm,
                energy = mean.coerceIn(0.0, 1.0),
                dynamics = (p90 - p50).coerceIn(0.0, 1.0),
                onsetDensity = (onsetMean * 4).coerceIn(0.0, 1.0),
                genre = genre, title = title, artist = artist,
            )
        }
    }
}

data class DanceRecommendation(val style: DanceStyle, val reason: String) {
    /** Frase corta para la pantalla Crear. */
    val message: String get() = "Recomendado: ${style.label}, $reason"
}

/**
 * Recomienda un estilo al seleccionar la música, con lo que la app ya sabe:
 * género de los metadatos si lo hay, y si no, BPM y energía/dinámica del
 * análisis. Nunca inventa un género: sin datos suficientes recomienda el
 * último estilo usado (o Fluido) y lo dice.
 */
object DanceStyleRecommender {

    private val LATIN_WORDS = listOf(
        "cumbia", "salsa", "reggaeton", "regueton", "dembow", "bachata",
        "merengue", "latino", "latina", "latin", "son cubano", "vallenato",
        "huayno", "sanjuanito", "pasillo", "banda", "nortena", "ranchera",
    )
    private val AGGRESSIVE_WORDS = listOf(
        "metal", "hardcore", "punk", "dubstep", "drum and bass", "dnb",
        "hardstyle", "techno", "trance", "industrial", "death", "thrash",
    )
    private val BOXING_WORDS = listOf(
        "hip hop", "hip-hop", "rap", "trap", "funk", "electro", "house",
        "edm", "dance", "pop", "disco",
    )
    private val FLUID_WORDS = listOf(
        "balada", "ballad", "bolero", "jazz", "soul", "chill", "ambient",
        "acustico", "acoustic", "clasica", "classical", "piano", "romantica",
    )

    fun recommend(profile: DanceSongProfile, lastUsed: DanceStyle? = null): DanceRecommendation {
        val text = normalize("${profile.genre} ${profile.title} ${profile.artist}")
        genreStyle(text)?.let { (style, word) ->
            return DanceRecommendation(style, "por el género ($word)")
        }

        val bpm = profile.bpm?.takeIf { it in 40.0..400.0 }
        val energy = profile.energy
        if (bpm == null && energy == null) {
            val fallback = lastUsed?.takeIf { it != DanceStyle.AUTOMATIC } ?: DanceStyle.FLUID
            return DanceRecommendation(
                fallback,
                if (lastUsed != null && lastUsed != DanceStyle.AUTOMATIC) {
                    "tu último estilo; no hay datos de esta canción"
                } else {
                    "para empezar; no hay datos de esta canción"
                },
            )
        }

        val e = energy ?: 0.5
        val dynamics = profile.dynamics ?: 0.3
        val onsets = profile.onsetDensity ?: 0.4
        val tempo = bpm ?: 120.0
        val bpmText = "${tempo.roundToInt()} BPM"

        return when {
            // Muy rápida y con energía: cortes grandes y dobles.
            tempo >= 150 && e >= 0.35 ->
                DanceRecommendation(DanceStyle.AGGRESSIVE, "por el ritmo rápido ($bpmText) y la energía")
            tempo >= 165 ->
                DanceRecommendation(DanceStyle.AGGRESSIVE, "por el ritmo muy rápido ($bpmText)")
            // Rápida pero no extrema, con golpes marcados: boxeo.
            tempo >= 128 && (e >= 0.4 || onsets >= 0.45) ->
                DanceRecommendation(DanceStyle.BOXING, "por los golpes marcados a $bpmText")
            // Ritmo medio con pulso claro: el terreno de la cumbia y el reguetón.
            tempo in 82.0..122.0 && onsets >= 0.3 && e >= 0.3 ->
                DanceRecommendation(DanceStyle.LATIN, "por el ritmo marcado a $bpmText")
            // Tranquila o lenta: amplio y suave.
            e < 0.3 || tempo < 82 ->
                DanceRecommendation(DanceStyle.FLUID, "porque suena tranquila ($bpmText)")
            // Mucha dinámica (subidones fuertes) a ritmo medio-alto: agresivo.
            dynamics >= 0.45 && tempo >= 120 ->
                DanceRecommendation(DanceStyle.AGGRESSIVE, "por los subidones fuertes a $bpmText")
            tempo >= 122 ->
                DanceRecommendation(DanceStyle.BOXING, "por el ritmo a $bpmText")
            else ->
                DanceRecommendation(DanceStyle.LATIN, "por el ritmo a $bpmText")
        }
    }

    private fun genreStyle(text: String): Pair<DanceStyle, String>? {
        fun find(words: List<String>) = words.firstOrNull { word ->
            Regex("(?<![a-z0-9])${Regex.escape(word)}(?![a-z0-9])").containsMatchIn(text)
        }
        find(LATIN_WORDS)?.let { return DanceStyle.LATIN to it }
        find(AGGRESSIVE_WORDS)?.let { return DanceStyle.AGGRESSIVE to it }
        find(FLUID_WORDS)?.let { return DanceStyle.FLUID to it }
        find(BOXING_WORDS)?.let { return DanceStyle.BOXING to it }
        return null
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
}
