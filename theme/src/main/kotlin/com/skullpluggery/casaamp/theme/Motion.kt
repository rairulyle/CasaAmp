/*
 * Contains values adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, licensed under the GNU General Public License, version 3: the durations,
 * easings, springs and distances that its own pages, bars and player move with. Changed for CasaAmp, 2026: the values
 * alone, on its own parts.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/* How Home's hero, the compact player, the bars and the pages move, the same on every screen and device. The numbers are
   Mochy Music's, except where a comment says so. */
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

    /* A page carried back by a finger shrinks toward this size, most of the way within this part of the window's short side,
       and goes home like this when the finger thinks better of it. */
    const val CARRIED_SMALLEST = 0.42f
    const val CARRIED_REACH = 0.7f
    val carriedCorner = 25.dp
    val pageGoesHome: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 320f, visibilityThreshold = 0.001f)

    /* A card's cover growing into the page it opens, and going back to its card. */
    val coverGrows: FiniteAnimationSpec<Rect> = spring(dampingRatio = 0.88f, stiffness = 150f, visibilityThreshold = Rect.VisibilityThreshold)
    val coverReturns: FiniteAnimationSpec<Rect> = tween(600, easing = CubicBezierEasing(0.26f, 0.04f, 0f, 1f))

    /* A side panel under a finger goes on to its side or back to its place like this, as fast as the finger was. */
    val panelSettles: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1500f)

    /* The lyrics' card growing into their page, and the page going back into its card. */
    val lyricsOpen: AnimationSpec<Float> = spring(dampingRatio = 0.92f, stiffness = 230f, visibilityThreshold = 0.0005f)
    val lyricsClose: AnimationSpec<Float> = spring(dampingRatio = 0.98f, stiffness = 260f, visibilityThreshold = 0.0005f)

    /* The player shrinking to a card among the looks' cards and growing back, and a card coming to the middle. */
    val cardsMove: AnimationSpec<Float> = spring(dampingRatio = 0.88f, stiffness = 210f)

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
