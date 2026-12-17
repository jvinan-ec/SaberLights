package dev.saberlights.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.saberlights.core.TransferAlerts
import dev.saberlights.ui.MainActivity

/**
 * Avisos del sistema y sonido en la app cuando un mapa se envía o se recibe
 * por WiFi. Dos canales de importancia alta: uno con el sonido de
 * notificación del sistema y otro silencioso (el sonido de un canal no se
 * puede cambiar una vez creado, por eso son dos). Además suena un tono breve
 * dentro de la app, para oírlo aunque la notificación pase desapercibida,
 * por ejemplo en el panel 2D de las Quest.
 *
 * Se respeta el sistema: si el móvil está en silencio/vibración o en
 * «No molestar», el tono en la app no suena y la notificación sigue las
 * reglas del sistema. En Quest (Horizon OS) las notificaciones de apps 2D
 * pueden no mostrarse como en un móvil; el aviso en pantalla y el tono en
 * la app son la garantía, la notificación es un extra cuando el sistema
 * la permite.
 */
object TransferNotifier {

    private const val PREFS = "saberlights"
    private const val KEY_NOTIFICATIONS = "wifiNotifications"
    private const val KEY_SOUND = "wifiNotificationSound"
    private const val CHANNEL_SOUND = "wifi_transfer_sound"
    private const val CHANNEL_SILENT = "wifi_transfer_silent"

    fun settings(context: Context): TransferAlerts.Settings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return TransferAlerts.Settings(
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
        )
    }

    fun setNotificationsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply()
    }

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SOUND, enabled).apply()
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun shouldRequestPermission(context: Context, alreadyAskedThisSession: Boolean): Boolean =
        TransferAlerts.shouldRequestPermission(
            sdkInt = Build.VERSION.SDK_INT,
            settings = settings(context),
            alreadyGranted = hasPermission(context),
            alreadyAskedThisSession = alreadyAskedThisSession,
        )

    /** Muestra la notificación (si toca y hay permiso) y suena el tono en la app. */
    fun alert(context: Context, alert: TransferAlerts.Alert) {
        if (alert.showNotification && hasPermission(context)) {
            runCatching { showNotification(context, alert) }
        }
        if (alert.tone != TransferAlerts.Tone.NONE) {
            runCatching { playTone(context, alert.tone) }
        }
    }

    private fun showNotification(context: Context, alert: TransferAlerts.Alert) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val withSound = alert.tone != TransferAlerts.Tone.NONE
        val channelId = if (withSound) CHANNEL_SOUND else CHANNEL_SILENT
        if (manager.getNotificationChannel(channelId) == null) {
            val channel = NotificationChannel(
                channelId,
                if (withSound) "Mapas por WiFi (con sonido)" else "Mapas por WiFi (sin sonido)",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Avisos cuando un mapa se envía a las Quest o se recibe e instala."
                if (withSound) {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    setSound(
                        uri,
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                } else {
                    setSound(null, null)
                }
            }
            manager.createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            context,
            alert.notificationId,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(
                if (alert.tone == TransferAlerts.Tone.ERROR) {
                    android.R.drawable.stat_notify_error
                } else {
                    android.R.drawable.stat_sys_download_done
                }
            )
            .setContentTitle(alert.title)
            .setContentText(alert.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .build()
        NotificationManagerCompat.from(context).notify(alert.notificationId, notification)
    }

    private fun playTone(context: Context, tone: TransferAlerts.Tone) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        // Silencio, vibración o «No molestar»: no sonar por encima del sistema.
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager != null &&
            manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        ) {
            return
        }
        val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        val (toneType, durationMs) = when (tone) {
            TransferAlerts.Tone.SUCCESS -> ToneGenerator.TONE_PROP_BEEP2 to 450
            TransferAlerts.Tone.ERROR -> ToneGenerator.TONE_PROP_NACK to 450
            TransferAlerts.Tone.NONE -> return
        }
        // Pequeña espera para no pisar el sonido de la notificación del sistema.
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { generator.startTone(toneType, durationMs) }
            Handler(Looper.getMainLooper()).postDelayed(
                { runCatching { generator.release() } },
                durationMs + 200L,
            )
        }, 350)
    }
}
