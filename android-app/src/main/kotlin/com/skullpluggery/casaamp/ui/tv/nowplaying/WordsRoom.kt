package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/* How high the title and the names under it stand, in pixels. The buttons stand right over them, so another title moves these,
   and never while a finger may be about to press one again: until then the title keeps to the room it finds. */
@Stable
internal class WordsRoom {
    /* What they want, and what is shown of it; `around` is what stands with them, such as the quality. */
    var wanted by mutableIntStateOf(0)
    var shown by mutableIntStateOf(0)
    var around by mutableIntStateOf(0)
    private val room = Animatable(0f)
    private var opens by mutableStateOf(true)

    val now: Int get() = if (room.value == 0f) wanted else room.value.roundToInt()
    val height: Int get() = around + now
    val isShort: Boolean get() = !opens && wanted > now

    suspend fun follow(mayMove: suspend () -> Unit, motion: () -> Boolean) = snapshotFlow { wanted }.collectLatest { wants ->
        if (wants == 0) return@collectLatest
        if (room.value != 0f && wants != room.value.roundToInt()) mayMove()
        opens = true
        if (room.value == 0f || !motion()) room.snapTo(wants.toFloat()) else room.animateTo(wants.toFloat(), CasaMotion.cardMakesRoom)
        opens = false
    }
}

/* `follows` is whether the buttons stand elsewhere over a longer title. */
@Composable
internal fun rememberWordsRoom(follows: Boolean): WordsRoom {
    val controls = LocalPlayerControls.current
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    val room = remember { WordsRoom() }
    LaunchedEffect(room, controls, follows) { room.follow(mayMove = { if (follows) controls?.leftAlone() }, motion = { motion }) }
    return room
}
