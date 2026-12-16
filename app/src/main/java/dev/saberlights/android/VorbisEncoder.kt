package dev.saberlights.android

import java.io.OutputStream

/** Codificador Ogg Vorbis nativo (libvorbis compilada dentro de la app). */
object VorbisEncoder {

    init {
        System.loadLibrary("saberogg")
    }

    @JvmStatic private external fun nativeCreate(channels: Int, sampleRate: Int, quality: Float): Long
    @JvmStatic private external fun nativeWrite(handle: Long, pcm: ShortArray, offsetFrames: Int, frames: Int, channels: Int): ByteArray?
    @JvmStatic private external fun nativeWriteSilence(handle: Long, frames: Int, channels: Int): ByteArray?
    @JvmStatic private external fun nativeFinish(handle: Long): ByteArray?
    @JvmStatic private external fun nativeDestroy(handle: Long)

    /**
     * Codifica PCM entrelazado a .ogg.
     * @param leadingSilenceFrames muestras de silencio (por canal) que se añaden al principio
     * @param quality calidad Vorbis de -0.1 a 1.0 (0.5 ≈ 160 kbps)
     */
    fun encode(
        pcm: PcmAudio,
        out: OutputStream,
        leadingSilenceFrames: Int = 0,
        quality: Float = 0.5f,
        progress: (Float) -> Unit = {},
    ) {
        val ch = pcm.channels
        val handle = nativeCreate(ch, pcm.sampleRate, quality)
        check(handle != 0L) { "No se pudo iniciar el codificador OGG." }
        try {
            if (leadingSilenceFrames > 0) {
                out.write(nativeWriteSilence(handle, leadingSilenceFrames, ch) ?: error("Error codificando el audio."))
            }
            val total = pcm.frames
            val chunk = 8192
            var done = 0
            while (done < total) {
                val n = minOf(chunk, total - done)
                out.write(nativeWrite(handle, pcm.samples, done, n, ch) ?: error("Error codificando el audio."))
                done += n
                if ((done / chunk) % 16 == 0) progress(done.toFloat() / total)
            }
            out.write(nativeFinish(handle) ?: error("Error cerrando el archivo OGG."))
            progress(1f)
        } finally {
            nativeDestroy(handle)
        }
    }
}
