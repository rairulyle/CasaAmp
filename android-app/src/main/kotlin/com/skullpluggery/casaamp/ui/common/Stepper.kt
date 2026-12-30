package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType

private val valueWidth = 64.dp
private const val REPEAT_MILLIS = 150L

/* A number between the two buttons that change it, which go on while held. */
@Composable
fun Stepper(value: String, less: String, more: String, onStep: (up: Boolean) -> Unit, modifier: Modifier = Modifier, lessModifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
        StepButton(Icons.Rounded.Remove, less, lessModifier) { onStep(false) }
        Text(
            text = value,
            style = CasaType.timecode,
            color = CasaTheme.colors.text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = valueWidth),
        )
        StepButton(Icons.Rounded.Add, more) { onStep(true) }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CasaIconButton(
    icon = icon,
    contentDescription = label,
    onClick = onClick,
    size = FieldButtonSize,
    iconSize = FieldButtonIconSize,
    modifier = modifier,
    repeatIntervalMillis = REPEAT_MILLIS,
)
