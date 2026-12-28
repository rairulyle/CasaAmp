package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.Strings

/** The line under a category: what its rows are set to now. */
fun SettingsCategory.summary(values: SettingsValues, s: Strings): String = when (this) {
    SettingsCategory.Playback -> detailsLine(
        s.get(R.string.settings_summary_opens_now_playing).takeIf { values.openNowPlayingOnPlay || values.showNowPlayingWhenIdle },
        s.get(if (values.showLyrics) R.string.settings_summary_lyrics_on else R.string.settings_summary_lyrics_off),
    )
    SettingsCategory.Appearance -> detailsLine(
        s.get(values.colorSource.words.name),
        s.get(R.string.settings_summary_vinyl_player).takeIf { values.nowPlayingLook == NowPlayingLook.VINYL },
        s.get(R.string.settings_summary_effects_reduced).takeIf { values.reduceEffects },
    )
    SettingsCategory.ThisDevice -> if (values.useAsSpeaker) values.speakerName else s.get(R.string.settings_summary_speaker_off)
    SettingsCategory.Account -> detailsLine(values.displayName ?: values.session.username, values.session.server?.name)
    SettingsCategory.About -> s.get(R.string.settings_summary_version, values.appVersion)
}
