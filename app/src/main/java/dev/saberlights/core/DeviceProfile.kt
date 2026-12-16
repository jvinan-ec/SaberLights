package dev.saberlights.core

/**
 * Detección de Meta Quest a partir de los campos de `android.os.Build`.
 *
 * Es lógica pura (sin Android) para poder probarla en el PC. La usa la UI para
 * agrandar los objetivos en el panel 2D de las gafas; en un móvil devuelve
 * false y la interfaz queda exactamente como estaba.
 */
object QuestDetection {

    // Nombres en clave conocidos de la familia Quest (Build.DEVICE / PRODUCT).
    private val QUEST_CODENAMES = setOf(
        "hollywood", // Quest 2
        "eureka", // Quest 3
        "panther", // Quest 3S
        "seacliff", // Quest Pro
        "cambria", // Quest Pro (nombre del proyecto)
        "monterey", // Quest 1
        "pacific", // Quest 1 (variante)
    )

    fun isQuest(
        manufacturer: String?,
        brand: String?,
        model: String?,
        device: String?,
        product: String?,
    ): Boolean {
        val maker = manufacturer.orEmpty().trim().lowercase()
        val brandName = brand.orEmpty().trim().lowercase()
        // Oculus solo fabricó visores: si el fabricante o la marca es Oculus, es Quest.
        if (maker == "oculus" || brandName == "oculus") return true

        val fields = listOf(model, device, product)
            .map { it.orEmpty().trim().lowercase() }
        if (fields.any { "quest" in it }) return true
        if (fields.any { it in QUEST_CODENAMES }) return true

        // Meta como fabricante no basta por sí solo (podría ser otro dispositivo):
        // exigimos además una pista de visor en modelo/dispositivo/producto.
        return (maker == "meta" || brandName == "meta") &&
            fields.any { it.contains("oculus") || it.contains("vr") }
    }
}
