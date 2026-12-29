package com.skullpluggery.casaamp.ui.common

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun track(id: String) = previewNowPlaying.copy(title = "Track $id", trackRef = id to "library")

private fun syncedFor(id: String) = Lyrics.Synced(listOf(LyricLine(0, "line of $id")))

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val nowPlaying = MutableStateFlow<NowPlaying?>(null)
    private val server = MutableStateFlow("https://music.example.com")
    private val showLyrics = MutableStateFlow(true)
    private val calls = mutableListOf<String>()
    private val cancelled = mutableListOf<String>()
    private val pending = mutableMapOf<String, CompletableDeferred<Lyrics?>>()
    private val connection = MutableStateFlow(1)
    private val accountId = MutableStateFlow("srv/demo")
    private val preferences = AccountPreferences(MapSettings())

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(answerAtOnce: Boolean = true) = LyricsViewModel(
        nowPlaying = nowPlaying,
        server = server,
        showLyrics = showLyrics,
        newConnections = { connection.value.let { current -> connection.filter { it != current } } },
        fetch = { itemId, _ ->
            calls += itemId
            try {
                if (answerAtOnce) syncedFor(itemId) else pending.getOrPut(itemId) { CompletableDeferred() }.await()
            } catch (e: CancellationException) {
                cancelled += itemId
                throw e
            }
        },
        accountId = accountId,
        preferences = preferences,
    ).also { runCurrent() }

    private fun TestScope.play(id: String?) {
        nowPlaying.value = id?.let(::track)
        runCurrent()
    }

    private fun LyricsViewModel.shown() = lyrics.value.of(nowPlaying.value)

    @Test
    fun loadsLyricsForTheCurrentTrack() = runTest(dispatcher) {
        val viewModel = viewModel()
        play("a")
        assertEquals(syncedFor("a"), viewModel.shown())
        assertTrue(viewModel.hasLyrics.value)
    }

    @Test
    fun clearsImmediatelyOnTrackChange() = runTest(dispatcher) {
        val viewModel = viewModel(answerAtOnce = false)
        play("a")
        pending.getValue("a").complete(syncedFor("a"))
        runCurrent()
        play("b")
        assertEquals(Lyrics.None, viewModel.shown())
    }

    @Test
    fun theLyricsOfTheTrackBeforeNeverStandBesideTheNextOne() = runTest(dispatcher) {
        val viewModel = viewModel()
        play("a")
        nowPlaying.value = track("b")
        assertEquals(Lyrics.None, viewModel.shown())
        runCurrent()
        assertEquals(syncedFor("b"), viewModel.shown())
    }

    @Test
    fun slowLyricsOfPreviousTrackNeverShow() = runTest(dispatcher) {
        val viewModel = viewModel(answerAtOnce = false)
        play("a")
        play("b")
        pending.getValue("b").complete(syncedFor("b"))
        runCurrent()
        pending.getValue("a").complete(syncedFor("a"))
        runCurrent()
        assertEquals(syncedFor("b"), viewModel.shown())
    }

    @Test
    fun noTrackGivesNone() = runTest(dispatcher) {
        val viewModel = viewModel()
        play("a")
        play(null)
        assertEquals(Lyrics.None, viewModel.shown())
        assertFalse(viewModel.hasLyrics.value)
        nowPlaying.value = previewNowPlaying.copy(trackRef = null)
        runCurrent()
        assertEquals(Lyrics.None, viewModel.shown())
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun sameTrackIsNotRefetchedOnUnrelatedUpdates() = runTest(dispatcher) {
        viewModel()
        play("a")
        nowPlaying.value = track("a").copy(isPlaying = false, shuffle = true, duration = 99)
        runCurrent()
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun keepsThePreviousAnswerForTheArrangementWhileLoading() = runTest(dispatcher) {
        val viewModel = viewModel(answerAtOnce = false)
        play("a")
        assertFalse(viewModel.hasLyrics.value)
        pending.getValue("a").complete(syncedFor("a"))
        runCurrent()
        play("b")
        assertTrue(viewModel.hasLyrics.value)
        pending.getValue("b").complete(Lyrics.None)
        runCurrent()
        assertFalse(viewModel.hasLyrics.value)
    }

    @Test
    fun doesNotFetchWhileLyricsAreOff() = runTest(dispatcher) {
        showLyrics.value = false
        val viewModel = viewModel()
        play("a")
        assertEquals(emptyList(), calls)
        assertEquals(Lyrics.None, viewModel.shown())
        assertFalse(viewModel.hasLyrics.value)
    }

    @Test
    fun turningLyricsOnFetchesTheCurrentTrack() = runTest(dispatcher) {
        showLyrics.value = false
        val viewModel = viewModel()
        play("a")
        showLyrics.value = true
        runCurrent()
        assertEquals(listOf("a"), calls)
        assertEquals(syncedFor("a"), viewModel.shown())
    }

    @Test
    fun signOutCancelsTheFetchAndClears() = runTest(dispatcher) {
        val viewModel = viewModel(answerAtOnce = false)
        play("a")
        server.value = ""
        runCurrent()
        assertEquals(listOf("a"), cancelled)
        assertEquals(Lyrics.None, viewModel.shown())
        assertFalse(viewModel.hasLyrics.value)
    }

    @Test
    fun lyricsThatCouldNotBeAskedForAreAskedForOnTheNextConnection() = runTest(dispatcher) {
        val viewModel = viewModel(answerAtOnce = false)
        play("a")
        pending.remove("a")!!.complete(null)
        runCurrent()
        assertEquals(Lyrics.None, viewModel.shown())
        assertEquals(listOf("a"), calls)
        connection.value = 2
        runCurrent()
        pending.getValue("a").complete(syncedFor("a"))
        runCurrent()
        assertEquals(syncedFor("a"), viewModel.shown())
        assertTrue(viewModel.hasLyrics.value)
    }

    @Test
    fun aConnectionMadeBeforeTheFetchFailedIsUsedAtOnce() = runTest(dispatcher) {
        viewModel(answerAtOnce = false)
        play("a")
        connection.value = 2
        runCurrent()
        pending.remove("a")!!.complete(null)
        runCurrent()
        assertEquals(listOf("a", "a"), calls)
    }

    @Test
    fun aTrackWithoutLyricsIsNotAskedForAgain() = runTest(dispatcher) {
        viewModel(answerAtOnce = false)
        play("a")
        pending.getValue("a").complete(Lyrics.None)
        connection.value = 2
        runCurrent()
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun aShiftStaysWithItsTrackAndAccount() = runTest(dispatcher) {
        val viewModel = viewModel()
        play("a")
        repeat(2) { viewModel.stepShift(later = true) }
        runCurrent()
        assertEquals(1_000, viewModel.shiftMs.value)
        play("b")
        assertEquals(0, viewModel.shiftMs.value)
        play("a")
        assertEquals(1_000, viewModel.shiftMs.value)
        accountId.value = "srv/guest"
        runCurrent()
        assertEquals(0, viewModel.shiftMs.value)
    }

    @Test
    fun withoutATrackThereIsNothingToShift() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.stepShift(later = true)
        play("a")
        assertEquals(0, viewModel.shiftMs.value)
    }

    @Test
    fun aNewServerRefetchesTheSameTrackRef() = runTest(dispatcher) {
        viewModel()
        play("a")
        server.value = "https://other.example.com"
        runCurrent()
        assertEquals(listOf("a", "a"), calls)
    }
}
