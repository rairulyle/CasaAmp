package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R

enum class Setting(@StringRes val help: Int? = null) {
    OpenNowPlayingOnPlay,
    NowPlayingWhenIdle,
    ShowLyrics,
    Theme,
    ReduceEffects(R.string.settings_reduce_effects_help),
    SpeakerName(R.string.settings_speaker_name_help),
    MatchOutput(R.string.settings_match_output_help),
    SignedInAs,
    SwitchAccount,
    AutoSignIn(R.string.settings_auto_sign_in_help),
    Server,
    ServerAddress,
    SignOut,
    Version,
    Licences,
}

/** The categories top to bottom and the rows of each. `apart` is one more row at the end, set off from the others. */
enum class SettingsCategory(@StringRes val label: Int, private val together: List<Setting>, val apart: Setting? = null) {
    Playback(
        R.string.settings_category_playback,
        listOf(Setting.OpenNowPlayingOnPlay, Setting.NowPlayingWhenIdle, Setting.ShowLyrics),
    ),
    Appearance(R.string.settings_category_appearance, listOf(Setting.Theme, Setting.ReduceEffects)),
    ThisDevice(R.string.settings_category_this_device, listOf(Setting.SpeakerName, Setting.MatchOutput)),
    Account(
        R.string.settings_category_account,
        listOf(Setting.SignedInAs, Setting.SwitchAccount, Setting.AutoSignIn, Setting.Server, Setting.ServerAddress),
        apart = Setting.SignOut,
    ),
    About(R.string.settings_category_about, listOf(Setting.Version, Setting.Licences)),
    ;

    val settings: List<Setting> = together + listOfNotNull(apart)
}
