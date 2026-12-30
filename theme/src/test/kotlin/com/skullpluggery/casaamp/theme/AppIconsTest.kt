package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val PHONE = 1.5f
private const val TELEVISION = 2f

class AppIconsTest {
    @Test
    fun everyIconIsDrawnOnTheGridOfTwentyFour() = AppIcons.all.forEach { icon ->
        listOf(PHONE, TELEVISION).map(icon::image).forEach { image ->
            assertEquals(24f to 24f, image.viewportWidth to image.viewportHeight, icon.name)
            assertEquals(24.dp to 24.dp, image.defaultWidth to image.defaultHeight, icon.name)
            assertTrue(image.paths().isNotEmpty() && image.paths().all { it.pathData.size > 1 }, icon.name)
            assertTrue(image.paths().all { it.fill != null || it.stroke != null }, icon.name)
        }
    }

    @Test
    fun theIconsAreThoseOfTheManifest() {
        val roles = File("icons/solar/manifest.txt").readLines()
            .filterNot { it.isBlank() || it.startsWith("#") || it.startsWith("ic_") }
            .map { it.substringBefore(" |") }
        assertEquals(roles, AppIcons.all.map { it.name })
    }

    @Test
    fun aTelevisionDrawsTheLinesThicker() {
        assertEquals(TELEVISION, iconStroke(television = true))
        assertEquals(PHONE, iconStroke(television = false))
        assertEquals(listOf(PHONE, PHONE), AppIcons.Home.image(PHONE).paths().map { it.strokeLineWidth })
        assertEquals(listOf(TELEVISION, TELEVISION), AppIcons.Home.image(TELEVISION).paths().map { it.strokeLineWidth })
    }

    @Test
    fun aLineThatIsAnOutlineGetsTheDifferenceAroundIt() {
        val outlined = { stroke: Float -> AppIcons.SleepTimer.image(stroke).paths().single { it.fill != null } }
        assertEquals(null, outlined(PHONE).stroke)
        assertEquals(TELEVISION - PHONE, outlined(TELEVISION).strokeLineWidth)
    }

    @Test
    fun aBoldIconIsTheSameOnEveryDevice() = AppIcons.all.filterNot { it.linear }.forEach { icon ->
        assertSame(icon.image(PHONE), icon.image(TELEVISION), icon.name)
    }

    @Test
    fun anIconIsDrawnOnceForEachThickness() = assertSame(AppIcons.Home.image(PHONE), AppIcons.Home.image(PHONE))

    private fun ImageVector.paths(): List<VectorPath> = root.flatMap { it.paths() }

    private fun VectorNode.paths(): List<VectorPath> = when (this) {
        is VectorGroup -> flatMap { it.paths() }
        is VectorPath -> listOf(this)
    }
}
