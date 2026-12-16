package dev.saberlights.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {

    @Test
    fun detectsQuest3() {
        assertTrue(
            QuestDetection.isQuest(
                manufacturer = "Oculus",
                brand = "Oculus",
                model = "Quest 3",
                device = "eureka",
                product = "eureka",
            )
        )
    }

    @Test
    fun detectsQuestByModelOrCodenameAlone() {
        assertTrue(QuestDetection.isQuest("Meta", "Meta", "Meta Quest 3S", "panther", "panther"))
        assertTrue(QuestDetection.isQuest(null, null, null, "hollywood", null))
        assertTrue(QuestDetection.isQuest(null, null, "Quest Pro", null, null))
    }

    @Test
    fun phonesAreNotQuest() {
        // S24 Ultra y otros móviles: la UI debe quedar como estaba.
        assertFalse(
            QuestDetection.isQuest(
                manufacturer = "samsung",
                brand = "samsung",
                model = "SM-S928B",
                device = "e3q",
                product = "e3qxxx",
            )
        )
        assertFalse(QuestDetection.isQuest("Google", "google", "Pixel 9", "tokay", "tokay"))
        assertFalse(QuestDetection.isQuest(null, null, null, null, null))
        // «Meta» a secas, sin pista de visor, no basta.
        assertFalse(QuestDetection.isQuest("Meta", "Meta", "Phone", "phone", "phone"))
    }
}
