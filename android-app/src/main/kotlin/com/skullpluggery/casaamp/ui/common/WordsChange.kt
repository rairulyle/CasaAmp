package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects

/* A text on its own that changes in its place, as another value is chosen or something is said about it. */
@Composable
fun ChangingText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
) {
    val motion = LocalEffects.current.motion
    AnimatedContent(targetState = text, modifier = modifier, transitionSpec = { wordsChange(motion) }, label = "changingText") { shown ->
        Text(text = shown, style = style, color = color, minLines = minLines, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/* Words that change in their place: the new ones rise into it while the old ones leave upward. */
internal fun <S> AnimatedContentTransitionScope<S>.wordsChange(motion: Boolean): ContentTransform =
    if (!motion) {
        (EnterTransition.None togetherWith ExitTransition.None).using(null)
    } else {
        (slideInVertically(CasaMotion.wordsRise) { it / 3 } + fadeIn(CasaMotion.wordsCome))
            .togetherWith(slideOutVertically(CasaMotion.wordsLeave) { -it / 3 } + fadeOut(CasaMotion.wordsGo))
            .using(SizeTransform(clip = false))
    }
