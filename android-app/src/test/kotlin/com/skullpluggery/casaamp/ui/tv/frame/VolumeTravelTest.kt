package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals

class VolumeTravelTest {
    private val window = Size(1000f, 2000f)
    private val line = Rect(Offset(200f, 1500f), Size(400f, 100f))
    private val compact = Rect(Offset(100f, 1700f), Size(800f, 150f))

    @Test
    fun theLineIsOnTheContainerThatStillGrows() {
        assertEquals(line, onSheet(line, compact, window, open = 1f))
        assertEquals(Rect(Offset(50f + 360f - 200f, 850f + 1395f - 50f), Size(400f, 100f)), onSheet(line, compact, window, open = 0.5f))
    }

    @Test
    fun theLineComesUpWithASheetThatIsWhole() = assertEquals(line.translate(0f, 1000f), onSheet(line, compact = null, window, open = 0.5f))
}
