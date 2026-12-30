package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreTime
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.SwitchAccount
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Troubleshoot
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.ui.graphics.vector.ImageVector
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.StreamFormat

enum class Setting(@StringRes val label: Int, val icon: ImageVector) {
    OpenNowPlayingOnPlay(R.string.settings_open_now_playing_on_play, Icons.Rounded.OpenInFull),
    NowPlayingWhenIdle(R.string.settings_now_playing_when_idle, Icons.Rounded.Timer),
    VolumeInPlayer(R.string.settings_volume_in_player, Icons.AutoMirrored.Rounded.VolumeUp),
    ShowLyrics(R.string.settings_show_lyrics, Icons.Rounded.Lyrics),
    Colors(R.string.settings_colours, Icons.Rounded.Palette),
    HomeLook(R.string.nav_home, Icons.Rounded.Home),
    NowPlayingLook(R.string.settings_group_now_playing, Icons.Rounded.Album),
    LibraryLook(R.string.nav_library, Icons.Rounded.LibraryMusic),
    ReduceEffects(R.string.settings_reduce_effects, Icons.Rounded.Animation),
    UseAsSpeaker(R.string.settings_use_as_speaker, Icons.Rounded.SpeakerGroup),
    SpeakerName(R.string.settings_speaker_name, Icons.Rounded.Speaker),
    SpeakerDelay(R.string.settings_speaker_delay, Icons.Rounded.MoreTime),
    StreamFormat(R.string.settings_stream_format, Icons.Rounded.DataUsage),
    MatchOutput(R.string.settings_match_output, Icons.Rounded.GraphicEq),
    SignedInAs(R.string.settings_signed_in_as, Icons.Rounded.AccountCircle),
    SwitchAccount(R.string.settings_switch_account, Icons.Rounded.SwitchAccount),
    AutoSignIn(R.string.settings_auto_sign_in, Icons.Rounded.Key),
    Server(R.string.settings_server, Icons.Rounded.Dns),
    ServerAddress(R.string.settings_server_address, Icons.Rounded.Link),
    ClientCertificate(R.string.settings_client_certificate, Icons.Rounded.VerifiedUser),
    RemoveAccount(R.string.settings_remove_account, Icons.Rounded.PersonRemove),
    SignOut(R.string.settings_sign_out, Icons.AutoMirrored.Rounded.Logout),
    Version(R.string.settings_version, Icons.Rounded.Numbers),
    CheckForReleases(R.string.settings_check_releases, Icons.Rounded.NewReleases),
    CheckNow(R.string.settings_check_now, Icons.Rounded.Refresh),
    Licences(R.string.settings_licences, Icons.Rounded.Description),
    Diagnostics(R.string.settings_diagnostics, Icons.Rounded.Troubleshoot),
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
    val icon: ImageVector,
    vararg groups: SettingGroup,
) {
    Playback(
        SettingsSection.Main,
        R.string.settings_category_playback,
        Icons.Rounded.PlayCircle,
        SettingGroup(R.string.settings_group_now_playing, Setting.OpenNowPlayingOnPlay, Setting.NowPlayingWhenIdle, Setting.VolumeInPlayer),
        SettingGroup(R.string.settings_group_lyrics, Setting.ShowLyrics),
    ),
    Appearance(
        SettingsSection.Main,
        R.string.settings_category_appearance,
        Icons.Rounded.Brush,
        SettingGroup(R.string.settings_group_look, Setting.Colors, Setting.HomeLook, Setting.NowPlayingLook, Setting.LibraryLook),
        SettingGroup(R.string.settings_group_motion, Setting.ReduceEffects),
    ),
    ThisDevice(
        SettingsSection.DeviceAndAccount,
        R.string.settings_category_this_device,
        Icons.Rounded.Tv,
        SettingGroup(R.string.settings_group_speaker, Setting.UseAsSpeaker, Setting.SpeakerName, Setting.SpeakerDelay),
        SettingGroup(R.string.settings_group_audio, Setting.StreamFormat, Setting.MatchOutput),
    ),
    Account(
        SettingsSection.DeviceAndAccount,
        R.string.settings_category_account,
        Icons.Rounded.Person,
        SettingGroup(R.string.settings_group_profile, Setting.SignedInAs, Setting.SwitchAccount, Setting.AutoSignIn),
        SettingGroup(R.string.settings_group_server, Setting.Server, Setting.ServerAddress, Setting.ClientCertificate),
        SettingGroup(null, Setting.RemoveAccount, Setting.SignOut),
    ),
    About(
        SettingsSection.App,
        R.string.settings_category_about,
        Icons.Rounded.Info,
        SettingGroup(null, Setting.Version, Setting.CheckForReleases, Setting.CheckNow, Setting.Licences, Setting.Diagnostics),
    ),
    ;

    val groups: List<SettingGroup> = groups.toList()
    val settings: List<Setting> = this.groups.flatMap { it.settings }
}

fun Setting.isShown(values: SettingsValues): Boolean = when (this) {
    Setting.SpeakerName, Setting.SpeakerDelay, Setting.StreamFormat -> values.useAsSpeaker
    Setting.MatchOutput -> values.useAsSpeaker && values.streamFormat != StreamFormat.SMALLER
    Setting.ClientCertificate -> values.clientCertificate != null || values.certificateWanted
    Setting.RemoveAccount -> values.accounts.removable.isNotEmpty()
    Setting.CheckForReleases, Setting.CheckNow -> values.releases != null
    else -> true
}
