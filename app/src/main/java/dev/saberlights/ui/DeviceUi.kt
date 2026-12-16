package dev.saberlights.ui

import android.os.Build
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.saberlights.core.QuestDetection

/**
 * True solo cuando la app corre en unas Meta Quest (panel 2D).
 *
 * En móvil es false y todos los ajustes de este archivo son no-op, así que la
 * interfaz del teléfono no cambia en absoluto.
 */
val LocalQuestUi = compositionLocalOf { false }

fun isQuestDevice(): Boolean = QuestDetection.isQuest(
    manufacturer = Build.MANUFACTURER,
    brand = Build.BRAND,
    model = Build.MODEL,
    device = Build.DEVICE,
    product = Build.PRODUCT,
)

/** Altura mínima mayor solo en Quest, para apuntar con el láser del mando. */
@Composable
fun Modifier.questMinHeight(quest: Dp): Modifier =
    if (LocalQuestUi.current) heightIn(min = quest) else this
