package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

private const val SLOP = 20f
private const val FRAME_MILLIS = 16L

@OptIn(ExperimentalCoroutinesApi::class)
class LookPickerTest {
    private val settings = MapSettings()
    private val preferences = Preferences(settings)
    private val window = Size(400f, 900f)
    private val resting = CardPlaces(shrink = 1f, window = window, gap = 18f, short = false)
    private val middle = Offset(200f, 420f)
    private val beside = Offset(390f, 420f)

    private fun TestScope.picker(motion: Boolean = true): LookPickerState {
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(FRAME_MILLIS)
                return onFrame(testScheduler.currentTime * 1_000_000)
            }
        }
        return LookPickerState(CoroutineScope(backgroundScope.coroutineContext + clock)).also { it.motion = motion }
    }

    private fun TestScope.settle() = advanceTimeBy(5_000)

    @Test
    fun everyLookIsOfferedInOrderUnderItsNameInSettings() {
        assertEquals(listOf("Cover", "Vinyl"), lookCards.map { EnglishStrings.get(it.title) })
        assertEquals(NowPlayingLook.entries, lookCards.map { it.look })
    }

    @Test
    fun aPreviewShowsTheSameMusicAsTheLivePlayerAndNoMessage() {
        var seconds = 61.0
        val live = PlayerFacts(previewNowPlaying.copy(isPlaying = true), { seconds }, PlaybackMessage(R.string.speaker_silent_here, MessageTone.Info))
        val card = live.on(PlayerShown(NowPlayingLook.VINYL, still = true, picking = true, onHold = null))
        assertEquals(live.state, card.state)
        seconds = 65.0
        assertEquals(65.0, card.position())
        assertNull(card.message)
        assertEquals(live, live.on(PlayerShown(NowPlayingLook.COVER, still = false, picking = true, onHold = null)))
    }

    @Test
    fun choosingALookIsTheChoiceSettingsShows() = runTest {
        val picker = picker()
        picker.open(live = 0)
        settle()
        picker.choose(1) { preferences.setNowPlayingLook(lookCards[1].look) }
        settle()
        assertEquals(NowPlayingLook.VINYL, preferences.nowPlayingLook.value)
        assertEquals("vinyl", settings.getStringOrNull("now_playing_look"))
        assertEquals(NowPlayingLook.VINYL, Preferences(settings).nowPlayingLook.value)
        assertFalse(picker.engaged)
        assertEquals(0f, picker.shrink.value)
    }

    @Test
    fun theChosenLookIsBuiltBehindItsCardBeforeThePlayerGrows() = runTest {
        val picker = picker()
        picker.open(live = 0)
        settle()
        var cardAtTheChange = 0f
        picker.choose(1) { cardAtTheChange = picker.cover.value }
        advanceTimeBy(FRAME_MILLIS * 2)
        assertEquals(1f, cardAtTheChange)
        assertEquals(1f, picker.cover.value)
        assertEquals(1f, picker.shrink.value)
        settle()
        assertEquals(0f, picker.cover.value)
        assertEquals(1f, picker.page)
    }

    @Test
    fun closingChangesNothing() = runTest {
        val picker = picker()
        picker.open(live = 0)
        settle()
        picker.bringForward(1)
        settle()
        picker.close(live = 0)
        settle()
        assertFalse(picker.engaged)
        assertEquals(0f, picker.page)
        assertEquals(emptySet(), settings.keys)
    }

    @Test
    fun aDragLetGoWithinOneFrameStillCountsInFull() = runTest {
        val picker = picker()
        picker.open(live = 1)
        settle()
        picker.bringForward(0)
        advanceTimeBy(FRAME_MILLIS * 60)
        picker.bringForward(0)
        repeat(6) { picker.drag(byCards = -0.1f, last = 1) }
        picker.letGo(flick = 0f, last = 1)
        settle()
        assertEquals(1f, picker.page)
    }

    @Test
    fun withReducedEffectsItOpensAndClosesAtOnce() = runTest {
        val picker = picker(motion = false)
        picker.open(live = 1)
        advanceTimeBy(FRAME_MILLIS * 4)
        assertEquals(1f, picker.shrink.value)
        assertEquals(1f, picker.page)
        picker.close(live = 1)
        advanceTimeBy(1)
        assertFalse(picker.engaged)
        assertEquals(0f, picker.shrink.value)
    }

    @Test
    fun theCardInTheMiddleIsChosenAndOneBesideItComesToTheMiddleFirst() {
        assertEquals(CardTap.Choose(0), resting.tapped(middle, page = 0f, cards = 2))
        assertEquals(CardTap.BringForward(1), resting.tapped(beside, page = 0f, cards = 2))
        assertEquals(CardTap.Choose(1), resting.tapped(middle, page = 1f, cards = 2))
    }

    @Test
    fun aTapOutsideTheCardsCloses() {
        assertEquals(CardTap.Close, resting.tapped(Offset(200f, 30f), page = 0f, cards = 2))
        assertEquals(CardTap.Close, resting.tapped(Offset(200f, 880f), page = 0f, cards = 2))
        assertEquals(CardTap.Close, resting.tapped(beside, page = 1f, cards = 2))
        assertEquals(CardTap.Close, resting.tapped(Offset(49f, 420f), page = 0f, cards = 2))
    }

    @Test
    fun aFlickMovesOnAndNeverPastTheEnds() {
        assertEquals(0, restingPage(page = 0.3f, flick = 0f, last = 1))
        assertEquals(1, restingPage(page = 0.3f, flick = 1f, last = 1))
        assertEquals(1, restingPage(page = 1.2f, flick = 3f, last = 1))
        assertEquals(0, restingPage(page = -0.2f, flick = -3f, last = 1))
    }

    @Test
    fun aFingerThatStaysPutHolds() = assertTrue(staysHeld(pressed = true, taken = false, fingers = 1, moved = SLOP, slop = SLOP))

    @Test
    fun everyOtherGestureWinsOverTheHold() {
        assertFalse(staysHeld(pressed = false, taken = false, fingers = 1, moved = 0f, slop = SLOP), "a tap")
        assertFalse(staysHeld(pressed = true, taken = true, fingers = 1, moved = 0f, slop = SLOP), "a control, a lyric line or the progress bar")
        assertFalse(staysHeld(pressed = true, taken = false, fingers = 1, moved = SLOP + 1, slop = SLOP), "a pull down or a scroll")
        assertFalse(staysHeld(pressed = true, taken = false, fingers = 2, moved = 0f, slop = SLOP), "two fingers")
    }

    @Test
    fun theLooksAreOfferedForATrackWithNoPanelOverIt() {
        assertTrue(picksLooks(hasTrack = true, panelOpen = false))
        assertFalse(picksLooks(hasTrack = false, panelOpen = false))
        assertFalse(picksLooks(hasTrack = true, panelOpen = true))
    }

    @Test
    fun aRemoteStepsFromCardToCardAndNeverPastTheEnds() = runTest {
        val picker = picker()
        picker.open(live = 0)
        settle()
        picker.step(by = -1, last = 1)
        settle()
        assertEquals(0f, picker.page)
        picker.step(by = 1, last = 1)
        settle()
        assertEquals(1, picker.nearest(last = 1))
        picker.step(by = 1, last = 1)
        settle()
        assertEquals(1f, picker.page)
    }

    @Test
    fun aRemoteMovesWithLeftAndRightAndChoosesWithOk() {
        assertEquals(PickerKey.Left, pickerKeyOf(Key.DirectionLeft))
        assertEquals(PickerKey.Right, pickerKeyOf(Key.DirectionRight))
        listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter).forEach { assertEquals(PickerKey.Choose, pickerKeyOf(it)) }
        listOf(Key.DirectionUp, Key.DirectionDown, Key.MediaPlayPause).forEach { assertNull(pickerKeyOf(it)) }
    }
}
