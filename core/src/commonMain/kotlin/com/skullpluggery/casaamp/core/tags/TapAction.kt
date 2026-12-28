package com.skullpluggery.casaamp.core.tags

/* `leaderId` is whose queue it plays: its own unless it plays along in a group. `playsQueue` is false for music that
   does not come from Music Assistant, which cannot be moved. */
data class TapSpeaker(
    val id: String,
    val leaderId: String = id,
    val isPlaying: Boolean = false,
    val playsQueue: Boolean = false,
    val holdsMusic: Boolean = false,
)

sealed interface TapAction {
    data class Play(val item: String, val speakerId: String) : TapAction
    data class Move(val speakerId: String) : TapAction
    data class Resume(val speakerId: String) : TapAction

    /* It plays already: starting it again would only interrupt the music. */
    data class Keep(val speakerId: String) : TapAction
    data class NothingToResume(val speakerId: String) : TapAction
    data object SpeakerMissing : TapAction
    data object NoSpeaker : TapAction
}

/* `tagged` is the tag's speaker and `selected` the one selected here, each null while it is not here to play. */
fun tapAction(tag: PlayTag, tagged: TapSpeaker?, selected: TapSpeaker?): TapAction {
    val speaker = if (tag.speaker == null) selected ?: return TapAction.NoSpeaker else tagged ?: return TapAction.SpeakerMissing
    return when {
        tag.item != null -> TapAction.Play(tag.item, speaker.id)
        selected != null && selected.isPlaying && selected.playsQueue && selected.leaderId != speaker.leaderId -> TapAction.Move(speaker.id)
        speaker.isPlaying -> TapAction.Keep(speaker.id)
        speaker.holdsMusic -> TapAction.Resume(speaker.id)
        else -> TapAction.NothingToResume(speaker.id)
    }
}
