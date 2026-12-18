package dev.saberlights.core.mapping

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.LightShowGenerator
import dev.saberlights.core.map.NoteRef
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Arco (slider de v3): una curva que sale de una nota y llega a la siguiente del mismo color.
 * Las dos notas siguen siendo notas normales; el arco solo indica que el sable sigue la curva.
 */
data class Arc(
    val beat: Double,
    val color: Int,
    val x: Int,
    val y: Int,
    val dir: Int,
    val tailBeat: Double,
    val tailX: Int,
    val tailY: Int,
    val tailDir: Int,
    /** Arco lineal: curva casi recta entre las dos notas. */
    val linear: Boolean = false,
)

/**
 * Cadena (burstSlider de v3): una nota «cabeza» seguida de varios eslabones en línea, que se
 * cortan en un solo movimiento. La cabeza es una nota normal en la misma posición.
 */
data class Chain(
    val beat: Double,
    val color: Int,
    val x: Int,
    val y: Int,
    val dir: Int,
    val tailBeat: Double,
    val tailX: Int,
    val tailY: Int,
    /** Número de piezas, contando la cabeza. */
    val segments: Int,
) {
    /** Posiciones aproximadas de los eslabones (sin la cabeza), como notas para las comprobaciones. */
    fun links(): List<ColorNote> = (1 until segments).map { i ->
        val f = i.toDouble() / (segments - 1)
        ColorNote(
            beat + (tailBeat - beat) * f,
            (x + (tailX - x) * f).roundToInt(),
            (y + (tailY - y) * f).roundToInt(),
            color, dir,
        )
    }
}

data class ArcsAndChains(val arcs: List<Arc>, val chains: List<Chain>) {
    companion object { val NONE = ArcsAndChains(emptyList(), emptyList()) }
}

/**
 * Añade arcos y cadenas sobre las notas ya generadas, sin moverlas:
 *  - Arcos entre dos notas seguidas de la misma mano con algo de espacio entre ellas, sobre
 *    todo en las partes tranquilas (notas largas).
 *  - Cadenas en notas de las partes con energía donde la mano tiene tiempo para el latigazo y
 *    los eslabones caen en celdas libres.
 */
class ArcChainGenerator(
    private val seed: Long = 37L,
    /** Estilo de baile: Fluido pide arcos; Agresivo, cadenas. */
    private val danceStyle: DanceStyle = DanceStyle.NONE,
    /** Forma de los arcos: sin arcos, normales o lineales. */
    private val arcMode: ArcMode = ArcMode.CURVED,
    /** Cuántos arcos y cuántas cadenas, por separado. */
    private val arcAmount: ExtraAmount = ExtraAmount.NORMAL,
    private val chainAmount: ExtraAmount = ExtraAmount.NORMAL,
) {
    private val dance = DanceParams.of(danceStyle)

    private class Plan(
        /** Parte de los huecos válidos que llevan arco (se dobla en partes tranquilas). */
        val arcShare: Double,
        /** Parte de las notas válidas que se convierten en cabeza de cadena. */
        val chainShare: Double,
        /** Eslabones largos (2 celdas) permitidos. */
        val longChains: Boolean,
    )

    private fun plan(d: MapDifficulty): Plan {
        val base = when (d) {
            MapDifficulty.EASY -> Plan(0.0, 0.0, false)
            MapDifficulty.NORMAL -> Plan(0.12, 0.0, false)
            MapDifficulty.HARD -> Plan(0.2, 0.04, false)
            MapDifficulty.EXPERT -> Plan(0.25, 0.07, true)
            MapDifficulty.EXPERT_PLUS -> Plan(0.25, 0.1, true)
        }
        return Plan(
            arcShare = if (arcMode == ArcMode.NONE) 0.0
                else (base.arcShare * dance.arcs * arcAmount.factor).coerceAtMost(0.6),
            chainShare = (base.chainShare * dance.chains * chainAmount.factor).coerceAtMost(0.25),
            // Con pocas cadenas, cortas y suaves; las largas solo con muchas.
            longChains = base.longChains && chainAmount != ExtraAmount.FEW,
        )
    }

    fun generate(notes: List<ColorNote>, bpm: Double, features: AudioFeatures?, d: MapDifficulty): ArcsAndChains {
        val p = plan(d)
        if (notes.isEmpty() || (p.arcShare == 0.0 && p.chainShare == 0.0)) return ArcsAndChains.NONE
        val rng = Random(seed + d.ordinal * 17)
        val period = 60.0 / bpm
        val sorted = notes.sortedWith(compareBy({ it.beat }, { it.color }))
        val sections = LightShowGenerator().computeSections(
            sorted.map { NoteRef(it.beat, it.color) }, bpm, features, sorted.last().beat + 4,
        )
        fun levelAt(beat: Double) = sections.lastOrNull { it.startBeat <= beat + 1e-6 }?.level ?: 1

        // Cortes de cada mano: las notas de un mismo instante forman una sola estocada (torres)
        val swings = (0..1).map { c -> sorted.filter { it.color == c }.groupBy { it.beat }.toSortedMap().values.toList() }
        val byBeat = sorted.groupBy { it.beat }

        val chains = chains(sorted, swings, byBeat, period, d, p, rng, ::levelAt)
        val chainHeads = chains.map { it.color to it.beat }.toSet()
        val arcs = arcs(swings, period, p, rng, ::levelAt, chainHeads)
        return ArcsAndChains(arcs.sortedBy { it.beat }, chains.sortedBy { it.beat })
    }

    // ---------------- Cadenas ----------------

    private fun chains(
        notes: List<ColorNote>,
        swings: List<List<List<ColorNote>>>,
        byBeat: Map<Double, List<ColorNote>>,
        period: Double,
        d: MapDifficulty,
        p: Plan,
        rng: Random,
        levelAt: (Double) -> Int,
    ): List<Chain> {
        if (p.chainShare <= 0) return emptyList()
        // Duración del latigazo: unos 0.14 s, en octavos de beat
        val dur = ((CHAIN_SEC / period) * 8).roundToInt().coerceIn(1, 4) / 8.0

        val candidates = ArrayList<Pair<ColorNote, Double>>() // nota y beat de la siguiente de esa mano
        for (hand in swings) for ((i, sw) in hand.withIndex()) {
            if (sw.size != 1) continue // ni torres
            val n = sw[0]
            if (Cut.isAny(n.dir)) continue // ni notas de punto
            if (byBeat[n.beat]!!.size > 1) continue // ni dobles
            if (levelAt(n.beat) < 2 || n.beat * period < START_SEC) continue
            val next = hand.getOrNull(i + 1)?.get(0)?.beat ?: Double.MAX_VALUE
            if ((next - n.beat - dur) * period < d.handGapSec) continue
            candidates += n to next
        }
        val target = (candidates.size * p.chainShare).roundToInt()
        val out = ArrayList<Chain>()
        for ((n, _) in candidates.shuffled(rng)) {
            if (out.size >= target) break
            if (out.any { abs(it.beat - n.beat) < CHAIN_SPACING_BEATS * if (chainAmount == ExtraAmount.FEW) 2.0 else 1.0 }) continue
            val lengths = if (p.longChains && rng.nextBoolean()) listOf(2, 1) else listOf(1)
            for (len in lengths) {
                val c = chainFor(n, len, dur) ?: continue
                if (!chainFits(c, notes, period)) continue
                out += c
                break
            }
        }
        return out
    }

    private fun chainFor(n: ColorNote, len: Int, dur: Double): Chain? {
        val dx = Cut.dx(n.dir)
        val dy = Cut.dy(n.dir)
        val tx = n.x + dx * len
        val ty = n.y + dy * len
        if (tx !in 0..3 || ty !in 0..2) return null
        // Cada mano en su lado
        if (n.color == 0 && tx > 1 || n.color == 1 && tx < 2) return null
        val segments = if (len == 1) 3 + (n.beat.toInt() % 2) else 5
        return Chain(n.beat, n.color, n.x, n.y, n.dir, n.beat + dur, tx, ty, segments)
    }

    /** Los eslabones no pueden pisar la vista central ni celdas de otras notas cercanas. */
    private fun chainFits(c: Chain, notes: List<ColorNote>, period: Double): Boolean {
        for (l in c.links()) {
            if (l.y == 1 && l.x in 1..2) return false
            val clash = notes.any { o ->
                o.x == l.x && o.y == l.y && !(o.beat == c.beat && o.color == c.color) &&
                    abs(o.beat - l.beat) * period < CLEAR_SEC
            }
            if (clash) return false
        }
        return true
    }

    // ---------------- Arcos ----------------

    private fun arcs(
        swings: List<List<List<ColorNote>>>,
        period: Double,
        p: Plan,
        rng: Random,
        levelAt: (Double) -> Int,
        chainHeads: Set<Pair<Int, Double>>,
    ): List<Arc> {
        if (p.arcShare <= 0) return emptyList()
        val out = ArrayList<Arc>()
        for ((color, hand) in swings.withIndex()) {
            for ((a, b) in hand.zipWithNext()) {
                if (a.size != 1 || b.size != 1) continue
                val h = a[0]
                val t = b[0]
                if (Cut.isAny(h.dir) || Cut.isAny(t.dir)) continue
                val gapBeats = t.beat - h.beat
                if (gapBeats < ARC_MIN_BEATS || gapBeats > ARC_MAX_BEATS) continue
                if (gapBeats * period < ARC_MIN_SEC || h.beat * period < START_SEC) continue
                if ((color to h.beat) in chainHeads || (color to t.beat) in chainHeads) continue
                val share = p.arcShare * when (levelAt(h.beat)) { 0, 1 -> 2.0; 2 -> 1.0; else -> 0.3 }
                if (rng.nextDouble() >= share) continue
                out += Arc(h.beat, color, h.x, h.y, h.dir, t.beat, t.x, t.y, t.dir, linear = arcMode == ArcMode.LINEAR)
            }
        }
        return out
    }

    companion object {
        const val START_SEC = 2.0
        /** Duración de un latigazo de cadena (s). */
        const val CHAIN_SEC = 0.14
        /** Separación mínima entre cadenas (beats). */
        const val CHAIN_SPACING_BEATS = 2.0
        /** Margen alrededor de los eslabones sin otras notas en la misma celda (s). */
        const val CLEAR_SEC = 0.3
        /** Hueco entre las dos notas de un arco: de 1 a 4 beats y al menos 0.6 s. */
        const val ARC_MIN_BEATS = 1.0
        const val ARC_MAX_BEATS = 4.0
        const val ARC_MIN_SEC = 0.6

        /** Notas con los eslabones de las cadenas añadidos, para que paredes y bombas los respeten. */
        fun withLinks(notes: List<ColorNote>, extras: ArcsAndChains): List<ColorNote> =
            (notes + extras.chains.flatMap { it.links() }).sortedWith(compareBy({ it.beat }, { it.color }))

        /** Comprueba que arcos y cadenas se pueden jugar. Lista de problemas (vacía = todo bien). */
        fun validate(notes: List<ColorNote>, ac: ArcsAndChains, bpm: Double, d: MapDifficulty): List<String> {
            val period = 60.0 / bpm
            val problems = ArrayList<String>()
            fun noteAt(beat: Double, color: Int, x: Int, y: Int, dir: Int) =
                notes.any { it.beat == beat && it.color == color && it.x == x && it.y == y && it.dir == dir }

            for (c in ac.chains) {
                if (!noteAt(c.beat, c.color, c.x, c.y, c.dir)) problems += "cadena sin nota cabeza: $c"
                if (c.tailX !in 0..3 || c.tailY !in 0..2) problems += "cadena fuera de la rejilla: $c"
                if (c.tailBeat <= c.beat) problems += "cadena sin duración: $c"
                if (c.segments < 2) problems += "cadena sin eslabones: $c"
                val dx = c.tailX - c.x
                val dy = c.tailY - c.y
                if (Integer.signum(dx) != Cut.dx(c.dir) || Integer.signum(dy) != Cut.dy(c.dir)) problems += "cadena en otra dirección que su corte: $c"
                if (c.color == 0 && c.tailX > 1 || c.color == 1 && c.tailX < 2) problems += "cadena en el lado de la otra mano: $c"
                val next = notes.filter { it.color == c.color && it.beat > c.beat + 1e-6 }.minOfOrNull { it.beat }
                if (next != null && (next - c.tailBeat) * period < d.handGapSec - 1e-6) problems += "sin tiempo tras la cadena: $c"
                if (notes.count { it.beat == c.beat } > 1) problems += "cadena en un doble o una torre: $c"
            }
            for (a in ac.arcs) {
                if (!noteAt(a.beat, a.color, a.x, a.y, a.dir)) problems += "arco sin nota de salida: $a"
                if (!noteAt(a.tailBeat, a.color, a.tailX, a.tailY, a.tailDir)) problems += "arco sin nota de llegada: $a"
                if (a.tailBeat <= a.beat) problems += "arco hacia atrás: $a"
                val between = notes.any { it.color == a.color && it.beat > a.beat + 1e-6 && it.beat < a.tailBeat - 1e-6 }
                if (between) problems += "arco que se salta notas: $a"
                if (ac.chains.any { it.color == a.color && (it.beat == a.beat || it.beat == a.tailBeat) }) problems += "arco y cadena en la misma nota: $a"
            }
            return problems
        }
    }
}
