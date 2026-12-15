package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object CasaColors {
    val background = Color(0xFF0B0B0F)
    val glass = Color.White.copy(alpha = 0.08f)
    val glassFocused = Color.White.copy(alpha = 0.16f)
    val text = Color.White
    val textSecondary = Color.White.copy(alpha = 0.70f)
    val textTertiary = Color.White.copy(alpha = 0.45f)
    val focusRing = Color.White
    val track = Color.White.copy(alpha = 0.25f)
    val playing = Color(0xFF5BD68A)
    val error = Color(0xFFFF8A80)
    val scrim = Color.Black.copy(alpha = 0.55f)
    val panel = Color(0xFF17171D)
    val glassTint = Color.Black.copy(alpha = 0.40f)
    val glassFallback = panel
    val glassEdge = Color.White.copy(alpha = 0.12f)
    val controlGlassTint = Color.White.copy(alpha = 0.04f)
    val controlGlassFallback = Color.Black.copy(alpha = 0.20f)
    val textShade = Color.Black.copy(alpha = 0.7f)
    val vinyl = Color(0xFF111114)
    val vinylLabel = Color(0xFF2B2B32)
    val metal = Color(0xFFD2D2D7)
    val metalShadow = Color(0xFF7C7C84)
    val metalDark = Color(0xFF26262B)
}

object CasaType {
    val hero = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.SemiBold)
    val trackTitle = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
    val screenTitle = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold)
    val rowTitle = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
    val caption = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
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
    val hairline = 1.dp
    val cardShape = RoundedCornerShape(8.dp)
    val largeArtShape = RoundedCornerShape(16.dp)
    val panelShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    val pillShape = CircleShape
}
