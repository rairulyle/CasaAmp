package com.skullpluggery.casaamp.ui.common

import android.annotation.SuppressLint
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.fontscaling.FontScaleConverterFactory

/* Text as Android enlarges it: small sizes by the whole scale, large ones by less. */
@SuppressLint("RestrictedApi")
internal class SystemText(override val fontScale: Float) : Density {
    override val density = 1f
    private val converter = FontScaleConverterFactory.forScale(fontScale)
    override fun TextUnit.toDp(): Dp = (converter?.convertSpToDp(value) ?: (value * fontScale)).dp
}
