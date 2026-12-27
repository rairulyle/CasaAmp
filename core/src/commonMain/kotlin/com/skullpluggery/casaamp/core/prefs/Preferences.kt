package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.library.AlbumSort
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.core.theme.Themes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val THEME_KEY = "theme"
private const val ALBUM_SORT_KEY = "album_sort"
private const val STATS_PERIOD_KEY = "stats_period"

class Preferences(private val settings: Settings) {
    private inner class Flag(private val key: String, default: Boolean) {
        private val state = MutableStateFlow(settings.getBoolean(key, default))
        val value: StateFlow<Boolean> = state.asStateFlow()

        fun set(on: Boolean) {
            settings.putBoolean(key, on)
            state.value = on
        }
    }

    private val lyrics = Flag("show_lyrics", default = true)
    private val effects = Flag("reduce_effects", default = false)
    private val matchOutputFlag = Flag("match_output", default = true)
    private val openOnPlay = Flag("open_now_playing_on_play", default = true)
    private val nowPlayingWhenIdle = Flag("now_playing_when_idle", default = true)
    private val signInOnStart = Flag("auto_sign_in", default = true)

    private val chosenTheme = MutableStateFlow(settings.getString(THEME_KEY, Themes.default.id))

    /* Stored as chosen: an id this version does not know falls back in `Themes.byId`, and is kept. */
    val theme: StateFlow<String> = chosenTheme.asStateFlow()
    val showLyrics: StateFlow<Boolean> = lyrics.value
    val reduceEffects: StateFlow<Boolean> = effects.value
    val matchOutput: StateFlow<Boolean> = matchOutputFlag.value
    val openNowPlayingOnPlay: StateFlow<Boolean> = openOnPlay.value
    val showNowPlayingWhenIdle: StateFlow<Boolean> = nowPlayingWhenIdle.value
    val autoSignIn: StateFlow<Boolean> = signInOnStart.value

    fun setTheme(id: String) {
        settings.putString(THEME_KEY, id)
        chosenTheme.value = id
    }

    private val chosenAlbumSort = MutableStateFlow(AlbumSort.fromKey(settings.getStringOrNull(ALBUM_SORT_KEY)))

    /* One choice for every album-like section of every artist. */
    val albumSort: StateFlow<AlbumSort> = chosenAlbumSort.asStateFlow()

    fun setAlbumSort(sort: AlbumSort) {
        settings.putString(ALBUM_SORT_KEY, sort.key)
        chosenAlbumSort.value = sort
    }

    /* `accountId` is an `Account.id`: every account on this device keeps its own choice. */
    fun statsPeriod(accountId: String): StatsPeriod = StatsPeriod.fromKey(settings.getStringOrNull("$STATS_PERIOD_KEY/$accountId"))

    fun setStatsPeriod(accountId: String, period: StatsPeriod) = settings.putString("$STATS_PERIOD_KEY/$accountId", period.key)

    fun setShowLyrics(on: Boolean) = lyrics.set(on)
    fun setReduceEffects(on: Boolean) = effects.set(on)
    fun setMatchOutput(on: Boolean) = matchOutputFlag.set(on)
    fun setOpenNowPlayingOnPlay(on: Boolean) = openOnPlay.set(on)
    fun setShowNowPlayingWhenIdle(on: Boolean) = nowPlayingWhenIdle.set(on)
    fun setAutoSignIn(on: Boolean) = signInOnStart.set(on)
}
