package dev.saberlights.core.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Rasgos del audio por frame:
 *  - onset: fuerza de "golpe" (flujo espectral), útil para destellos.
 *  - rms: energía, útil para saber si la canción está tranquila o en un drop.
 *  - low: energía de graves (bombo/bajo).
 *  - mid: golpes en la banda de la melodía y la voz (~250-3400 Hz), normalizados
 *    por su cuenta: una nota cantada cuenta aunque no haya un golpe fuerte.
 *  - high: golpes agudos (charles, brillo).
 *  - centroid: altura melódica aproximada 0-1 (centroide espectral de la banda
 *    media, en escala logarítmica); su subida/bajada sigue la melodía.
 *  - voice: golpes de la voz estimada por dominancia del canal central
 *    estéreo en la banda 300-3400 Hz (la voz suele ir centrada; lo que suena
 *    a los lados se descarta). Sin estéreo queda vacío.
 *  - drums: golpes de batería, bombo (40-200 Hz) y caja/charles
 *    (1500-7000 Hz) normalizados por separado y sumados.
 */
class AudioFeatures(
    val sampleRate: Int,
    val hopSize: Int,
    val onset: FloatArray,
    val rms: FloatArray,
    val low: FloatArray,
    val durationSec: Double,
    val mid: FloatArray = FloatArray(0),
    val high: FloatArray = FloatArray(0),
    val centroid: FloatArray = FloatArray(0),
    /**
     * Retraso entre el inicio de un frame y el instante real del golpe que detecta
     * (medido: ~media ventana + medio salto).
     */
    val latencySec: Double = 0.0,
    val voice: FloatArray = FloatArray(0),
    val drums: FloatArray = FloatArray(0),
) {
    val frameCount get() = onset.size
    val frameSec: Double get() = hopSize.toDouble() / sampleRate

    /** Instante real (s) al que corresponde un frame. */
    fun timeOf(frame: Int): Double = frame * frameSec + latencySec

    fun frameAt(sec: Double): Int = ((sec - latencySec) / frameSec).toInt().coerceIn(0, max(0, frameCount - 1))

    /** Valor interpolado de un rasgo en un instante. */
    fun valueAt(arr: FloatArray, sec: Double): Float {
        if (frameCount == 0 || arr.isEmpty()) return 0f
        val x = (sec - latencySec) / frameSec
        if (x <= 0) return arr[0]
        val i = x.toInt()
        if (i >= frameCount - 1) return arr[frameCount - 1]
        val fr = (x - i).toFloat()
        return arr[i] * (1 - fr) + arr[i + 1] * fr
    }

    /** Máximo de un rasgo en una ventana de tiempo. */
    fun maxIn(arr: FloatArray, fromSec: Double, toSec: Double): Float {
        if (frameCount == 0 || arr.isEmpty()) return 0f
        val a = frameAt(fromSec)
        val b = max(a, frameAt(toSec))
        var m = 0f
        for (i in a..b) if (arr[i] > m) m = arr[i]
        return m
    }

    fun meanIn(arr: FloatArray, fromSec: Double, toSec: Double): Float {
        if (frameCount == 0 || arr.isEmpty()) return 0f
        val a = frameAt(fromSec)
        val b = max(a, frameAt(toSec))
        var s = 0f
        for (i in a..b) s += arr[i]
        return s / (b - a + 1)
    }
}

object AudioAnalyzer {

    const val FFT_SIZE = 2048
    const val HOP_SIZE = 512

    /**
     * @param samples audio mono en [-1, 1] (canal izquierdo si hay estéreo)
     * @param progress callback 0..1 opcional
     * @param rightSamples canal derecho, solo si se quiere la curva de voz
     * por dominancia central; sin él, [AudioFeatures.voice] queda vacía y
     * el análisis es el de siempre (una FFT por frame).
     */
    fun analyze(
        samples: FloatArray,
        sampleRate: Int,
        rightSamples: FloatArray? = null,
        progress: (Float) -> Unit = {},
    ): AudioFeatures = analyzeInternal(
        length = samples.size,
        sampleRate = sampleRate,
        stereo = rightSamples != null,
        primary = { samples[it] },
        right = { rightSamples?.get(it) ?: 0f },
        progress = progress,
    )

    /**
     * Igual que [analyze] pero leyendo directamente del PCM de 16 bits
     * entrelazado, sin materializar la canción en arrays Float.
     *
     * Antes, crear un mapa con ritmo de voz/batería convivía en memoria
     * con el PCM (36 MB en una canción de 3:22) más la copia mono, la
     * mono con silencio inicial y las dos copias estéreo con silencio:
     * más de 100 MB de Float solo para analizar, y el heap de 256 MB
     * reventaba (OOM de Jony creando «LA CAPI» con ritmo Voz). Aquí cada
     * muestra se convierte al vuelo dentro de la ventana FFT: el análisis
     * no asigna nada proporcional a la duración salvo las curvas por
     * frame (unos pocos KB).
     *
     * La conversión replica exactamente la de antes: si la frecuencia es
     * >= 32000 se promedian pares de frames (mitad de frecuencia), mono =
     * media de canales y estéreo = cada canal por su cuenta (origen mono:
     * ambos iguales). [leadingPadSec] es el silencio inicial de la
     * rejilla, sin copiar el audio desplazado.
     */
    fun analyzePcm(
        samples: ShortArray,
        channels: Int,
        sampleRate: Int,
        stereo: Boolean,
        leadingPadSec: Double = 0.0,
        progress: (Float) -> Unit = {},
    ): AudioFeatures {
        require(channels in 1..2) { "PCM de 1 o 2 canales" }
        val half = sampleRate >= 32000
        val analysisRate = if (half) sampleRate / 2 else sampleRate
        val sourceFrames = samples.size / channels
        val baseLength = if (half) sourceFrames / 2 else sourceFrames
        val pad = (leadingPadSec * analysisRate).roundToInt().coerceAtLeast(0)

        fun channel(frame: Int, ch: Int): Float =
            if (channels == 1) samples[frame] / 32768f
            else samples[2 * frame + ch] / 32768f

        fun monoFrame(frame: Int): Float =
            if (channels == 1) samples[frame] / 32768f
            else (samples[2 * frame] + samples[2 * frame + 1]) / 65536f

        // Muestra de análisis i (sin contar el silencio inicial).
        fun monoAt(i: Int): Float =
            if (half) (monoFrame(2 * i) + monoFrame(2 * i + 1)) * 0.5f else monoFrame(i)

        fun channelAt(i: Int, ch: Int): Float =
            if (half) (channel(2 * i, ch) + channel(2 * i + 1, ch)) * 0.5f else channel(i, ch)

        return analyzeInternal(
            length = pad + baseLength,
            sampleRate = analysisRate,
            stereo = stereo,
            primary = { i ->
                when {
                    i < pad -> 0f
                    stereo -> channelAt(i - pad, 0)
                    else -> monoAt(i - pad)
                }
            },
            right = { i -> if (i < pad) 0f else channelAt(i - pad, 1) },
            progress = progress,
        )
    }

    private inline fun analyzeInternal(
        length: Int,
        sampleRate: Int,
        stereo: Boolean,
        primary: (Int) -> Float,
        right: (Int) -> Float,
        progress: (Float) -> Unit,
    ): AudioFeatures {
        val frames = if (length < FFT_SIZE) 0 else 1 + (length - FFT_SIZE) / HOP_SIZE
        val onset = FloatArray(frames)
        val rms = FloatArray(frames)
        val low = FloatArray(frames)
        val mid = FloatArray(frames)
        val high = FloatArray(frames)
        val centroid = FloatArray(frames)
        val voice = if (stereo) FloatArray(frames) else FloatArray(0)
        val kick = FloatArray(frames)
        val snare = FloatArray(frames)
        val duration = length.toDouble() / sampleRate
        val latency = (FFT_SIZE / 2 + HOP_SIZE / 2).toDouble() / sampleRate
        if (frames == 0) return AudioFeatures(
            sampleRate, HOP_SIZE, onset, rms, low, duration, mid, high, centroid, latency,
            voice, FloatArray(0),
        )

        val window = FloatArray(FFT_SIZE) { (0.5 - 0.5 * cos(2 * PI * it / FFT_SIZE)).toFloat() }
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        val reR = FloatArray(FFT_SIZE)
        val imR = FloatArray(FFT_SIZE)
        val bins = FFT_SIZE / 2
        var prevMag = FloatArray(bins)
        var curMag = FloatArray(bins)
        var prevVoiceMag = FloatArray(bins)
        var curVoiceMag = FloatArray(bins)
        val lowBin = max(1, (150.0 * FFT_SIZE / sampleRate).toInt()) // graves < ~150 Hz
        val kickHighBin = max(1, (200.0 * FFT_SIZE / sampleRate).toInt())
        val midLowBin = max(1, (250.0 * FFT_SIZE / sampleRate).toInt())
        val voiceLowBin = max(1, (300.0 * FFT_SIZE / sampleRate).toInt())
        val midHighBin = minOf(bins - 1, (3400.0 * FFT_SIZE / sampleRate).toInt())
        val snareLowBin = max(1, (1500.0 * FFT_SIZE / sampleRate).toInt())
        val snareHighBin = minOf(bins - 1, (7000.0 * FFT_SIZE / sampleRate).toInt())
        val fft = Fft(FFT_SIZE)

        for (f in 0 until frames) {
            val start = f * HOP_SIZE
            var sq = 0.0
            for (i in 0 until FFT_SIZE) {
                val s = primary(start + i)
                sq += s * s
                re[i] = s * window[i]
                im[i] = 0f
                if (stereo) {
                    reR[i] = right(start + i) * window[i]
                    imR[i] = 0f
                }
            }
            rms[f] = sqrt(sq / FFT_SIZE).toFloat()
            fft.transform(re, im)
            if (stereo) fft.transform(reR, imR)

            var flux = 0f
            var midFlux = 0f
            var highFlux = 0f
            var kickFlux = 0f
            var snareFlux = 0f
            var voiceFlux = 0f
            var lowE = 0f
            var centNum = 0.0
            var centDen = 0.0
            for (k in 1 until bins) {
                // Con estéreo, la magnitud «mono» es la del canal central
                // (L+R)/2: así onset/rms/luces no cambian respecto al
                // análisis mono de siempre.
                val magMid = if (stereo) {
                    val midRe = (re[k] + reR[k]) * 0.5f
                    val midIm = (im[k] + imR[k]) * 0.5f
                    sqrt(midRe * midRe + midIm * midIm)
                } else sqrt(re[k] * re[k] + im[k] * im[k])
                // Compresión logarítmica: hace el flujo menos sensible al volumen global
                val mag = ln(1f + 100f * magMid)
                curMag[k] = mag
                val d = mag - prevMag[k]
                if (d > 0) {
                    flux += d
                    // Flujo por bandas: la melodía/voz cuenta por su cuenta,
                    // no solo cuando el golpe total es fuerte.
                    if (k in midLowBin..midHighBin) midFlux += d
                    else if (k > midHighBin) highFlux += d
                    // Batería: bombo en graves y caja/charles en agudos,
                    // cada uno por su cuenta (se normalizan por separado).
                    if (k <= kickHighBin) kickFlux += d
                    if (k in snareLowBin..snareHighBin) snareFlux += d
                }
                if (stereo && k in voiceLowBin..midHighBin) {
                    // Voz estimada: magnitud del canal central (L+R)/2
                    // ponderada por dominancia central^6. Lo que suena
                    // centrado (la voz) se queda; lo panoramizado a los
                    // lados (guitarras, coros abiertos) casi desaparece.
                    // Validado contra stems Demucs: correlación 0,80.
                    val sideRe = (re[k] - reR[k]) * 0.5f
                    val sideIm = (im[k] - imR[k]) * 0.5f
                    val magSide = sqrt(sideRe * sideRe + sideIm * sideIm)
                    val center = magMid / (magMid + magSide + 1e-9f)
                    val c2 = center * center
                    val voiceMag = ln(1f + 100f * magMid * c2 * c2 * c2)
                    curVoiceMag[k] = voiceMag
                    val dv = voiceMag - prevVoiceMag[k]
                    if (dv > 0) voiceFlux += dv
                }
                if (k <= lowBin) lowE += mag
                if (k in midLowBin..midHighBin) {
                    // Centroide melódico: altura media ponderada, en octavas
                    // sobre 250 Hz (250-4000 Hz = 0-4), guardado en 0-1.
                    val w = (mag * mag).toDouble()
                    val freq = k.toDouble() * sampleRate / FFT_SIZE
                    centNum += w * (ln(freq / 250.0) / ln(2.0))
                    centDen += w
                }
            }
            onset[f] = flux
            mid[f] = midFlux
            high[f] = highFlux
            kick[f] = kickFlux
            snare[f] = snareFlux
            if (stereo) voice[f] = voiceFlux
            low[f] = lowE / lowBin
            centroid[f] = if (centDen > 0) (centNum / centDen / 4.0).toFloat().coerceIn(0f, 1f) else 0f
            val t = prevMag; prevMag = curMag; curMag = t
            val tv = prevVoiceMag; prevVoiceMag = curVoiceMag; curVoiceMag = tv
            if (f % 256 == 0) progress(f.toFloat() / frames)
        }

        onset[0] = 0f
        val meanRadius = (0.25 / (HOP_SIZE.toDouble() / sampleRate)).toInt()
        removeLocalMean(onset, meanRadius)
        removeLocalMean(mid, meanRadius)
        removeLocalMean(high, meanRadius)
        normalize(onset, 0.99)
        normalize(mid, 0.99)
        normalize(high, 0.99)
        normalize(rms, 0.98)
        normalize(low, 0.98)
        smooth(centroid, 5)
        // Batería: bombo y caja normalizados por separado (si no, el
        // bombo tapa la caja) y sumados; validado contra Demucs (0,86 de
        // coincidencia de notas en Experto+ en la canción de prueba).
        removeLocalMean(kick, meanRadius)
        removeLocalMean(snare, meanRadius)
        normalize(kick, 0.99)
        normalize(snare, 0.99)
        val drums = FloatArray(frames) { kick[it] + 0.8f * snare[it] }
        normalize(drums, 0.99)
        if (stereo) {
            voice[0] = 0f
            removeLocalMean(voice, meanRadius)
            normalize(voice, 0.99)
        }
        progress(1f)
        return AudioFeatures(
            sampleRate, HOP_SIZE, onset, rms, low, duration, mid, high, centroid, latency,
            voice, drums,
        )
    }

    /** Resta la media local y recorta a >= 0: deja solo los picos que destacan. */
    private fun removeLocalMean(x: FloatArray, radius: Int) {
        if (x.isEmpty() || radius <= 0) return
        val prefix = DoubleArray(x.size + 1)
        for (i in x.indices) prefix[i + 1] = prefix[i] + x[i]
        val out = FloatArray(x.size)
        for (i in x.indices) {
            val a = max(0, i - radius)
            val b = minOf(x.size - 1, i + radius)
            val mean = (prefix[b + 1] - prefix[a]) / (b - a + 1)
            out[i] = max(0.0, x[i] - mean).toFloat()
        }
        out.copyInto(x)
    }

    /** Media móvil simple: el centroide melódico sin saltos frame a frame. */
    private fun smooth(x: FloatArray, radius: Int) {
        if (x.isEmpty() || radius <= 0) return
        val prefix = DoubleArray(x.size + 1)
        for (i in x.indices) prefix[i + 1] = prefix[i] + x[i]
        val out = FloatArray(x.size)
        for (i in x.indices) {
            val a = max(0, i - radius)
            val b = minOf(x.size - 1, i + radius)
            out[i] = ((prefix[b + 1] - prefix[a]) / (b - a + 1)).toFloat()
        }
        out.copyInto(x)
    }

    /** Escala a [0, 1] usando un percentil alto como techo (robusto a picos sueltos). */
    fun normalize(x: FloatArray, percentile: Double) {
        if (x.isEmpty()) return
        val ceil = percentileOf(x, percentile)
        if (ceil <= 1e-9f) return
        for (i in x.indices) x[i] = (x[i] / ceil).coerceIn(0f, 1f)
    }

    fun percentileOf(x: FloatArray, p: Double): Float {
        if (x.isEmpty()) return 0f
        val sorted = x.copyOf().also { it.sort() }
        return sorted[((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)]
    }

    /**
     * Estima el BPM por autocorrelación de la curva de onsets.
     * Prefiere tempos cercanos a 120 para evitar doblar o partir por la mitad.
     */
    fun estimateBpm(features: AudioFeatures, minBpm: Double = 70.0, maxBpm: Double = 200.0): Double {
        val x = features.onset
        if (x.size < 64) return 120.0
        val fps = 1.0 / features.frameSec
        val minLag = (60.0 * fps / maxBpm).toInt().coerceAtLeast(1)
        val maxLag = (60.0 * fps / minBpm).toInt().coerceAtMost(x.size / 2)
        if (maxLag <= minLag) return 120.0

        val mean = x.average()
        val c = DoubleArray(maxLag + 2)
        for (lag in minLag..maxLag + 1) {
            if (lag >= x.size) break
            var s = 0.0
            for (i in 0 until x.size - lag) s += (x[i] - mean) * (x[i + lag] - mean)
            c[lag] = s / (x.size - lag)
        }
        var best = minLag
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            val bpm = 60.0 * fps / lag
            val prior = exp(-0.5 * sq(ln(bpm / 120.0) / ln(2.0)) / sq(0.7))
            val score = c[lag] * prior
            if (score > bestScore) { bestScore = score; best = lag }
        }
        // Interpolación parabólica para afinar el lag
        val l = best.toDouble() + if (best in (minLag + 1) until maxLag) {
            val a = c[best - 1]; val b = c[best]; val d = c[best + 1]
            val den = a - 2 * b + d
            if (den != 0.0) (0.5 * (a - d) / den).coerceIn(-0.5, 0.5) else 0.0
        } else 0.0
        return Math.round(60.0 * fps / l * 100.0) / 100.0
    }

    private fun sq(v: Double) = v * v
}

/** FFT radix-2 iterativa, in-place. */
class Fft(private val n: Int) {
    private val cosT: FloatArray
    private val sinT: FloatArray
    private val rev: IntArray

    init {
        require(n > 0 && n and (n - 1) == 0) { "El tamaño de la FFT debe ser potencia de 2" }
        cosT = FloatArray(n / 2) { cos(-2 * PI * it / n).toFloat() }
        sinT = FloatArray(n / 2) { sin(-2 * PI * it / n).toFloat() }
        val bits = Integer.numberOfTrailingZeros(n)
        rev = IntArray(n) { Integer.reverse(it) ushr (32 - bits) }
    }

    fun transform(re: FloatArray, im: FloatArray) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var i = 0
            while (i < n) {
                var k = 0
                for (j in i until i + half) {
                    val wr = cosT[k]; val wi = sinT[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr; im[j + half] = im[j] - xi
                    re[j] += xr; im[j] += xi
                    k += step
                }
                i += size
            }
            size *= 2
        }
    }
}
