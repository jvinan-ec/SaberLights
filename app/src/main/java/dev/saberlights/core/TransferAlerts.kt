package dev.saberlights.core

/**
 * Lógica pura de los avisos de envío/recepción por WiFi: qué notificación
 * toca en cada lado y con qué sonido. Sin Android, para poder probarla.
 */
object TransferAlerts {

    enum class Side { SENT, RECEIVED }
    enum class Outcome { SUCCESS, FAILURE }
    enum class Tone { NONE, SUCCESS, ERROR }

    data class Settings(
        val notificationsEnabled: Boolean = true,
        val soundEnabled: Boolean = true,
    )

    data class Alert(
        val title: String,
        val body: String,
        val showNotification: Boolean,
        val tone: Tone,
        /** Id estable por lado/resultado: un aviso nuevo sustituye al anterior igual. */
        val notificationId: Int,
    )

    fun decide(
        side: Side,
        outcome: Outcome,
        settings: Settings,
        songTitle: String? = null,
        artist: String? = null,
        errorMessage: String? = null,
    ): Alert {
        val title = when (side to outcome) {
            Side.SENT to Outcome.SUCCESS -> "Mapa instalado en tus Quest"
            Side.RECEIVED to Outcome.SUCCESS -> "Mapa recibido e instalado"
            Side.SENT to Outcome.FAILURE -> "No se pudo enviar el mapa"
            else -> "No se pudo instalar el mapa recibido"
        }
        val song = songTitle?.trim().orEmpty()
        val by = artist?.trim().orEmpty()
        val body = when {
            outcome == Outcome.SUCCESS && song.isNotEmpty() && by.isNotEmpty() ->
                "«$song» de $by ya está en CustomLevels, listo para jugar."
            outcome == Outcome.SUCCESS && song.isNotEmpty() ->
                "«$song» ya está en CustomLevels, listo para jugar."
            outcome == Outcome.SUCCESS ->
                "El mapa ya está en CustomLevels, listo para jugar."
            !errorMessage.isNullOrBlank() -> errorMessage.trim()
            side == Side.SENT -> "Revisa que las Quest estén en la misma WiFi con «Recibir mapas» abierto."
            else -> "El mapa no se instaló. Revisa la carpeta CustomLevels en Ajustes."
        }
        return Alert(
            title = title,
            body = body,
            showNotification = settings.notificationsEnabled,
            tone = when {
                !settings.soundEnabled -> Tone.NONE
                outcome == Outcome.SUCCESS -> Tone.SUCCESS
                else -> Tone.ERROR
            },
            notificationId = when (side to outcome) {
                Side.SENT to Outcome.SUCCESS -> 1501
                Side.SENT to Outcome.FAILURE -> 1502
                Side.RECEIVED to Outcome.SUCCESS -> 1503
                else -> 1504
            },
        )
    }

    /**
     * Si toca pedir el permiso de notificaciones (Android 13+): solo si los
     * avisos están activados, aún no está concedido y no se ha pedido ya en
     * esta sesión. Si se deniega, la app sigue con avisos en pantalla y
     * sonido en la app.
     */
    fun shouldRequestPermission(
        sdkInt: Int,
        settings: Settings,
        alreadyGranted: Boolean,
        alreadyAskedThisSession: Boolean,
    ): Boolean =
        sdkInt >= 33 && settings.notificationsEnabled && !alreadyGranted && !alreadyAskedThisSession
}
