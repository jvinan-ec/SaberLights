package dev.saberlights.core.map

/** Un entorno oficial del juego, con su nombre visible en la app. */
data class EnvironmentOption(val id: String, val label: String)

/**
 * Los 24 entornos oficiales que reconoce la app, en el orden en que se
 * ofrecen en los selectores: primero los clásicos de siempre y después el
 * resto. Cada uno tiene su imagen de vista previa empaquetada en
 * `assets/env/<id>.b64` (miniatura panorámica de la captura de la BSMG
 * Wiki, en base64 para que viaje como texto en el repo), para que el
 * usuario vea el fondo antes de elegirlo, también sin conexión en Quest.
 */
object EnvironmentCatalog {

    val ALL: List<EnvironmentOption> = listOf(
        EnvironmentOption("BigMirrorEnvironment", "Big Mirror"),
        EnvironmentOption("DefaultEnvironment", "The First"),
        EnvironmentOption("NiceEnvironment", "Nice"),
        EnvironmentOption("TriangleEnvironment", "Triangle"),
        EnvironmentOption("OriginsEnvironment", "Origins"),
        EnvironmentOption("KaleidoscopeEnvironment", "Kaleidoscope"),
        EnvironmentOption("MonstercatEnvironment", "Monstercat"),
        EnvironmentOption("CrabRaveEnvironment", "Crab Rave"),
        EnvironmentOption("DragonsEnvironment", "Imagine Dragons"),
        EnvironmentOption("KDAEnvironment", "K/DA"),
        EnvironmentOption("PanicEnvironment", "Panic! at the Disco"),
        EnvironmentOption("RocketEnvironment", "Rocket League"),
        EnvironmentOption("GreenDayEnvironment", "Green Day"),
        EnvironmentOption("GreenDayGrenadeEnvironment", "Green Day Grenade"),
        EnvironmentOption("TimbalandEnvironment", "Timbaland"),
        EnvironmentOption("FitBeatEnvironment", "FitBeat"),
        EnvironmentOption("LinkinParkEnvironment", "Linkin Park"),
        EnvironmentOption("BTSEnvironment", "BTS"),
        EnvironmentOption("InterscopeEnvironment", "Interscope"),
        EnvironmentOption("SkrillexEnvironment", "Skrillex"),
        EnvironmentOption("BillieEnvironment", "Billie Eilish"),
        EnvironmentOption("HalloweenEnvironment", "Spooky"),
        EnvironmentOption("GagaEnvironment", "Lady Gaga"),
        EnvironmentOption("GlassDesertEnvironment", "Glass Desert (90/360)"),
    )

    val IDS: Set<String> = ALL.map { it.id }.toSet()

    fun labelFor(id: String?): String? = ALL.firstOrNull { it.id == id }?.label

    /** Ruta de la miniatura de vista previa dentro de assets. */
    fun previewAsset(id: String): String = "env/$id.b64"
}
