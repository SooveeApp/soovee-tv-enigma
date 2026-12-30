package online.soovee.tv;

import android.content.Context;
import android.os.Handler;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.MediaClock;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;

/**
 * Two sounds of one station at once: the main one goes to the loudspeaker, the commentary is decoded beside it and laid
 * into it. One output only, so the two cannot drift apart.
 */
@UnstableApi
final class DescribedSound {
    /** On the player's thread only. */
    private final SoundMix mix = new SoundMix(new Commentary());

    // Which sounds

    /** Chooses the main sound and the commentary together; otherwise as usual. */
    static final class Selector extends DefaultTrackSelector {
        private volatile Map<Integer, TransportAudio.Kind> kinds = Collections.emptyMap();
        private volatile boolean described;

        Selector(Context context) {
            super(context);
        }

        void kinds(Map<Integer, TransportAudio.Kind> told) {
            kinds = told;
            if (described) invalidate();
        }

        void described(boolean on) {
            if (described == on) return;
            described = on;
            invalidate();
        }

        @Override
        protected ExoTrackSelection.Definition[] selectAllTracks(MappedTrackInfo mapped, int[][][] support, int[] mixed, Parameters wanted)
                throws ExoPlaybackException {
            ExoTrackSelection.Definition[] chosen = super.selectAllTracks(mapped, support, mixed, wanted);
            int main = -1, beside = -1;
            for (int i = 0; i < mapped.getRendererCount(); i++) {
                if (mapped.getRendererType(i) != C.TRACK_TYPE_AUDIO) continue;
                if (main < 0) main = i;
                else beside = i;
            }
            if (beside < 0) return chosen;
            chosen[beside] = null;
            if (!described) return chosen;
            TrackGroupArray groups = mapped.getTrackGroups(main);
            java.util.List<Sound> sounds = new ArrayList<>();
            for (int i = 0; i < groups.length; i++) {
                Format format = groups.get(i).getFormat(0);
                sounds.add(mapped.getTrackSupport(main, i, 0) == C.FORMAT_HANDLED ? Sound.of(format) : null);
            }
            int[] pair = pair(sounds, kinds);
            if (pair == null) return chosen;
            chosen[main] = new ExoTrackSelection.Definition(group(groups, pair[0]), 0);
            if (pair[1] >= 0) chosen[beside] = new ExoTrackSelection.Definition(group(groups, pair[1]), 0);
            return chosen;
        }

        private static TrackGroup group(TrackGroupArray groups, int at) {
            return groups.get(at);
        }
    }

    /**
     * The sound to play and the commentary to lay into it, -1 when the station has mixed them itself. Null when the
     * station describes nothing now. A sound in Dolby goes out as it is and nothing can be laid into it.
     */
    static int[] pair(java.util.List<Sound> sounds, Map<Integer, TransportAudio.Kind> kinds) {
        int voice = -1, whole = -1;
        for (int i = 0; i < sounds.size(); i++) {
            TransportAudio.Kind kind = sounds.get(i) == null ? null : kinds.get(sounds.get(i).pid());
            if (kind == TransportAudio.Kind.DEPENDENT && voice < 0) voice = i;
            if (kind == TransportAudio.Kind.COMPLETE_AD && whole < 0) whole = i;
        }
        if (whole >= 0) return new int[]{whole, -1};
        if (voice < 0) return null;
        int main = -1;
        for (int i = 0; i < sounds.size(); i++) {
            Sound sound = sounds.get(i);
            if (sound == null || sound.dolby() || kinds.getOrDefault(sound.pid(), TransportAudio.Kind.MAIN) != TransportAudio.Kind.MAIN) continue;
            if (main < 0) main = i;
            if (java.util.Objects.equals(sound.language(), sounds.get(voice).language())) return new int[]{i, voice};
        }
        return main < 0 ? null : new int[]{main, voice};
    }

    record Sound(int pid, String language, boolean dolby) {
        static Sound of(Format format) {
            String kind = format.sampleMimeType;
            return new Sound(TransportAudio.trackPid(format.id), format.language, MimeTypes.AUDIO_AC3.equals(kind) || MimeTypes.AUDIO_E_AC3.equals(kind)
                    || MimeTypes.AUDIO_E_AC3_JOC.equals(kind) || MimeTypes.AUDIO_AC4.equals(kind));
        }
    }

    // The two of them

    DefaultRenderersFactory renderers(Context context) {
        return new DefaultRenderersFactory(context) {
            /** With another screen comes a new decoder: the old one would keep its kind of pictures (see LivePlayer.apply). */
            @Override
            protected void buildVideoRenderers(Context context, int extensions, MediaCodecSelector codecs, boolean fallback, Handler handler,
                                               androidx.media3.exoplayer.video.VideoRendererEventListener listener, long joining, ArrayList<Renderer> out) {
                out.add(new androidx.media3.exoplayer.video.MediaCodecVideoRenderer(context, getCodecAdapterFactory(), codecs, joining, fallback, handler, listener,
                        MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY) {
                    @Override
                    protected boolean codecNeedsSetOutputSurfaceWorkaround(String name) {
                        return true;
                    }
                });
            }

            @Override
            protected AudioSink buildAudioSink(Context context, boolean floats, boolean parameters) {
                return new Main(super.buildAudioSink(context, floats, parameters));
            }

            @Override
            protected void buildAudioRenderers(Context context, int extensions, MediaCodecSelector codecs, boolean fallback, AudioSink sink,
                                               Handler handler, AudioRendererEventListener listener, ArrayList<Renderer> out) {
                super.buildAudioRenderers(context, extensions, codecs, fallback, sink, handler, listener, out);
                out.add(new Beside(context, codecs, fallback, new Store(new DefaultAudioSink.Builder(context).build())));
            }
        };
    }

    /** Decodes the commentary. The player neither waits for it nor takes the time from it. */
    private static final class Beside extends MediaCodecAudioRenderer {
        Beside(Context context, MediaCodecSelector codecs, boolean fallback, AudioSink store) {
            super(context, codecs, fallback, null, null, store);
        }

        @Override
        public String getName() {
            return "Commentary";
        }

        @Override
        public MediaClock getMediaClock() {
            return null;
        }

        @Override
        public boolean isReady() {
            return true;
        }
    }

    private static boolean plain(Format format) {
        return MimeTypes.AUDIO_RAW.equals(format.sampleMimeType) && format.pcmEncoding == C.ENCODING_PCM_16BIT;
    }

    /** Where the decoded commentary goes instead of a loudspeaker. */
    private final class Store extends ForwardingAudioSink {
        private Format format;

        Store(AudioSink silent) {
            super(silent);
        }

        @Override
        public void configure(Format input, int size, int[] channels) {
            format = plain(input) ? input : null;
            Events.add("commentary " + input.sampleRate + " Hz, " + input.channelCount + " ch" + (format != null ? "" : ", unusable"));
        }

        @Override
        public boolean handleBuffer(ByteBuffer buffer, long time, int units) {
            if (format != null && !mix.voice(buffer, format.channelCount, format.sampleRate, time)) return false;
            buffer.position(buffer.limit());
            return true;
        }

        @Override public void flush() { mix.silence(); }
        @Override public void reset() { mix.silence(); }
        @Override public void release() { mix.silence(); super.release(); }
        @Override public void play() { }
        @Override public void pause() { }
        @Override public void playToEndOfStream() { }
        @Override public void handleDiscontinuity() { }
        @Override public boolean isEnded() { return true; }
        @Override public boolean hasPendingData() { return true; }
        @Override public long getCurrentPositionUs(boolean ended) { return CURRENT_POSITION_NOT_SET; }
    }

    /** The loudspeaker, with the commentary laid in on the way. */
    private final class Main extends ForwardingAudioSink {
        private long told;

        Main(AudioSink speaker) {
            super(speaker);
        }

        @Override
        public void configure(Format input, int size, int[] channels) throws ConfigurationException {
            super.configure(input, size, channels);
            mix.format(input.channelCount, plain(input) ? input.sampleRate : 0);
        }

        @Override
        public boolean handleBuffer(ByteBuffer buffer, long time, int units) throws InitializationException, WriteException {
            long now = SystemClock.elapsedRealtime();
            ByteBuffer ready = mix.ready(buffer, time, now);
            if (ready == null || !super.handleBuffer(ready, time, units)) return false;
            mix.taken();
            if (now - told > 10_000) {
                told = now;
                String what = mix.told();
                if (what != null) Events.add(what);
            }
            return true;
        }

        @Override
        public void flush() {
            mix.flush();
            super.flush();
        }

        @Override
        public void reset() {
            mix.flush();
            super.reset();
        }
    }
}
