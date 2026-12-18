package dev.saberlights.core.mapping

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.LightShowGenerator
import dev.saberlights.core.lights.Section
import dev.saberlights.core.map.NoteRef
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** Bomba en la rejilla (x 0-3, y 0-2). */
data class Bomb(val beat: Double, val x: Int, val y: Int)

/**
 * Pared con la geometría de v3: [y] es la fila donde empieza (0-2) y [height] cuántas filas
 * ocupa (1-5). Una pared de suelo a techo es y = 0, height = 5; una de agacharse, y = 2, height = 3.
 */
data class Obstacle(
    val beat: Double,
    val duration: Double,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    val endBeat get() = beat + duration
    val isCrouch get() = y >= 2
    fun covers(column: Int) = column in x until x + width
}

data class Hazards(val obstacles: List<Obstacle>, val bombs: List<Bomb>) {
    companion object { val NONE = Hazards(emptyList(), emptyList()) }
}

/**
 * Paredes y bombas que se pueden jugar sin trampas:
 *  - Paredes laterales (columnas exteriores) en las partes con energía: pilares cortos al ritmo
 *    o raíles continuos que forman un pasillo. Nunca coinciden con notas de esa columna.
 *  - Paredes de agacharse y de esquivar solo en huecos sin notas mientras suena la música.
 *  - Bombas en celdas por las que no pasa ningún sable: se mira el recorrido de cada mano
 *    entre su nota anterior y la siguiente.
 */
class ObstacleGenerator(
    private val seed: Long = 23L,
    /** Estilo de baile: agacharse/esquivar, paredes laterales y bombas. */
    private val danceStyle: DanceStyle = DanceStyle.NONE,
    /** Cuántas paredes y cuántas bombas, por separado. */
    private val wallAmount: ExtraAmount = ExtraAmount.NORMAL,
    private val bombAmount: ExtraAmount = ExtraAmount.NORMAL,
) {
    private val dance = DanceParams.of(danceStyle)

    /** Cuánto de cada cosa en cada dificultad. */
    private class Plan(
        /** Nivel de sección desde el que hay pilares laterales (null = nunca). */
        val pillarsFrom: Int?,
        /** Raíles laterales en los subidones. */
        val rails: Boolean,
        /** Probabilidad de pared de agacharse en un hueco sin notas. */
        val crouch: Double,
        /** Probabilidad de paredes de esquivar en un hueco sin notas. */
        val dodge: Double,
        /** Parte de los golpes de notas (en partes con energía) que llevan una bomba. */
        val bombShare: Double,
    )

    private fun plan(d: MapDifficulty): Plan {
        val base = when (d) {
            MapDifficulty.EASY -> Plan(null, false, 0.0, 0.0, 0.0)
            MapDifficulty.NORMAL -> Plan(3, false, 0.0, 0.0, 0.0)
            MapDifficulty.HARD -> Plan(2, true, 0.35, 0.0, 0.03)
            MapDifficulty.EXPERT -> Plan(2, true, 0.35, 0.35, 0.06)
            MapDifficulty.EXPERT_PLUS -> Plan(2, true, 0.3, 0.5, 0.09)
        }
        // El estilo inclina cuánto de cada cosa, sin pasar de lo jugable ni
        // crear paredes/bombas donde la dificultad no las permite (Fácil).
        return Plan(
            pillarsFrom = base.pillarsFrom,
            rails = base.rails,
            // Con pocas paredes no se inventan donde la dificultad no las
            // pone: suaves de verdad para ritmos tranquilos.
            crouch = ((if (base.crouch > 0) base.crouch
                else if (d == MapDifficulty.NORMAL && dance.crouchWalls > 1.4 &&
                    wallAmount != ExtraAmount.FEW) 0.18 else 0.0)
                * dance.crouchWalls * wallAmount.factor).coerceAtMost(0.85),
            dodge = ((if (base.dodge > 0) base.dodge
                else if (d == MapDifficulty.HARD && dance.dodgeWalls > 1.4 &&
                    wallAmount != ExtraAmount.FEW) 0.15 else 0.0)
                * dance.dodgeWalls * wallAmount.factor).coerceAtMost(0.9),
            bombShare = (base.bombShare * dance.bombs * bombAmount.factor).coerceAtMost(0.22),
        )
    }

    /**
     * @param occupied otras cosas que ocupan celdas además de las notas (los eslabones de las
     *   cadenas): paredes y bombas las respetan, pero no se ponen bombas en su instante.
     * @param includeWalls false = sin paredes (las bombas se generan igual, sin paredes que evitar).
     * @param includeBombs false = sin bombas (las paredes se generan igual).
     */
    fun generate(
        notes: List<ColorNote>,
        bpm: Double,
        features: AudioFeatures?,
        d: MapDifficulty,
        occupied: List<ColorNote> = emptyList(),
        includeWalls: Boolean = true,
        includeBombs: Boolean = true,
    ): Hazards {
        val p = plan(d)
        if (notes.isEmpty() || (!includeWalls && !includeBombs) ||
            (p.pillarsFrom == null && p.crouch == 0.0 && p.dodge == 0.0 && p.bombShare == 0.0)
        ) {
            return Hazards.NONE
        }
        val rng = Random(seed + d.ordinal * 31)
        val period = 60.0 / bpm
        val lastBeat = notes.maxOf { it.beat }
        val sections = LightShowGenerator().computeSections(
            notes.map { NoteRef(it.beat, it.color) }, bpm, features, lastBeat + 4,
        )
        val ctx = Context(notes.sortedBy { it.beat }, (notes + occupied).sortedBy { it.beat }, period)

        val walls = ArrayList<Obstacle>()
        if (includeWalls) {
            gapWalls(ctx, p, rng, walls)
            sideWalls(ctx, p, sections, rng, walls)
        }
        val bombs = if (includeBombs) bombs(ctx, p, sections, rng, walls, d) else emptyList()
        return Hazards(walls.sortedWith(compareBy({ it.beat }, { it.x })), bombs.sortedBy { it.beat })
    }

    /** Datos que comparten todos los pasos. */
    private class Context(
        /** Notas de verdad: solo en sus instantes se ponen bombas. */
        val notes: List<ColorNote>,
        /** Notas y eslabones: todo lo que ocupa celdas. */
        val all: List<ColorNote>,
        val period: Double,
    ) {
        val noteTimes: List<Double> = all.map { it.beat * period }.distinct()
        private val byColumn = (0..3).map { x -> all.filter { it.x == x }.map { it.beat * period }.sorted() }

        fun sec(beat: Double) = beat * period
        fun beatOf(sec: Double) = sec / period

        /** ¿Hay alguna nota en esa columna entre esos instantes? */
        fun columnBusy(x: Int, fromSec: Double, toSec: Double) = byColumn[x].any { it in fromSec..toSec }

        fun anyNote(fromSec: Double, toSec: Double) = noteTimes.any { it in fromSec..toSec }
    }

    // ---------------- Paredes en los huecos ----------------

    /** En los huecos sin notas (pausas, cortes antes de un drop): agacharse o esquivar. */
    private fun gapWalls(ctx: Context, p: Plan, rng: Random, out: MutableList<Obstacle>) {
        if (p.crouch == 0.0 && p.dodge == 0.0) return
        val times = ctx.noteTimes
        for ((t1, t2) in times.zipWithNext()) {
            val from = max(t1 + CLEAR_SEC, START_SEC)
            val to = t2 - CLEAR_SEC
            if (to - from < MIN_GAP_WALL_SEC) continue
            // Alineado a medios beats; en una pausa larga, al final, justo antes de que vuelvan las notas
            val endBeat = floor(ctx.beatOf(to) * 2) / 2
            val startBeat = max(ceil(ctx.beatOf(from) * 2) / 2, endBeat - MAX_GAP_WALL_BEATS)
            val room = endBeat - startBeat
            if (room < 1.0) continue

            val r = rng.nextDouble()
            if (r < p.dodge) {
                // Esquivar: paredes de una columna en el centro, alternando lado; hay que apartarse
                val dur = max(1.0, ceil(MIN_WALL_SEC / ctx.period * 2) / 2)
                val step = max(2.0, ceil(DODGE_SPACING_SEC / ctx.period))
                var b = startBeat
                var col = if (rng.nextBoolean()) 1 else 2
                while (b + dur <= endBeat + 1e-6) {
                    out += Obstacle(b, dur, col, 0, 1, 5)
                    col = 3 - col
                    b += step
                }
            } else if (r < p.dodge + p.crouch) {
                val dur = min(2.0, room).coerceAtLeast(ceil(MIN_WALL_SEC / ctx.period * 2) / 2)
                if (dur <= room + 1e-6) out += Obstacle(startBeat, dur, 0, 2, 4, 3)
            }
        }
    }

    // ---------------- Paredes laterales ----------------

    private enum class SideStyle { NONE, PILLARS, RAILS }

    /** Pilares o raíles en las columnas exteriores, por frase de 8 compases, donde no hay notas. */
    private fun sideWalls(ctx: Context, p: Plan, sections: List<Section>, rng: Random, out: MutableList<Obstacle>) {
        val from = p.pillarsFrom ?: return
        val phraseBeats = 32.0
        val endBeat = sections.lastOrNull()?.endBeat ?: return
        var phraseStart = 0.0
        var prevStyle = SideStyle.NONE
        val gapWalls = out.toList()

        fun free(x: Int, a: Double, b: Double): Boolean {
            val fromSec = ctx.sec(a) - SIDE_CLEAR_SEC
            val toSec = ctx.sec(b) + SIDE_CLEAR_SEC
            if (ctx.sec(a) < START_SEC || ctx.columnBusy(x, fromSec, toSec)) return false
            // No se mezclan con las paredes de los huecos
            return gapWalls.none { it.beat < b + 1e-6 && it.endBeat > a - 1e-6 }
        }

        while (phraseStart < endBeat - 1e-6) {
            val phraseEnd = min(endBeat, phraseStart + phraseBeats)
            // Las secciones con energía que caen en esta frase
            for (s in sections) {
                val a = max(s.startBeat, phraseStart)
                val b = min(s.endBeat, phraseEnd)
                if (b - a < 4 - 1e-6 || s.level < from) continue

                val style = when {
                    s.level == 3 && p.rails && wallAmount != ExtraAmount.FEW && prevStyle != SideStyle.RAILS &&
                        rng.nextDouble() < (0.45 * dance.sideWalls * wallAmount.factor).coerceAtMost(0.9) -> SideStyle.RAILS
                    s.level == 3 && wallAmount != ExtraAmount.FEW ||
                        rng.nextDouble() < (0.6 * dance.sideWalls * wallAmount.factor).coerceAtMost(0.97) -> SideStyle.PILLARS
                    else -> SideStyle.NONE
                }
                prevStyle = style
                when (style) {
                    SideStyle.PILLARS -> {
                        // Subidón: en los beats 1 y 3; medio: uno por compás. Alternan de lado.
                        val baseStep = if (s.level == 3 && from < 3) 2.0 else 4.0
                        val step = when (wallAmount) {
                            ExtraAmount.FEW -> baseStep * 2
                            ExtraAmount.MANY -> max(1.0, baseStep / 2)
                            else -> baseStep
                        }
                        val dur = max(0.5, ceil(MIN_WALL_SEC / ctx.period * 2) / 2)
                        var beat = ceil(a / step) * step
                        var left = rng.nextBoolean()
                        while (beat + dur <= b + 1e-6) {
                            // Si el lado que toca tiene notas, se prueba el otro
                            val first = if (left) 0 else 3
                            val x = listOf(first, 3 - first).firstOrNull { free(it, beat, beat + dur) }
                            if (x != null) {
                                out += Obstacle(beat, dur, x, 0, 1, 5)
                                left = x != 0
                            }
                            beat += step
                        }
                    }
                    SideStyle.RAILS -> for (x in listOf(0, 3)) {
                        // Tramos continuos, beat a beat, mientras la columna esté libre
                        var runStart: Double? = null
                        var beat = ceil(a)
                        while (beat <= b + 1e-6) {
                            val ok = beat + 1 <= b + 1e-6 && free(x, beat, beat + 1)
                            if (ok && runStart == null) runStart = beat
                            if (!ok && runStart != null) {
                                if (beat - runStart >= MIN_RAIL_BEATS) out += Obstacle(runStart, beat - runStart, x, 0, 1, 5)
                                runStart = null
                            }
                            beat += 1.0
                        }
                    }
                    SideStyle.NONE -> {}
                }
            }
            phraseStart += phraseBeats
        }
    }

    // ---------------- Bombas ----------------

    private fun bombs(
        ctx: Context, p: Plan, sections: List<Section>, rng: Random, walls: List<Obstacle>, d: MapDifficulty,
    ): List<Bomb> {
        if (p.bombShare <= 0) return emptyList()
        val beats = ctx.notes.map { it.beat }.distinct().filter { b ->
            val s = sections.lastOrNull { it.startBeat <= b + 1e-6 }
            s != null && s.level >= 2 && ctx.sec(b) >= START_SEC
        }
        val target = (beats.size * p.bombShare).roundToInt()
        if (target == 0) return emptyList()

        val out = ArrayList<Bomb>()
        for (b in beats.shuffled(rng)) {
            if (out.size >= target) break
            if (out.any { abs(it.beat - b) < max(2.0, BOMB_SPACING_SEC / ctx.period) * if (bombAmount == ExtraAmount.FEW) 1.8 else 1.0 }) continue
            val cells = safeCells(ctx, b, walls, d)
            if (cells.isEmpty()) continue
            val (x, y) = cells[rng.nextInt(cells.size)]
            out += Bomb(b, x, y)
        }
        return out
    }

    /**
     * Celdas donde una bomba en el beat [b] no estorba: fuera de la vista central, fuera de las
     * paredes y lejos del recorrido de las dos manos (de su nota anterior a la siguiente).
     */
    private fun safeCells(ctx: Context, b: Double, walls: List<Obstacle>, d: MapDifficulty): List<Pair<Int, Int>> {
        val blocked = HashSet<Pair<Int, Int>>()
        blocked += 1 to 1
        blocked += 2 to 1
        val t = ctx.sec(b)
        for (w in walls) {
            if (ctx.sec(w.beat) - CLEAR_SEC <= t && t <= ctx.sec(w.endBeat) + CLEAR_SEC) {
                for (x in 0..3) if (w.covers(x)) for (y in 0..2) blocked += x to y
            }
        }
        for (color in 0..1) {
            val hand = ctx.all.filter { it.color == color }
            val prev = hand.lastOrNull { it.beat <= b + 1e-6 }
            val next = hand.firstOrNull { it.beat > b + 1e-6 }
            val home = (if (color == 0) 1.0 else 2.0) to 0.0
            val path = ArrayList<Pair<Double, Double>>()
            val prevFresh = prev != null && t - ctx.sec(prev.beat) < d.restSec
            if (prevFresh) {
                // Todas las notas de esa mano en ese mismo instante (torres)
                for (n in hand.filter { abs(it.beat - prev!!.beat) < 1e-6 }) path += stroke(n)
            } else {
                path += home
            }
            if (next != null) for (n in hand.filter { abs(it.beat - next.beat) < 1e-6 }) path += stroke(n)
            else path += home
            for (cell in rasterize(path)) blocked += cell
            // Y cualquier corte de esa mano muy cerca en el tiempo (cadenas, notas rápidas)
            for (n in hand) if (abs(ctx.sec(n.beat) - t) <= NEAR_SEC) blocked += rasterize(stroke(n))
        }
        return (0..3).flatMap { x -> (0..2).map { y -> x to y } }.filter { it !in blocked }
    }

    /** Recorrido de un corte: de dónde viene la mano, la nota y a dónde llega. */
    private fun stroke(n: ColorNote): List<Pair<Double, Double>> {
        if (Cut.isAny(n.dir)) return listOf(n.x.toDouble() to n.y.toDouble())
        val dx = Cut.dx(n.dir).toDouble()
        val dy = Cut.dy(n.dir).toDouble()
        return listOf((n.x - dx) to (n.y - dy), n.x.toDouble() to n.y.toDouble(), (n.x + dx) to (n.y + dy))
    }

    /** Celdas que toca una línea quebrada (con un poco de holgura). */
    private fun rasterize(points: List<Pair<Double, Double>>): Set<Pair<Int, Int>> {
        val out = HashSet<Pair<Int, Int>>()
        fun mark(x: Double, y: Double) {
            val cx = x.roundToInt()
            val cy = y.roundToInt()
            if (cx in 0..3 && cy in 0..2) out += cx to cy
        }
        if (points.size == 1) mark(points[0].first, points[0].second)
        for ((a, b) in points.zipWithNext()) {
            val steps = 8
            for (i in 0..steps) {
                val f = i.toDouble() / steps
                mark(a.first + (b.first - a.first) * f, a.second + (b.second - a.second) * f)
            }
        }
        return out
    }

    companion object {
        /** Nada en los primeros segundos: el jugador aún se está colocando. */
        const val START_SEC = 2.0
        /** Margen sin notas antes y después de una pared de agacharse o esquivar (afecta al cuerpo). */
        const val CLEAR_SEC = 0.3
        /**
         * Margen sin notas en la misma columna alrededor de una pared lateral. Los sables
         * atraviesan las paredes; solo hay que evitar que una nota quede tapada.
         */
        const val SIDE_CLEAR_SEC = 0.15
        /** Hueco mínimo (s) entre notas, ya sin márgenes, para poner una pared de agacharse o esquivar. */
        const val MIN_GAP_WALL_SEC = 0.5
        /** Duración mínima de una pared (s), para que se vea venir. */
        const val MIN_WALL_SEC = 0.3
        /** Tiempo entre dos paredes de esquivar seguidas (s). */
        const val DODGE_SPACING_SEC = 0.9
        /** Raíles laterales de al menos estos beats. */
        const val MIN_RAIL_BEATS = 2.0
        /** En una pausa larga, las paredes ocupan como mucho los últimos beats antes de las notas. */
        const val MAX_GAP_WALL_BEATS = 4.0
        /** Cortes de una mano a menos de esto de una bomba bloquean todo su recorrido (s). */
        const val NEAR_SEC = 0.35
        /** Separación mínima entre bombas (s). */
        const val BOMB_SPACING_SEC = 0.8

        /**
         * Comprueba que las paredes y bombas se pueden jugar. Devuelve la lista de problemas
         * (vacía = todo bien).
         */
        fun validate(notes: List<ColorNote>, hz: Hazards, bpm: Double): List<String> {
            val period = 60.0 / bpm
            val problems = ArrayList<String>()
            for (w in hz.obstacles) {
                if (w.duration <= 0) problems += "pared sin duración: $w"
                if (w.x < 0 || w.x + w.width > 4 || w.y !in 0..2 || w.height !in 1..5) problems += "pared fuera de la rejilla: $w"
                if (w.beat * period < START_SEC - 1e-6) problems += "pared demasiado pronto: $w"
                val head = w.isCrouch || w.covers(1) || w.covers(2)
                val margin = if (head) CLEAR_SEC else SIDE_CLEAR_SEC
                val a = w.beat * period - margin + 1e-6
                val b = w.endBeat * period + margin - 1e-6
                val inside = notes.filter { it.beat * period in a..b }
                if (head && inside.isNotEmpty()) problems += "notas durante una pared de agacharse o esquivar: $w"
                if (inside.any { w.covers(it.x) }) problems += "nota dentro de una pared: $w"
            }
            val noteCells = notes.groupBy { it.beat }
            for (bomb in hz.bombs) {
                if (bomb.x !in 0..3 || bomb.y !in 0..2) problems += "bomba fuera de la rejilla: $bomb"
                if (bomb.y == 1 && bomb.x in 1..2) problems += "bomba en medio de la vista: $bomb"
                if (noteCells[bomb.beat]?.any { it.x == bomb.x && it.y == bomb.y } == true) problems += "bomba encima de una nota: $bomb"
                for (n in notes) {
                    // La bomba no puede estar donde el sable entra o sale de una nota cercana
                    if (abs(n.beat - bomb.beat) * period > 0.3) continue
                    val ends = listOf(n.x - Cut.dx(n.dir) to n.y - Cut.dy(n.dir), n.x + Cut.dx(n.dir) to n.y + Cut.dy(n.dir))
                    if ((bomb.x to bomb.y) in ends) problems += "bomba en el recorrido del sable: $bomb junto a $n"
                }
                val t = bomb.beat * period
                if (hz.obstacles.any { it.covers(bomb.x) && t >= it.beat * period - 1e-6 && t <= it.endBeat * period + 1e-6 &&
                        (it.isCrouch.not() || bomb.y >= it.y) }
                ) problems += "bomba dentro de una pared: $bomb"
            }
            return problems
        }
    }
}
