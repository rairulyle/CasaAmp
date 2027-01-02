package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.followsOutput
import com.skullpluggery.casaamp.core.audio.hasDepthChoice
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons

enum class Setting(@StringRes val label: Int, val icon: AppIcon) {
    OpenNowPlayingOnPlay(R.string.settings_open_now_playing_on_play, AppIcons.OpenOnPlay),
    NowPlayingWhenIdle(R.string.settings_now_playing_when_idle, AppIcons.WhenIdle),
    HideButtons(R.string.settings_hide_buttons, AppIcons.Delay),
    VolumeInPlayer(R.string.settings_volume_in_player, AppIcons.Volume),
    ControlsForOtherSpeakers(R.string.settings_controls_other_speakers, AppIcons.Devices),
    ShowLyrics(R.string.settings_show_lyrics, AppIcons.Lyrics),
    Colors(R.string.settings_colours, AppIcons.Colors),
    HomeLook(R.string.nav_home, AppIcons.Home),
    HomeRows(R.string.home_rows, AppIcons.Reorder),
    NowPlayingLook(R.string.settings_group_now_playing, AppIcons.Album),
    LyricsLook(R.string.settings_group_lyrics, AppIcons.Lyrics),
    LibraryLook(R.string.nav_library, AppIcons.Library),
    ReduceEffects(R.string.settings_reduce_effects, AppIcons.Effects),
    UseAsSpeaker(R.string.settings_use_as_speaker, AppIcons.SpeakerGroup),
    SpeakerName(R.string.settings_speaker_name, AppIcons.Speaker),
    SpeakerDelay(R.string.settings_speaker_delay, AppIcons.Delay),
    StreamFormat(R.string.settings_stream_format, AppIcons.StreamFormat),
    Stream24Bit(R.string.settings_stream_24_bit, AppIcons.Sound),
    MatchOutput(R.string.settings_match_output, AppIcons.Sound),
    HighSampleRates(R.string.settings_high_sample_rates, AppIcons.Sound),
    SignedInAs(R.string.settings_signed_in_as, AppIcons.Account),
    SwitchAccount(R.string.settings_switch_account, AppIcons.SwitchAccount),
    AutoSignIn(R.string.settings_auto_sign_in, AppIcons.Key),
    Server(R.string.settings_server, AppIcons.Server),
    ServerAddress(R.string.settings_server_address, AppIcons.Link),
    ClientCertificate(R.string.settings_client_certificate, AppIcons.Certificate),
    RemoveAccount(R.string.settings_remove_account, AppIcons.RemoveAccount),
    SignOut(R.string.settings_sign_out, AppIcons.SignOut),
    Version(R.string.settings_version, AppIcons.Version),
    CheckForReleases(R.string.settings_check_releases, AppIcons.NewRelease),
    CheckNow(R.string.settings_check_now, AppIcons.Refresh),
    Licences(R.string.settings_licences, AppIcons.Licenses),
    Diagnostics(R.string.settings_diagnostics, AppIcons.Diagnostics),
    ReportProblem(R.string.settings_report_problem, AppIcons.ReportProblem),
    RecordTouches(R.string.settings_record_touches, AppIcons.Diagnostics),
}

class SettingGroup(@StringRes val heading: Int?, vararg settings: Setting) {
    val settings: List<Setting> = settings.toList()
}

enum class SettingsSection(@StringRes val heading: Int?) {
    Main(null),
    DeviceAndAccount(R.string.settings_section_device_and_account),
    App(R.string.settings_section_app),
}

/** The categories top to bottom, each under its section's heading, and the groups of rows inside each. */
enum class SettingsCategory(
    val section: SettingsSection,
    @StringRes val label: Int,
    val icon: AppIcon,
    vararg groups: SettingGroup,
) {
    Playback(
        SettingsSection.Main,
        R.string.settings_category_playback,
        AppIcons.Playback,
        SettingGroup(R.string.settings_group_now_playing, Setting.OpenNowPlayingOnPlay, Setting.NowPlayingWhenIdle, Setting.HideButtons, Setting.VolumeInPlayer, Setting.ControlsForOtherSpeakers),
        SettingGroup(R.string.settings_group_lyrics, Setting.ShowLyrics),
    ),
    Appearance(
        SettingsSection.Main,
        R.string.settings_category_appearance,
        AppIcons.Appearance,
        SettingGroup(R.string.settings_group_look, Setting.Colors, Setting.HomeLook, Setting.NowPlayingLook, Setting.LyricsLook, Setting.LibraryLook),
        SettingGroup(R.string.nav_home, Setting.HomeRows),
        SettingGroup(R.string.settings_group_motion, Setting.ReduceEffects),
    ),
    ThisDevice(
        SettingsSection.DeviceAndAccount,
        R.string.settings_category_this_device,
        AppIcons.Television,
        SettingGroup(R.string.settings_group_speaker, Setting.UseAsSpeaker, Setting.SpeakerName, Setting.SpeakerDelay),
        SettingGroup(R.string.settings_group_audio, Setting.StreamFormat, Setting.Stream24Bit, Setting.MatchOutput, Setting.HighSampleRates),
    ),
    Account(
        SettingsSection.DeviceAndAccount,
        R.string.settings_category_account,
        AppIcons.Person,
        SettingGroup(R.string.settings_group_profile, Setting.SignedInAs, Setting.SwitchAccount, Setting.AutoSignIn),
        SettingGroup(R.string.settings_group_server, Setting.Server, Setting.ServerAddress, Setting.ClientCertificate),
        SettingGroup(null, Setting.RemoveAccount, Setting.SignOut),
    ),
    About(
        SettingsSection.App,
        R.string.settings_category_about,
        AppIcons.About,
        SettingGroup(null, Setting.Version, Setting.CheckForReleases, Setting.CheckNow, Setting.Licences, Setting.Diagnostics, Setting.ReportProblem, Setting.RecordTouches),
    ),
    ;

    val groups: List<SettingGroup> = groups.toList()
    val settings: List<Setting> = this.groups.flatMap { it.settings }
}

fun Setting.isShown(values: SettingsValues): Boolean = when (this) {
    Setting.SpeakerName, Setting.SpeakerDelay, Setting.StreamFormat -> values.useAsSpeaker
    Setting.Stream24Bit -> values.useAsSpeaker && values.streamFormat.hasDepthChoice
    Setting.MatchOutput -> values.useAsSpeaker && values.streamFormat.followsOutput
    Setting.HighSampleRates -> values.useAsSpeaker && values.highSampleRates != null && values.streamFormat != StreamFormat.OPUS
    Setting.ControlsForOtherSpeakers -> values.controlsForOtherSpeakers != null
    Setting.RecordTouches -> values.recordTouches != null
    Setting.ClientCertificate -> values.clientCertificate != null || values.certificateWanted
    Setting.RemoveAccount -> values.accounts.removable.isNotEmpty()
    Setting.CheckForReleases, Setting.CheckNow -> values.releases != null
    else -> true
}

/* Where the focus goes from a row that is not shown any more: after what was done on it, or just before a key reached it. */
internal fun Setting.givesFocusTo(values: SettingsValues): Setting? = when (this) {
    Setting.Stream24Bit, Setting.MatchOutput, Setting.HighSampleRates -> if (values.useAsSpeaker) Setting.StreamFormat else Setting.UseAsSpeaker
    Setting.SpeakerName, Setting.SpeakerDelay, Setting.StreamFormat -> Setting.UseAsSpeaker
    Setting.RemoveAccount -> Setting.SignOut
    Setting.ClientCertificate -> Setting.ServerAddress
    else -> null
}
