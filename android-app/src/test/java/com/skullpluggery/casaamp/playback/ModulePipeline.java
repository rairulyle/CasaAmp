package com.skullpluggery.casaamp.playback;

import io.music_assistant.sendspin.api.AudioSink;
import io.music_assistant.sendspin.api.DecoderFactory;
import io.music_assistant.sendspin.api.MonotonicClock;
import io.music_assistant.sendspin.api.OutputStats;
import io.music_assistant.sendspin.audio.AudioPipeline;
import io.music_assistant.sendspin.audio.StreamAction;
import io.music_assistant.sendspin.audio.StreamPhase;
import io.music_assistant.sendspin.clock.ClockSync;
import io.music_assistant.sendspin.wire.AudioChunk;
import io.music_assistant.sendspin.wire.ServerTimePayload;
import io.music_assistant.sendspin.wire.StreamStartPlayer;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.jvm.functions.Function1;
import kotlinx.coroutines.flow.Flow;

/* The module's own audio loop, for tests. It is internal to the module, which only Kotlin enforces: hence Java. */
final class ModulePipeline {
    private final AudioPipeline pipeline;

    /* The server's clock is the local one. */
    ModulePipeline(AudioSink sink, DecoderFactory decoders, MonotonicClock clock) {
        this(sink, decoders, clock, stats -> Unit.INSTANCE);
    }

    ModulePipeline(AudioSink sink, DecoderFactory decoders, MonotonicClock clock, Function1<OutputStats, Unit> onOutputStats) {
        ClockSync clockSync = new ClockSync(clock);
        clockSync.onReply(new ServerTimePayload(0, 500, 500), 1_000L);
        clockSync.endBurst(true);
        pipeline = new AudioPipeline(sink, decoders, clockSync, clock, 10_000_000, onOutputStats);
    }

    Object run(Continuation<?> continuation) {
        return pipeline.run(continuation);
    }

    Flow<?> events() {
        return pipeline.getEvents();
    }

    boolean isPlaying() {
        return pipeline.getPhase() == StreamPhase.Playing;
    }

    void setAlone(boolean alone) {
        pipeline.setAlone(alone);
    }

    boolean isAdjusted() {
        return pipeline.getStatus().getValue().getAdjusted();
    }

    void start(int sampleRate) {
        start(sampleRate, 16);
    }

    void start(int sampleRate, int bitDepth) {
        pipeline.apply(new StreamAction.StartFresh(new StreamStartPlayer("pcm", sampleRate, 2, bitDepth, null)));
    }

    void changeFormat(int sampleRate) {
        pipeline.apply(new StreamAction.Continue(pcm(sampleRate)));
    }

    void clear() {
        pipeline.apply(StreamAction.Clear.INSTANCE);
    }

    void end() {
        pipeline.apply(StreamAction.End.INSTANCE);
    }

    void receive(long dueAtMicros, byte[] pcm) {
        pipeline.onAudio(new AudioChunk(dueAtMicros, pcm, 0));
    }

    private static StreamStartPlayer pcm(int sampleRate) {
        return new StreamStartPlayer("pcm", sampleRate, 2, 16, null);
    }
}
