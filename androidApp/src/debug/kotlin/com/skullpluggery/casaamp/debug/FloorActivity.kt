package com.skullpluggery.casaamp.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import kotlinx.coroutines.delay

/* The graphics floor of the box: a frame every vsync that draws one opaque colour (`color`), or the baked
   artwork backdrop with no artwork (`backdrop`), plus a one-pixel mark that moves so every frame is new.
   It closes itself after the given seconds. */
class FloorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val backdrop = intent.getStringExtra(MODE) == BACKDROP
        val seconds = intent.getIntExtra(SECONDS, DEFAULT_SECONDS)
        setContent {
            LaunchedEffect(Unit) {
                delay(seconds * 1_000L)
                finish()
            }
            if (backdrop) {
                CasaTheme(spec = Themes.vinyl, artUrl = null, reduceEffects = true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ThemedBackdrop(browsing = false)
                        MovingMark()
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) { MovingMark() }
            }
        }
    }

    companion object {
        const val MODE = "mode"
        const val SECONDS = "seconds"
        const val COLOR = "color"
        const val BACKDROP = "backdrop"
        const val DEFAULT_SECONDS = 10
    }
}

@Composable
private fun MovingMark() {
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame.longValue++ }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(Color.White, topLeft = Offset((frame.longValue % size.width.toLong()).toFloat(), size.height / 2), size = Size(1f, 1f))
    }
}
