package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.PlayerGrows
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheet
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheetHost
import com.skullpluggery.casaamp.ui.tv.frame.barWithPlayer
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

class VolumeWithSheetTest {
    @get:Rule
    val rule = screenRule()

    private val bedroom = VolumeTarget("bedroom", "Bedroom", followers = 0, grouped = false, level = 40, muted = false, canMute = true)
    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private lateinit var sheet: PlayerSheet

    private fun volumeSeen(): Rect = rule.onNode(slider).fetchSemanticsNode().boundsInRoot

    private fun heldAt(open: Float): Rect {
        rule.runOnUiThread { sheet.pullOut(1f - open - sheet.offset) }
        rule.frames(4)
        assertEquals(open, 1f - sheet.offset, 0.001f)
        return volumeSeen()
    }

    @Test
    fun theVolumeIsWhereTheHeldSheetHasItAndGoesBackWithIt() {
        rule.show {
            val scope = rememberCoroutineScope()
            sheet = remember { PlayerSheet(open = false, scope) }
            PlayerGrows(sheet, previewNowPlaying) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.align(Alignment.BottomCenter).width(240.dp).height(56.dp).barWithPlayer(sheet, hasPlayer = true))
                    PlayerSheetHost(sheet, panelOpen = { false }) {
                        Box(modifier = Modifier.fillMaxSize().padding(top = 40.dp)) {
                            SpeakerAndVolume(bedroom, bar = 96.dp, onMove = { _, _ -> }, onMute = {}) { glyph -> SpeakerLine("Bedroom", available = true, onClick = {}, glyph = glyph) }
                        }
                    }
                }
            }
        }
        rule.runOnUiThread { sheet.taken(height = 1f) }
        rule.frames(4)
        val opening = listOf(0.25f, 0.5f, 0.75f).map(::heldAt)
        assertTrue(opening.zipWithNext().all { (before, after) -> after.top < before.top && after.width > before.width }, "$opening")
        assertEquals(opening.reversed().drop(1), listOf(0.5f, 0.25f).map(::heldAt))
    }
}
