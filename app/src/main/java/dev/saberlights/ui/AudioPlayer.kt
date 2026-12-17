package dev.saberlights.ui

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Reproductor de audio sencillo con play/pausa y barra de progreso
 * deslizable para saltar a cualquier parte de la canción. Se usa en Crear
 * mapas (escuchar la canción elegida antes de crear) y en la ficha de
 * «Mis músicas». El reproductor se libera al cambiar de archivo o al salir
 * de la sección, así nunca suenan dos audios a la vez.
 */
@Composable
internal fun AudioPlayerRow(uri: Uri, caption: String? = null) {
    val context = LocalContext.current
    var playing by remember(uri) { mutableStateOf(false) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var failed by remember(uri) { mutableStateOf(false) }
    var durationMs by remember(uri) { mutableIntStateOf(0) }
    var positionMs by remember(uri) { mutableIntStateOf(0) }
    // Mientras se arrastra la barra, manda el dedo y no el reproductor.
    var scrubbing by remember(uri) { mutableStateOf<Float?>(null) }
    val player = remember(uri) { MediaPlayer() }

    DisposableEffect(uri) {
        try {
            player.setDataSource(context, uri)
            player.setOnPreparedListener {
                prepared = true
                durationMs = it.duration.coerceAtLeast(0)
            }
            player.setOnCompletionListener {
                playing = false
                positionMs = 0
                try { it.seekTo(0) } catch (e: Exception) { /* se reinicia al dar play */ }
            }
            player.setOnErrorListener { _, _, _ -> failed = true; playing = false; true }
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

    // Posición actual mientras suena (o al pausar), para mover la barra.
    LaunchedEffect(uri, playing, prepared) {
        while (prepared) {
            if (scrubbing == null) {
                try {
                    positionMs = player.currentPosition
                    if (durationMs == 0) durationMs = player.duration.coerceAtLeast(0)
                } catch (e: Exception) {
                    break
                }
            }
            if (!playing) break
            delay(250)
        }
    }

    val shownMs = scrubbing?.toInt() ?: positionMs
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    try {
                        if (playing) {
                            player.pause()
                            playing = false
                        } else if (prepared) {
                            player.start()
                            playing = true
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
                    try {
                        player.seekTo(target.coerceIn(0, durationMs))
                        positionMs = target.coerceIn(0, durationMs)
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
