package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType

private val markSize = 14.sp
private val markShape = RoundedCornerShape(3.dp)
private val markLetter = CasaType.badge.copy(fontSize = 9.sp, lineHeight = 14.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold)

/* Stands right after a title, for an item that `isExplicit`; a quality badge comes after it, at the end of its row. */
@Composable
fun ExplicitMark(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.item_explicit)
    Box(
        modifier = modifier
            .size(with(LocalDensity.current) { markSize.toDp() })
            .background(CasaTheme.colors.fillFocused, markShape)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "E", style = markLetter, color = CasaTheme.colors.textSecondary)
    }
}
