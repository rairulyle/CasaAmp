package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects

private val valueWidth = 64.dp

/* With a value that is not longer than usual. */
val StepperWidth = FieldButtonSize * 2 + CasaSpace.small * 2 + valueWidth
private const val REPEAT_MILLIS = 150L

/* A number between the two buttons that change it, which go on while held. */
@Composable
fun Stepper(value: String, less: String, more: String, onStep: (up: Boolean) -> Unit, modifier: Modifier = Modifier, lessModifier: Modifier = Modifier, valueStyle: TextStyle = CasaType.timecode) {
    val motion = LocalEffects.current.motion
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
        StepButton(AppIcons.Remove, less, lessModifier) { onStep(false) }
        AnimatedContent(targetState = value, transitionSpec = { wordsChange(motion) }, label = "stepperValue") { shown ->
            Text(
                text = shown,
                style = valueStyle,
                color = CasaTheme.colors.text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = valueWidth),
            )
        }
        StepButton(AppIcons.Add, more) { onStep(true) }
    }
}

@Composable
private fun StepButton(icon: AppIcon, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CasaIconButton(
    icon = icon,
    contentDescription = label,
    onClick = onClick,
    size = FieldButtonSize,
    iconSize = FieldButtonIconSize,
    modifier = modifier,
    repeatIntervalMillis = REPEAT_MILLIS,
)
