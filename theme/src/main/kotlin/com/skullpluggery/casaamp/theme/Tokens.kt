package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object CasaType {
    val hero = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.SemiBold)
    val lyric = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    val trackTitle = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    val screenTitle = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold)
    val rowTitle = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
    val caption = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val small = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
    val message = TextStyle(fontSize = 14.sp, lineHeight = 16.sp)
    val timecode = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum")
    val badge = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
}

object CasaSpace {
    val edgeHorizontal = 48.dp
    val edgeVertical = 27.dp
    val small = 8.dp
    val control = 12.dp
    val medium = 16.dp
    val large = 24.dp
    val focusRingWidth = 3.dp
    val focusRingGap = 2.dp
    val hairline = 1.dp
}

/* The line around the lyrics card and the sheets: a little of the text's own color, over whatever they are made of. */
object SoftOutline {
    val width = 1.15.dp
    private const val ALPHA = 0.08f

    fun color(text: Color, strength: Float = 1f): Color = text.copy(alpha = ALPHA * strength)
}
