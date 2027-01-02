/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.lyrics.LINES_MOVE_MS
import kotlin.time.Duration.Companion.seconds

/* How everything in the app moves, the same on every screen and device: plain springs, times and parts of the way, which any
   platform can take. "Motion" in docs/theming.md says what each is used with. */
object CasaMotion {
    private val pageEasing = CubicBezierEasing(0.32f, 0f, 0.15f, 1f)
    private const val PAGE_MILLIS = 1150

    /* Its time is for a page that turns by itself. One asked for with a key has to answer sooner. */
    private const val ASKED_PAGE_MILLIS = 600

    /* How far the picture and the words of a page go while it turns, as parts of the width, and how soon the words are gone. */
    const val PICTURE_TRAVEL = 0.18f
    const val WORDS_TRAVEL = 0.6f
    const val WORDS_GONE = 1.9f
    const val PICTURE_FEATHER = 0.55f

    /* How far a picture stays behind the page that scrolls it away. */
    const val SCROLL_LAG = 0.2f

    internal fun <T> pictureChange(): AnimationSpec<T> = tween(PAGE_MILLIS, easing = pageEasing)
    fun <T> pageTurn(): AnimationSpec<T> = tween(ASKED_PAGE_MILLIS, easing = pageEasing)

    /* Another picture on the page in view while it is still changing, and pages and pictures without motion. */
    internal val pictureHurries: AnimationSpec<Float> = tween(150)
    val pictureOnlyFades: AnimationSpec<Float> = tween(300)

    /* The words of a page that changes in its place: the new ones rise a third of their height, the old leave upward. */
    val wordsRise: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.8f, stiffness = 420f)
    val wordsCome: FiniteAnimationSpec<Float> = tween(220)
    val wordsLeave: FiniteAnimationSpec<IntOffset> = tween(160)
    val wordsGo: FiniteAnimationSpec<Float> = tween(140)

    /* The compact player as it comes and goes. */
    fun <T> barRise(): AnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 300f)

    /* The one bar growing out of its destinations as the compact player comes into it, which shows for the last part of that. */
    fun <T> barJoins(): AnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 380f)
    const val JOINS_FROM = 0.4f

    /* The mark of the current destination stretches toward the next one: its front edge is ahead of its back edge. */
    fun <T> markLeads(): AnimationSpec<T> = spring(dampingRatio = 0.93f, stiffness = 560f)
    fun <T> markTrails(): AnimationSpec<T> = spring(dampingRatio = 0.95f, stiffness = 270f)

    /* Its icon filling and lighting up. */
    fun <T> destinationLights(): AnimationSpec<T> = tween(200)

    /* Now playing opens out of the compact player and goes back into it in 0.46 s. Let go by a finger it is as quick as the
       finger was, within these bounds, in radians a second. It opens or closes once pulled this far, or let go this fast. */
    const val SHEET_PACE = 13.66f
    const val SHEET_FASTEST_PACE = 42f
    val sheetTravel = 36.dp
    val sheetFling = 300.dp
    fun sheetSettles(pace: Float): AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = pace * pace, visibilityThreshold = 0.0005f)

    /* How far open now playing is when the compact player's words are gone, from when its own come, and when the bar under it is
       gone. */
    const val COMPACT_GONE_BY = 0.3f
    const val PLAYER_COMES_FROM = 0.4f
    const val BAR_GONE_BY = 0.6f

    const val PRESSED_SCALE = 0.86f
    fun <T> press(): AnimationSpec<T> = spring(dampingRatio = 0.54f, stiffness = 720f)

    /* A row of songs under a finger: how far it has to go, as a part of its width, or how fast, to move on, and how much it
       still gives where there is no other song. */
    const val SONG_COMMIT = 0.5f
    const val SONG_EDGE_GIVE = 0.3f
    val songFling = 500.dp
    fun <T> songSettles(): AnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 324f)

    /* A page comes in from one side as the one before it leaves by the other, each this part of the width, in 0.40 s. They
       fade in 0.36 s, so nothing is see-through as they land. */
    const val PAGE_TRAVEL = 0.125f
    val pageSlides: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.95f, stiffness = 246.7f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val pageFades: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 304.6f)

    /* A row that opens in its place, or comes into a list or leaves it, taking its room and giving it back in 0.36 s. It fades as
       a page does. */
    val rowMakesRoom: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 1f, stiffness = 304.6f, visibilityThreshold = IntSize.VisibilityThreshold)

    /* A row going to another place among the others, at the same pace: in a list, and by its bounds in a column. */
    val rowMoves: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 1f, stiffness = 304.6f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val rowBoundsMove: FiniteAnimationSpec<Rect> = spring(dampingRatio = 1f, stiffness = 304.6f, visibilityThreshold = Rect.VisibilityThreshold)

    /* A message coming and going, those beside it making room as rows do. It stays this long, or longer with something to press. */
    val messageFades: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 400f)
    val messageStays = 4.seconds
    val messageWithLinkStays = 8.seconds

    /* A page while effects are reduced. */
    val pageOnlyComes: FiniteAnimationSpec<Float> = tween(220, easing = LinearOutSlowInEasing)
    val pageOnlyGoes: FiniteAnimationSpec<Float> = tween(90)

    /* A page carried back by a finger shrinks toward this size, most of the way within this part of the window's short side,
       and goes home like this when the finger thinks better of it. */
    const val CARRIED_SMALLEST = 0.42f
    const val CARRIED_REACH = 0.7f
    val carriedCorner = 25.dp
    val pageGoesHome: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = 0.001f)

    private val coverEasing = CubicBezierEasing(0.26f, 0.04f, 0f, 1f)

    /* A card's cover growing into the page it opens, and going back to its card. */
    val coverGrows: FiniteAnimationSpec<Rect> = spring(dampingRatio = 0.88f, stiffness = 150f, visibilityThreshold = Rect.VisibilityThreshold)
    val coverReturns: FiniteAnimationSpec<Rect> = tween(600, easing = coverEasing)

    /* The same, from a card's look to a hero's and back, and for the color behind the pages. */
    val coverBecomesHero: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 150f)
    val heroBecomesCover: FiniteAnimationSpec<Float> = tween(600, easing = coverEasing)

    /* Going back under a finger, which wants the cover to keep up with it: an easing that hurries ahead would be there halfway. */
    private val heldEasing = CubicBezierEasing(0.33f, 0.33f, 0.3f, 1f)
    val coverReturnsHeld: FiniteAnimationSpec<Rect> = tween(600, easing = heldEasing)
    val heroBecomesCoverHeld: FiniteAnimationSpec<Float> = tween(600, easing = heldEasing)

    /* What does not fly: one page is gone before the other comes, as their words would be read over each other, also under a finger
       that holds them there. */
    private const val FLIGHT_CLEARS_MILLIS = 140
    val flightClears: FiniteAnimationSpec<Float> = tween(FLIGHT_CLEARS_MILLIS, easing = LinearEasing)
    val flightFills: FiniteAnimationSpec<Float> = tween(260, delayMillis = FLIGHT_CLEARS_MILLIS, easing = LinearOutSlowInEasing)

    /* A sheet's handle on its way between a pill and an arrow, behind the finger. */
    val handleBends: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1500f)

    /* The lyrics' card growing into their page, and the page going back into its card. Let go by a finger, a speed over
       LYRICS_FLING decides alone (all speeds are ways a second), and else where the lyrics would be after the projected time: they
       change once they have come this part of the way. They never set out faster than LYRICS_FASTEST. */
    val lyricsOpen: AnimationSpec<Float> = spring(dampingRatio = 0.92f, stiffness = 230f, visibilityThreshold = 0.0005f)
    val lyricsClose: AnimationSpec<Float> = spring(dampingRatio = 0.98f, stiffness = 260f, visibilityThreshold = 0.0005f)

    const val LYRICS_FLING = 1.4f
    const val LYRICS_PROJECTED_SECONDS = 0.14f
    const val LYRICS_COMMIT = 0.38f
    const val LYRICS_FASTEST = 4.5f

    /* The player is gone before the page comes, but for the line that flies: their words would be seen over each other, under a
       finger that holds them there. The names come last, once the cover has made room for them. */
    const val LYRICS_PLAYER_GONE_BY = 0.3f
    const val LYRICS_PAGE_FROM = 0.3f
    const val LYRICS_PAGE_THERE_BY = 0.75f
    const val LYRICS_NAMES_FROM = 0.8f

    /* A line of the lyrics: rolling into the card, sliding there when it is too long, and on the page moving on to the next one
       and lighting up. */
    val lineRolls: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.86f, stiffness = 200f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val lineFades: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 400f)
    val lineSlides: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 50f)
    val linesMoveOn: AnimationSpec<Float> = tween(LINES_MOVE_MS, easing = CubicBezierEasing(0.42f, 0f, 0.16f, 1f))
    val lineLights: AnimationSpec<Float> = tween(420)

    /* A line that hops leaves its place at this speed for each unit it is to rise, and falls back a little past it. */
    val lineHops: AnimationSpec<Float> = spring(dampingRatio = 0.45f, stiffness = 120f)
    const val LINE_HOP_SPEED = 19f

    /* The player making room for the lyrics' card, and taking it back, as the track changes. */
    val cardMakesRoom: AnimationSpec<Float> = tween(450)

    /* The player shrinking to a card among the looks' cards and growing back, and a card coming to the middle. */
    val cardsMove: AnimationSpec<Float> = spring(dampingRatio = 0.88f, stiffness = 210f)

    /* The chosen look's card fading off the player that has been built behind it. */
    val chosenCardFades: AnimationSpec<Float> = tween(280, easing = LinearOutSlowInEasing)

    /* The glyph of a player's button going in under a press. */
    const val PRESSED_GLYPH = 0.84f
    val glyphGivesWay: AnimationSpec<Float> = spring(dampingRatio = 0.77f, stiffness = 720f)

    /* The player's buttons as they are used again, and as they go once nobody uses them. The turntable, the words and the lyrics
       move with them, and the buttons are gone by this part of the way, before anything else is in their place. */
    val controlsCome: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = 0.0005f)
    val controlsGo: AnimationSpec<Float> = tween(600)
    const val CONTROLS_GONE_BY = 0.4f

    /* The list behind the chevron: its rows come one after the other from this part of their size, and leave together, while
       what is behind them dims. */
    const val MORE_FROM = 0.7f
    const val MORE_STEP_MILLIS = 40L
    val moreComes: AnimationSpec<Float> = spring(dampingRatio = 0.76f, stiffness = 260f)
    val moreLeaves: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 380f)
    val moreDims: FiniteAnimationSpec<Float> = tween(260)

    /* A switch in the settings. */
    val switchMoves: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1500f)

    /* Covers, the hero and the backdrop changing with the track. */
    internal val artworkFades: AnimationSpec<Float> = tween(600)

    /* The turntable: the record reaching its speed and losing it, the arm swinging on and off, and the arm in a hand, lifted,
       staying up a moment and sinking again. */
    internal const val RECORD_SECONDS_PER_TURN = 360 / 26f
    internal val recordSpins: AnimationSpec<Float> = tween(600)
    internal val armSwings: AnimationSpec<Float> = tween(900, easing = FastOutSlowInEasing)
    internal val armLifts: AnimationSpec<Float> = tween(180)
    internal const val ARM_STAYS_MILLIS = 450L
    internal val armSinks: AnimationSpec<Float> = tween(320)

    /* A small menu grows out of its control from this part of its size and goes back there faster, never past its place. Its rows
       come one after the other, each this part of the way behind the one before; how far they rise, and by when the page no longer
       shows through, is CasaAmp's own. */
    const val MENU_FROM = 0.3f
    const val MENU_SOLID_BY = 0.4f
    const val MENU_ROW_STEP = 0.04f
    private const val MENU_STIFFNESS = 223.8f
    private const val MENU_CLOSES_FASTER = 1.25f
    val menuRowRise = 8.dp
    val menuOpens: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.95f, stiffness = MENU_STIFFNESS, visibilityThreshold = 0.0005f)
    val menuCloses: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = MENU_STIFFNESS * MENU_CLOSES_FASTER, visibilityThreshold = 0.01f)

    /* For a menu while effects are reduced. */
    val menuFades: FiniteAnimationSpec<Float> = tween(100)
}
