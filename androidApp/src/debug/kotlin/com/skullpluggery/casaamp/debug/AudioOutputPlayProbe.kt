package com.skullpluggery.casaamp.debug

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import java.nio.ByteBuffer

private const val PLAY_MILLIS = 4_000L
private const val PAUSE_MILLIS = 1_000L
private const val CHUNK_MILLIS = 20

internal fun runPlayProbe(audioManager: AudioManager, only: Int) {
    candidatesToRun(only).forEach { candidate ->
        val tag = "PLAY ${candidate.number} ${candidate.label}"
        val skip = skipReason(candidate)
        if (skip != null) {
            probeLog("$tag skipped: $skip")
        } else {
            probeLog("$tag opening")
            runCatching { playSilence(audioManager, candidate, tag) }
                .onFailure { probeLog("$tag failed ${it.javaClass.name}: ${it.message}") }
            SystemClock.sleep(PAUSE_MILLIS)
        }
    }
    probeLog("PLAY done")
}

private fun skipReason(candidate: PlayCandidate): String? = when {
    Build.VERSION.SDK_INT < candidate.minSdk -> "needs API ${candidate.minSdk}"
    candidate.path == ProbePath.OFFLOAD && !offloadSupported(candidate) -> "isOffloadedPlaybackSupported=false"
    else -> null
}

private fun offloadSupported(candidate: PlayCandidate): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        AudioManager.isOffloadedPlaybackSupported(candidateFormat(candidate), mediaAttributes)

private fun candidateFormat(candidate: PlayCandidate) =
    pcmFormat(candidate.encoding, candidate.sampleRate, candidate.layout.channelMask)

private fun buildTrack(audioManager: AudioManager, candidate: PlayCandidate): AudioTrack {
    val builder = AudioTrack.Builder()
        .setAudioFormat(candidateFormat(candidate))
        .setTransferMode(AudioTrack.MODE_STREAM)
    when (candidate.path) {
        ProbePath.PLAIN -> builder.setAudioAttributes(mediaAttributes)
        ProbePath.OFFLOAD -> {
            builder.setAudioAttributes(mediaAttributes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setOffloadedPlayback(true)
        }
        ProbePath.TUNNEL -> {
            val session = audioManager.generateAudioSessionId()
            check(session > 0) { "generateAudioSessionId returned $session" }
            builder.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setFlags(AudioAttributes.FLAG_HW_AV_SYNC)
                    .build(),
            )
            builder.setSessionId(session)
        }
    }
    return builder.build()
}

private fun routedName(track: AudioTrack): String? = track.routedDevice?.let { deviceTypeName(it.type) }

private fun playSilence(audioManager: AudioManager, candidate: PlayCandidate, tag: String) {
    val track = buildTrack(audioManager, candidate)
    try {
        val offloaded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) track.isOffloadedPlayback.toString() else "n/a"
        probeLog(
            "$tag opened sampleRate=${track.sampleRate} audioFormat=${encodingName(track.audioFormat)} " +
                "channelCount=${track.channelCount} bufferSizeInFrames=${track.bufferSizeInFrames} isOffloadedPlayback=$offloaded",
        )
        track.play()
        val chunk = ByteBuffer.wrap(silenceChunk(candidate, CHUNK_MILLIS))
        val chunkFrames = chunk.capacity() / candidate.frameSize
        var framesWritten = 0L
        val start = SystemClock.elapsedRealtime()
        var first = true
        while (SystemClock.elapsedRealtime() - start < PLAY_MILLIS) {
            if (!chunk.hasRemaining()) {
                chunk.clear()
                framesWritten += chunkFrames
            }
            val written = if (candidate.path == ProbePath.TUNNEL) {
                track.write(
                    chunk,
                    chunk.remaining(),
                    AudioTrack.WRITE_NON_BLOCKING,
                    frameTimestampNs(framesWritten, candidate.sampleRate),
                )
            } else {
                track.write(chunk, chunk.remaining(), AudioTrack.WRITE_NON_BLOCKING)
            }
            check(written >= 0) { "write returned $written" }
            if (first) {
                first = false
                probeLog("$tag playing routedDevice=${routedName(track)}")
            }
            if (written == 0) SystemClock.sleep(5)
        }
        probeLog(
            "$tag finished routedDevice=${routedName(track)} underrunCount=${track.underrunCount} " +
                "playbackHeadPosition=${track.playbackHeadPosition}",
        )
        track.stop()
    } finally {
        track.release()
    }
}
