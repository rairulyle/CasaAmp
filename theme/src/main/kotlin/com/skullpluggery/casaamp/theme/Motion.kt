package com.skullpluggery.casaamp.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp

/* How Home's hero, the compact player and the bars move, the same on every screen and device. The numbers are those that
   Mochy Music (commit 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75) moves its own with, except where a comment says so. */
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

    /* How far open now playing is when the compact player's words are gone, and when now playing has come in whole. */
    const val COMPACT_GONE_BY = 0.15f
    const val PLAYER_THERE_BY = 0.35f

    const val PRESSED_SCALE = 0.86f
    fun <T> press(): AnimationSpec<T> = spring(dampingRatio = 0.54f, stiffness = 720f)

    /* A row of songs under a finger: how far it has to go, as a part of its width, or how fast, to move on, and how much it
       still gives where there is no other song. */
    const val SONG_COMMIT = 0.5f
    const val SONG_EDGE_GIVE = 0.3f
    val songFling = 500.dp
    fun <T> songSettles(): AnimationSpec<T> = spring(dampingRatio = 1f, stiffness = 324f)
}
