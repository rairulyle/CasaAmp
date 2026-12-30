package com.skullpluggery.casaamp.ui.common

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
import com.skullpluggery.casaamp.theme.CasaMotion

/* Words that change in their place: the new ones rise into it while the old ones leave upward. */
internal fun <S> AnimatedContentTransitionScope<S>.wordsChange(motion: Boolean): ContentTransform =
    if (!motion) {
        (EnterTransition.None togetherWith ExitTransition.None).using(null)
    } else {
        (slideInVertically(CasaMotion.wordsRise) { it / 3 } + fadeIn(CasaMotion.wordsCome))
            .togetherWith(slideOutVertically(CasaMotion.wordsLeave) { -it / 3 } + fadeOut(CasaMotion.wordsGo))
            .using(SizeTransform(clip = false))
    }
