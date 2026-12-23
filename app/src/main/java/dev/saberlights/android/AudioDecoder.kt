package dev.saberlights.android

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

/** Audio mono para análisis. */
class DecodedAudio(val samples: FloatArray, val sampleRate: Int)

/** Audio estéreo para análisis (ritmo de voz por canal central). */
class DecodedStereo(val left: FloatArray, val right: FloatArray, val sampleRate: Int)

/** Audio completo, PCM 16 bits entrelazado (1 o 2 canales), para codificar. */
class PcmAudio(val samples: ShortArray, val channels: Int, val sampleRate: Int) {
    val frames: Int get() = samples.size / channels
    val durationSec: Double get() = frames.toDouble() / sampleRate

    /** Versión mono para analizar; si la frecuencia es alta, la reduce a la mitad. */
    fun toAnalysisMono(): DecodedAudio {
        val n = frames
        val half = sampleRate >= 32000
        val outLen = if (half) n / 2 else n
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            if (half) {
                out[i] = (frame(2 * i) + frame(2 * i + 1)) * 0.5f
            } else {
                out[i] = frame(i)
            }
        }
        return DecodedAudio(out, if (half) sampleRate / 2 else sampleRate)
    }

    private fun frame(i: Int): Float {
        if (channels == 1) return samples[i] / 32768f
        return (samples[2 * i] + samples[2 * i + 1]) / 65536f
    }

    /**
     * Versión estéreo para analizar la voz por dominancia central; si la
     * frecuencia es alta, la reduce a la mitad igual que [toAnalysisMono].
     * Audio mono de origen: ambos canales iguales (la voz sale como la
     * banda media, sin separación posible).
     */
    fun toAnalysisStereo(): DecodedStereo {
        val n = frames
        val half = sampleRate >= 32000
        val outLen = if (half) n / 2 else n
        val left = FloatArray(outLen)
        val right = FloatArray(outLen)
        fun channel(i: Int, ch: Int): Float =
            if (channels == 1) samples[i] / 32768f else samples[2 * i + ch] / 32768f
        for (i in 0 until outLen) {
            if (half) {
                left[i] = (channel(2 * i, 0) + channel(2 * i + 1, 0)) * 0.5f
                right[i] = (channel(2 * i, 1) + channel(2 * i + 1, 1)) * 0.5f
            } else {
                left[i] = channel(i, 0)
                right[i] = channel(i, 1)
            }
        }
        return DecodedStereo(left, right, if (half) sampleRate / 2 else sampleRate)
    }
}

/**
 * Decodifica ogg/egg/mp3/m4a/wav con los decodificadores del propio Android.
 */
object AudioDecoder {

    /** Límite de seguridad: 15 minutos. */
    private const val MAX_SECONDS = 15 * 60

    /** Duración en segundos sin decodificar (para buscar la letra que encaje). */
    fun durationSec(file: File): Double {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw IllegalStateException("El archivo no contiene audio.")
            val format = extractor.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L
            if (durationUs <= 0) {
                throw IllegalStateException("No se pudo saber la duración del audio.")
            }
            return durationUs / 1_000_000.0
        } finally {
            extractor.release()
        }
    }

    /** Audio mono para análisis (lo usa la pestaña de luces). */
    fun decode(file: File, progress: (Float) -> Unit = {}): DecodedAudio = decodePcm(file, progress).toAnalysisMono()

    fun decodePcm(file: File, progress: (Float) -> Unit = {}): PcmAudio {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalStateException("El archivo no contiene audio.")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durationUs > MAX_SECONDS * 1_000_000L) {
                throw IllegalStateException("La canción es demasiado larga (máximo 15 minutos).")
            }

            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var out: ShortBuffer? = null
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = codec.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                if (durationUs > 0) progress((extractor.sampleTime.toFloat() / durationUs).coerceIn(0f, 1f))
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = codec.outputFormat
                            sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                encoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIdx >= 0 -> {
                            val outCh = minOf(channels, 2)
                            val sink = out ?: ShortBuffer(
                                // reserva aproximada según la duración, para no copiar tanto
                                if (durationUs > 0) ((durationUs / 1e6 + 1) * sampleRate * outCh).toInt() else 1 shl 20
                            ).also { out = it }
                            val buf = codec.getOutputBuffer(outIdx)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val ordered = buf.order(ByteOrder.nativeOrder())
                            if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val fb = ordered.asFloatBuffer()
                                while (fb.remaining() >= channels) {
                                    readFrame(channels, sink) { (fb.get() * 32767f).coerceIn(-32768f, 32767f).toInt() }
                                }
                            } else {
                                val sb = ordered.asShortBuffer()
                                while (sb.remaining() >= channels) {
                                    readFrame(channels, sink) { sb.get().toInt() }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        }
                    }
                }
            } finally {
                codec.stop()
                codec.release()
            }

            val sink = out ?: throw IllegalStateException("No se pudo decodificar el audio.")
            progress(1f)
            return PcmAudio(sink.toArray(), minOf(channels, 2), sampleRate)
        } finally {
            extractor.release()
        }
    }

    /** Lee un frame de `channels` canales y lo escribe como mono o estéreo (más de 2 canales se mezclan). */
    private inline fun readFrame(channels: Int, sink: ShortBuffer, next: () -> Int) {
        if (channels <= 2) {
            repeat(channels) { sink.add(next().toShort()) }
        } else {
            var l = 0; var r = 0
            for (c in 0 until channels) {
                val v = next()
                if (c % 2 == 0) l += v else r += v
            }
            val half = channels / 2
            sink.add((l / (channels - half)).toShort())
            sink.add((r / half).toShort())
        }
    }

    /** Array de shorts que crece sin copiar en cada muestra. */
    private class ShortBuffer(initial: Int) {
        private var data = ShortArray(initial.coerceAtLeast(1024))
        private var size = 0
        fun add(v: Short) {
            if (size == data.size) data = data.copyOf(data.size + data.size / 2)
            data[size++] = v
        }
        fun toArray(): ShortArray = if (size == data.size) data else data.copyOf(size)
    }
}
