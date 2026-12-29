package online.soovee.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.extractor.metadata.dvbsi.AppInfoTable;
import androidx.media3.ui.PlayerView;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** One station from the receiver on the screen. Comes back by itself after an outage; never tunes the receiver. */
@UnstableApi
final class LivePlayer {
    interface Watcher {
        /** The picture is there, for the first time or again. */
        void picture();
        /** Something to show about the format or the sounds has changed. */
        void facts();
        /** The broadcast tells the address of the station's page. */
        void page(String url);
        void waiting();
        void lost(boolean decoder, String code);
        void plain(String why);
    }

    final ExoPlayer player;
    final PlayerView view;
    private final ReceiverClient client;
    private URI address;
    private int service, turn;
    private Watcher watcher;
    private boolean likelySmall;
    /** The size is that of this channel, not of the last one. */
    private boolean sized;
    private final TrackSelectionParameters untouched;
    private final DescribedSound.Selector sounds;
    private boolean described;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Reconnect reconnect = new Reconnect();
    private volatile FrameRateEstimate rate = new FrameRateEstimate();
    private final Runnable start = this::start;
    private Map<Integer, TransportAudio.Kind> kinds = Collections.emptyMap();
    private SharpPicture sharp;
    private SurfaceView canvas;
    /** Whether a channel is smaller than Full HD, known from last time, so that it can start the right way. */
    private final SharedPreferences sizes;
    private SharpPicture.Mode wanted = SharpPicture.Mode.OFF;
    private volatile double measured;
    private boolean silent;
    private volatile boolean released;

    LivePlayer(Context context, ReceiverClient client, URI address, int service, boolean compatible, boolean likelySmall, Watcher watcher) {
        this.client = client;
        this.address = address;
        this.service = service;
        this.watcher = watcher;
        this.likelySmall = likelySmall;
        sizes = context.getSharedPreferences("sizes", Context.MODE_PRIVATE);
        DefaultRenderersFactory renderers = new DescribedSound().renderers(context).setEnableDecoderFallback(true);
        sounds = new DescribedSound.Selector(context);
        if (compatible) {
            renderers.forceDisableMediaCodecAsynchronousQueueing();
            renderers.setMediaCodecSelector((mime, secure, tunnel) -> {
                List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> codecs =
                        new ArrayList<>(MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunnel));
                codecs.sort(Comparator.comparing(info -> !info.softwareOnly));
                return codecs;
            });
        }
        // A live stream comes no faster than it plays, so whatever is asked for here is waited for at every channel change.
        // After a gap more is gathered, so that a weak network does not stop it again and again.
        player = new ExoPlayer.Builder(context, renderers).setTrackSelector(sounds).setLoadControl(new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, 1200, 2000).build()).build();
        untouched = player.getTrackSelectionParameters();
        view = new PlayerView(context);
        // The last picture stays while the stream is being found again.
        view.setKeepContentOnPlayerReset(true);
        // Before the player comes: its buttons would flash up at every channel change.
        view.setUseController(false);
        view.setPlayer(player);
        player.addListener(new Listener());
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onVideoDecoderInitialized(EventTime time, String decoder, long at, long took) {
                online.soovee.tv.Events.add("decoder " + decoder);
            }

            @Override
            public void onDroppedVideoFrames(EventTime time, int count, long elapsed) {
                online.soovee.tv.Events.add("dropped " + count + " in " + elapsed + " ms");
                if (sharp != null) sharp.dropped(count);
            }
        });
        player.setVideoFrameMetadataListener((at, release, format, media) -> {
            if (format.frameRate > 0 || measured > 0) return;
            double fps = rate.add(at);
            if (fps > 0) main.post(() -> {
                if (released || measured > 0) return;
                measured = fps;
                watcher.facts();
            });
        });
        start();
    }

    /** Nothing plays until {@link #change}; the player stays, because building it anew takes most of a second. */
    void rest() {
        turn++;
        main.removeCallbacksAndMessages(null);
        player.stop();
        player.clearMediaItems();
        if (!silent) return;
        silent = false;
        (canvas != null ? canvas : view.getVideoSurfaceView()).setVisibility(View.VISIBLE);
    }

    void change(URI to, int number, boolean small, Watcher by) {
        address = to;
        service = number;
        likelySmall = small;
        watcher = by;
        sized = false;
        measured = 0;
        kinds = Collections.emptyMap();
        sounds.kinds(kinds);
        reconnect = new Reconnect();
        rate = new FrameRateEstimate();
        player.setTrackSelectionParameters(untouched);
        sharp(wanted);
        start();
    }

    private void start() {
        if (released || silent) return;
        int mine = ++turn;
        player.setMediaSource(new ProgressiveMediaSource.Factory(() -> new ReceiverDataSource(client, () -> !released && mine == turn, service,
                heard -> main.post(() -> {
                    if (released || mine != turn) return;
                    kinds = heard;
                    sounds.kinds(heard);
                    if (described) described(true); // a sound taken for safety before this was known
                    protect();
                    watcher.facts();
                }))).setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(0) {
                    @Override
                    public long getRetryDelayMsFor(LoadErrorInfo error) {
                        return C.TIME_UNSET;
                    }
                }).createMediaSource(MediaItem.fromUri(Uri.parse(address.toString()))));
        Events.add("stream asked for");
        player.prepare();
        player.play();
    }

    private void again(PlaybackException error) {
        if (released || silent) return;
        if (error != null && error.errorCode >= 4000 && error.errorCode < 5000) {
            watcher.lost(true, error.getErrorCodeName());
            return;
        }
        String code = error == null ? "END_OF_STREAM" : error.getErrorCodeName();
        long wait = reconnect.next(SystemClock.elapsedRealtime());
        Events.add("stream " + code + (wait < 0 ? ", giving up" : ", again in " + wait));
        if (wait < 0) {
            watcher.lost(false, code);
            return;
        }
        watcher.waiting();
        main.removeCallbacks(start);
        main.postDelayed(start, wait);
    }

    /** The station's page plays something itself: decoder and tuner are let go, and taken again afterwards. */
    void silent(boolean on) {
        if (released || silent == on) return;
        silent = on;
        Events.add(on ? "live makes way" : "live back");
        main.removeCallbacks(start);
        // The surface itself: only then does the last picture not show through the page.
        (canvas != null ? canvas : view.getVideoSurfaceView()).setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        if (on) player.stop();
        else start();
    }

    boolean silent() {
        return silent;
    }

    /** As the person wants it; used only where the picture is small enough for it to help. */
    void sharp(SharpPicture.Mode mode) {
        wanted = mode;
        VideoSize size = player.getVideoSize();
        boolean small = sized ? SharpPicture.helps(size.width, size.height) : sizes.getBoolean(address.getPath(), likelySmall);
        apply(small ? mode : SharpPicture.Mode.OFF);
    }

    boolean full() {
        VideoSize size = player.getVideoSize();
        return sized && !SharpPicture.helps(size.width, size.height);
    }

    private void apply(SharpPicture.Mode mode) {
        if (released) return;
        SurfaceView screen = (SurfaceView) view.getVideoSurfaceView();
        ViewGroup around = (ViewGroup) screen.getParent();
        // The decoder settles its kind of pictures as it starts, and the direct kind is slow for the graphics chip to
        // read (eight a second). So it has to start anew whenever the way changes.
        boolean anew = sized && !silent && (mode == SharpPicture.Mode.OFF) != (sharp == null);
        if (anew) player.stop();
        if (mode == SharpPicture.Mode.OFF) {
            if (sharp == null) return;
            player.clearVideoSurface();
            sharp.release();
            sharp = null;
            around.removeView(canvas);
            canvas = null;
            screen.setVisibility(silent ? View.INVISIBLE : View.VISIBLE);
            player.setVideoSurfaceView(screen);
        } else if (sharp != null) {
            sharp.mode(mode);
        } else {
            player.clearVideoSurface();
            canvas = new SurfaceView(view.getContext());
            around.addView(canvas, around.indexOfChild(screen) + 1, new ViewGroup.LayoutParams(screen.getLayoutParams()));
            SharpPicture[] made = new SharpPicture[1];
            made[0] = new SharpPicture(canvas, mode, input -> {
                if (released || sharp != made[0]) return;
                player.setVideoSurface(input);
                screen.setVisibility(View.INVISIBLE);
            }, why -> {
                if (released || sharp != made[0]) return;
                sharp(SharpPicture.Mode.OFF);
                watcher.plain(why);
            });
            sharp = made[0];
            sharp.size(player.getVideoSize().width, player.getVideoSize().height);
            if (silent) canvas.setVisibility(View.INVISIBLE);
        }
        if (anew) start();
    }

    /** What is known of the picture and sound, or empty. */
    String facts() {
        String facts = PlaybackFacts.tracks(player.getCurrentTracks());
        return measured > 0 ? facts.replace("fps neznámé", String.format(java.util.Locale.ROOT, "%.2f fps (měřeno)", measured)) : facts;
    }

    void release() {
        released = true;
        main.removeCallbacksAndMessages(null);
        view.setPlayer(null);
        player.clearVideoSurface();
        player.release();
        if (sharp != null) sharp.release();
        sharp = null;
    }

    private final class Listener implements Player.Listener {
        @Override
        public void onMetadata(Metadata metadata) {
            for (int i = 0; i < metadata.length(); i++)
                if (metadata.get(i) instanceof AppInfoTable page && !released
                        && (page.controlCode == AppInfoTable.CONTROL_CODE_AUTOSTART || page.controlCode == AppInfoTable.CONTROL_CODE_PRESENT))
                    watcher.page(page.url);
        }

        @Override
        public void onTracksChanged(Tracks tracks) {
            if (!tracks.isEmpty()) Events.add("sample formats known");
            protect();
            watcher.facts();
        }

        @Override
        public void onVideoSizeChanged(VideoSize size) {
            if (size.width == 0) return; // stopped for a moment
            sized = true;
            sizes.edit().putBoolean(address.getPath(), SharpPicture.helps(size.width, size.height)).apply();
            sharp(wanted);
            if (sharp != null) sharp.size(size.width, size.height);
        }

        @Override
        public void onRenderedFirstFrame() {
            reconnect.picture(SystemClock.elapsedRealtime());
            watcher.picture();
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            // A live stream has no end: the receiver has closed it.
            if (state == Player.STATE_ENDED) again(null);
            if (state == Player.STATE_BUFFERING && sized) Events.add("ran dry");
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            again(error);
        }
    }

    // Sounds: a commentary that only makes sense mixed into the main sound must never play alone

    TransportAudio.Kind kind(Format format) {
        TransportAudio.Kind kind = kinds.get(TransportAudio.trackPid(format.id));
        if (kind != null) return kind;
        return (format.roleFlags & C.ROLE_FLAG_DESCRIBES_VIDEO) != 0 ? TransportAudio.Kind.AD_UNKNOWN : TransportAudio.Kind.MAIN;
    }

    boolean standalone(Format format) {
        TransportAudio.Kind kind = kind(format);
        return kind != TransportAudio.Kind.DEPENDENT && kind != TransportAudio.Kind.AD_UNKNOWN;
    }

    /** The description for the blind, wherever a station sends one, until it is switched off. */
    void described(boolean on) {
        described = on;
        // A sound chosen by hand would win over the pair.
        if (on) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build());
        sounds.described(on);
    }

    boolean described() {
        return described;
    }

    /** Whether the station describes now, by a voice of its own or by a finished mixture. */
    boolean describes() {
        return DescribedSound.pair(heard(), kinds) != null;
    }

    private List<DescribedSound.Sound> heard() {
        List<DescribedSound.Sound> formats = new ArrayList<>();
        for (Tracks.Group group : player.getCurrentTracks().getGroups())
            if (group.getType() == C.TRACK_TYPE_AUDIO) formats.add(group.isTrackSupported(0) ? DescribedSound.Sound.of(group.getTrackFormat(0)) : null);
        return formats;
    }

    private void protect() {
        if (described && describes()) return; // the commentary has its main sound
        boolean alone = false;
        TrackSelectionOverride sound = null, mixed = null;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                Format format = group.getTrackFormat(i);
                if (group.isTrackSelected(i) && !standalone(format)) alone = true;
                if (sound == null && kind(format) == TransportAudio.Kind.MAIN) sound = new TrackSelectionOverride(group.getMediaTrackGroup(), i);
                if (mixed == null && kind(format) == TransportAudio.Kind.COMPLETE_AD) mixed = new TrackSelectionOverride(group.getMediaTrackGroup(), i);
            }
        }
        if (!alone) return;
        TrackSelectionOverride safe = sound != null ? sound : mixed;
        var wanted = player.getTrackSelectionParameters().buildUpon();
        if (safe != null) wanted.setOverrideForType(safe);
        else wanted.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true);
        player.setTrackSelectionParameters(wanted.build());
    }
}
