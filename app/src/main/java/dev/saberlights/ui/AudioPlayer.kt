package dev.saberlights.ui

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Reproductor de audio sencillo con play/pausa y barra de progreso
 * deslizable para saltar a cualquier parte de la canción. Se usa en Crear
 * mapas (escuchar la canción elegida antes de crear), en la ficha de
 * «Mis músicas» y en la lista de «Música». El reproductor se libera al
 * cambiar de archivo o al salir de la sección, así nunca suenan dos audios
 * a la vez.
 *
 * Con [autoPlay] la canción empieza a sonar en cuanto está preparada, sin
 * pulsar ningún botón: es el comportamiento de la lista de «Música» al
 * tocar una canción. En Crear y en la ficha no se usa, para que el audio
 * no arranque por sorpresa al elegir un archivo o abrir una canción a
 * modificar. [toggleSignal] permite pausar/reanudar desde fuera (tocar de
 * nuevo la canción ya seleccionada en la lista) sin reiniciarla.
 */
@Composable
internal fun AudioPlayerRow(
    uri: Uri,
    caption: String? = null,
    autoPlay: Boolean = false,
    toggleSignal: Int = 0,
    /** Posición actual en ms, para marcar inicio/fin del recorte en Crear. */
    onPositionChanged: ((Int) -> Unit)? = null,
    /**
     * Escuchar solo un trozo: al cambiar [segmentSignal] salta a
     * [segmentStartMs], reproduce y se para al llegar a [segmentEndMs].
     */
    segmentStartMs: Int = 0,
    segmentEndMs: Int = 0,
    segmentSignal: Int = 0,
    /** Aspecto de la imagen de referencia: onda azul/violeta y botón pastilla. */
    waveform: Boolean = false,
) {
    val context = LocalContext.current
    var playing by remember(uri) { mutableStateOf(false) }
    // Intención de reproducción: con autoplay nace en true y el audio
    // arranca solo al prepararse; pausar/reanudar la cambia.
    var wantPlaying by remember(uri) { mutableStateOf(autoPlay) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var failed by remember(uri) { mutableStateOf(false) }
    var durationMs by remember(uri) { mutableIntStateOf(0) }
    var positionMs by remember(uri) { mutableIntStateOf(0) }
    // Mientras se arrastra la barra, manda el dedo y no el reproductor.
    var scrubbing by remember(uri) { mutableStateOf<Float?>(null) }
    // Fin del trozo que se está escuchando; null = reproducción normal.
    var stopAtMs by remember(uri) { mutableStateOf<Int?>(null) }
    val player = remember(uri) { MediaPlayer() }

    DisposableEffect(uri) {
        try {
            player.setDataSource(context, uri)
            player.setOnPreparedListener {
                prepared = true
                durationMs = it.duration.coerceAtLeast(0)
                if (wantPlaying) {
                    try {
                        it.start()
                        playing = true
                    } catch (e: Exception) {
                        failed = true
                        playing = false
                    }
                }
            }
            player.setOnCompletionListener {
                playing = false
                wantPlaying = false
                positionMs = 0
                try { it.seekTo(0) } catch (e: Exception) { /* se reinicia al dar play */ }
            }
            player.setOnErrorListener { _, _, _ -> failed = true; playing = false; wantPlaying = false; true }
            player.prepareAsync()
        } catch (e: Exception) {
            failed = true
        }
        onDispose {
            try {
                player.stop()
            } catch (e: Exception) {
                // Ya estaba parado o sin preparar: se libera igual.
            }
            player.release()
        }
    }

    // Tocar de nuevo la canción seleccionada pausa/reanuda sin reiniciar.
    var handledToggle by remember(uri) { mutableIntStateOf(toggleSignal) }
    LaunchedEffect(toggleSignal) {
        if (toggleSignal == handledToggle) return@LaunchedEffect
        handledToggle = toggleSignal
        wantPlaying = !wantPlaying
        if (prepared && !failed) {
            try {
                if (wantPlaying) {
                    player.start()
                    playing = true
                } else {
                    player.pause()
                    playing = false
                }
            } catch (e: Exception) {
                failed = true
                playing = false
            }
        }
    }

    // Escuchar el recorte: saltar al inicio, sonar y parar al final del trozo.
    var handledSegment by remember(uri) { mutableIntStateOf(segmentSignal) }
    LaunchedEffect(segmentSignal) {
        if (segmentSignal == handledSegment) return@LaunchedEffect
        handledSegment = segmentSignal
        if (prepared && !failed && segmentEndMs > segmentStartMs) {
            try {
                player.seekTo(segmentStartMs.coerceIn(0, durationMs))
                positionMs = segmentStartMs
                stopAtMs = segmentEndMs
                wantPlaying = true
                player.start()
                playing = true
            } catch (e: Exception) {
                failed = true
                playing = false
                stopAtMs = null
            }
        }
    }

    // Posición actual mientras suena (o al pausar), para mover la barra.
    LaunchedEffect(uri, playing, prepared) {
        while (prepared) {
            if (scrubbing == null) {
                try {
                    positionMs = player.currentPosition
                    if (durationMs == 0) durationMs = player.duration.coerceAtLeast(0)
                    onPositionChanged?.invoke(positionMs)
                    val stopAt = stopAtMs
                    if (playing && stopAt != null && positionMs >= stopAt) {
                        player.pause()
                        playing = false
                        wantPlaying = false
                        stopAtMs = null
                        player.seekTo(stopAt.coerceIn(0, durationMs))
                        positionMs = stopAt
                    }
                } catch (e: Exception) {
                    break
                }
            }
            if (!playing) break
            delay(if (stopAtMs != null) 100 else 250)
        }
    }

    val shownMs = scrubbing?.toInt() ?: positionMs
    if (waveform) {
        val progress = if (durationMs > 0) shownMs.toFloat() / durationMs else 0f
        fun seekFraction(f: Float) {
            if (prepared && durationMs > 0) {
                stopAtMs = null
                val target = (f.coerceIn(0f, 1f) * durationMs).toInt()
                try {
                    player.seekTo(target); positionMs = target
                    onPositionChanged?.invoke(positionMs)
                } catch (e: Exception) { failed = true }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Canvas(
                Modifier.weight(1f).height(46.dp)
                    .pointerInput(durationMs) {
                        detectTapGestures { seekFraction(it.x / size.width) }
                    }
                    .pointerInput(durationMs) {
                        detectDragGestures { change, _ -> seekFraction(change.position.x / size.width) }
                    }
            ) {
                val bars = 42
                val gap = size.width / bars
                val barW = gap * 0.42f
                for (i in 0 until bars) {
                    // Onda decorativa determinista, como la de la imagen.
                    val hFrac = 0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(i * 1.7f) * kotlin.math.cos(i * 0.63f))
                    val h = size.height * hFrac
                    val played = i.toFloat() / bars <= progress
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            if (played) listOf(Color(0xFF7C8CFF), Color(0xFF4D6BFF))
                            else listOf(Color(0xFF5A6FA8), Color(0xFF3D4E7D))
                        ),
                        topLeft = Offset(i * gap + (gap - barW) / 2, (size.height - h) / 2),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2, barW / 2),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            val shape = RoundedCornerShape(50)
            Box(
                Modifier.clip(shape)
                    .background(Color(0xFF232E52))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
                    .clickable(enabled = prepared && !failed) {
                        try {
                            stopAtMs = null
                            if (playing) { player.pause(); playing = false; wantPlaying = false }
                            else if (prepared) { player.start(); playing = true; wantPlaying = true }
                        } catch (e: Exception) { failed = true }
                    }
                    .questMinHeight(if (LocalQuestUi.current) 60.dp else 44.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when {
                        failed -> "Sin audio"
                        !prepared -> "…"
                        playing -> "⏸ Pausa"
                        else -> "▶ Escuchar"
                    },
                    color = Color.White, fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            "${fmtTime(shownMs)} / ${fmtTime(durationMs)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    try {
                        stopAtMs = null
                        if (playing) {
                            player.pause()
                            playing = false
                            wantPlaying = false
                        } else if (prepared) {
                            player.start()
                            playing = true
                            wantPlaying = true
                        }
                    } catch (e: Exception) {
                        failed = true
                    }
                },
                enabled = prepared && !failed,
                modifier = Modifier.questMinHeight(56.dp),
            ) {
                Text(
                    when {
                        failed -> "No se pudo reproducir"
                        !prepared -> "Preparando audio…"
                        playing -> "⏸ Pausa"
                        else -> "▶ Escuchar"
                    }
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "${fmtTime(shownMs)} / ${fmtTime(durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = shownMs.toFloat(),
            onValueChange = { scrubbing = it },
            onValueChangeFinished = {
                val target = scrubbing?.toInt()
                scrubbing = null
                if (target != null && prepared) {
                    stopAtMs = null
                    try {
                        player.seekTo(target.coerceIn(0, durationMs))
                        positionMs = target.coerceIn(0, durationMs)
                        onPositionChanged?.invoke(positionMs)
                    } catch (e: Exception) {
                        failed = true
                    }
                }
            },
            valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
            enabled = prepared && !failed && durationMs > 0,
            modifier = Modifier.fillMaxWidth().questMinHeight(56.dp),
        )
        if (caption != null) {
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

private fun fmtTime(ms: Int): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
