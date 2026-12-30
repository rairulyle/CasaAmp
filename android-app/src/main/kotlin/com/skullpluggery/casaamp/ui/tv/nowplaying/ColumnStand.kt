package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* Where the parts of the player's column begin, down from the window's top, and how far the text is moved aside. */
internal data class ColumnPlaces(val buttons: Dp, val words: Dp, val playback: Dp, val card: Dp, val aside: Dp = 0.dp)

internal fun lerp(from: ColumnPlaces, to: ColumnPlaces, t: Float) = ColumnPlaces(
    buttons = lerp(from.buttons, to.buttons, t),
    words = lerp(from.words, to.words, t),
    playback = lerp(from.playback, to.playback, t),
    card = lerp(from.card, to.card, t),
    aside = lerp(from.aside, to.aside, t),
)

private val overLyrics = CasaSpace.medium

/* Where no more rows of lyrics than one fit, the card keeps to its one line. */
private const val LEAST_ROWS = 2

/* Where the player's column stands. Beside the artwork, where rows of lyrics fit under the buttons, the text and the bar, these
   stand at the top and the lyrics have all the rest; without lyrics they stand in the middle. In any other window they stand
   at the bottom, right over the card of one line, and the room that is over goes to the artwork.
   While the buttons are gone the turntable grows into their room, `deck`, and what the text needs of it is the text's. */
internal class ColumnStand(private val layout: WindowLayout, private val plan: ColumnPlan, look: NowPlayingLook, deck: VinylDeck?) {
    private val window = layout.withoutLyricsCard
    private val column = layout.columnIn(plan.place)
    private val floor = window.height - window.edges.bottom
    private val overCard = window.height - window.withLyricsCard().edges.bottom
    private val lowCard = window.height - window.insets.bottom - lyricsCardRoom
    private val top = wordsTop(window)
    private val aside = deck?.aside ?: 0.dp

    /* The words for a title and names of any length. */
    val wordsMost: Dp = column.heightOf(plan.words) + if (plan.source) column.sourceLine else 0.dp

    private val playback: Dp = playbackHeight(plan, column)

    val lyricsFill: Boolean = !layout.artAbove && floor - top - block(wordsMost) - overLyrics >= lyricsRow(layout) * LEAST_ROWS

    private fun block(words: Dp) = layout.blockHeight(plan.place, words, playback, plan.qualityBelow)

    private val artEnds = when {
        layout.laptop != null -> layout.laptop.end + CasaSpace.medium
        look == NowPlayingLook.VINYL && layout.vinylAbove && deck != null -> layout.underArm(layout.height - deck.grown.fit.top - deck.grown.fit.bottom)
        look == NowPlayingLook.COVER && layout.artAbove && layout.artShown -> layout.artMaxHeight + layout.textEdges.top + CasaSpace.medium
        else -> layout.textEdges.top
    }

    /* Whether the buttons stand elsewhere with a longer title: not where they are over the end of the column, nor where they are
       beside its beginning. */
    fun buttonsFollowWords(lyrics: Boolean) = if (lyricsFill) plan.place == PrimaryPlace.Row || !lyrics else plan.place != PrimaryPlace.Row

    private fun shown(lyrics: Boolean, words: Dp): ColumnPlaces {
        val block = block(words)
        val begin = when {
            lyricsFill && lyrics -> top
            lyricsFill -> ((window.edges.top + floor - block) / 2).coerceAtLeast(minOf(top, floor - block))
            else -> (if (lyrics) overCard else floor) - block
        }
        val end = begin + block
        val bar = if (plan.place == PrimaryPlace.StackBeside && lyricsFill) begin + words else end - playback
        return ColumnPlaces(
            buttons = when {
                plan.place != PrimaryPlace.StackBeside || lyricsFill -> begin
                layout.artAbove -> bar - (if (plan.qualityBelow) layout.qualityUnder else 0.dp) - stackHeight(MOST_PILLS)
                else -> end - stackHeight(MOST_PILLS)
            },
            words = bar - words,
            playback = bar,
            card = if (lyricsFill) end + overLyrics else lowCard,
        )
    }

    /* The buttons and the bar go where they stood, so that what takes their place moves and they do not. */
    private fun resting(lyrics: Boolean, words: Dp): ColumnPlaces {
        val from = shown(lyrics, words)
        val end = if (lyrics) overCard else floor
        return when {
            lyricsFill && lyrics -> from.copy(words = top, card = top + words + overLyrics, aside = aside)
            lyricsFill -> from.copy(words = (window.edges.top + floor - words) / 2, aside = aside)
            else -> from.copy(words = artEnds + ((end - artEnds - words) / 2).coerceAtLeast(0.dp), aside = aside)
        }
    }

    /* `rest` is how far the buttons are gone, `taken` how far the lyrics have come, `words` how high the words are. */
    fun at(rest: Float, taken: Float, words: Dp): ColumnPlaces {
        fun with(lyrics: Boolean) = lerp(shown(lyrics, words), resting(lyrics, words), rest)
        return lerp(with(lyrics = false), with(lyrics = true), taken)
    }

    /* The card runs to the window's bottom edge. */
    fun card(rest: Float, taken: Float, words: Dp): DpRect {
        val places = at(rest, taken, words)
        val start = window.columnStart + places.aside
        val across = cardAcross(start.value, (start + window.columnWidth - places.aside).value, cardMaxWidth.value)
        return DpRect(across.start.dp, places.card, across.endInclusive.dp, window.height)
    }

    /* What the lines have at both ends of the way: broken anew in the middle of it they would jump. */
    val linesWidth: Dp = minOf(window.columnWidth - aside, cardMaxWidth) - lineStart - lineEnd
}

/* The bar with the line under it, and in a row the buttons too. A radio station has no bar, only a gap over its line. */
internal fun playbackHeight(plan: ColumnPlan, column: WindowLayout): Dp {
    val barAndLine = column.barHeight(plan.words, plan.speaker)
    val live = plan.times.gap > 0.dp
    return (if (live) barAndLine - plan.gap - ProgressBarHeight + plan.times.gap else barAndLine) + if (plan.place == PrimaryPlace.Row) plan.gap + plan.transport else 0.dp
}

internal fun lyricsRow(layout: WindowLayout): Dp = layout.lineOf(cardLineStyle) + lineGap
