package online.soovee.tv;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;

import java.net.URI;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The broadcast as the receiver sends it on, one connection for each attempt. */
@UnstableApi
record ReceiverFeed(ReceiverClient client, URI address, int service) implements Feed {
    @Override
    public String id() {
        return address.getPath();
    }

    @Override
    public MediaSource source(Context context, BooleanSupplier active, Consumer<Map<Integer, TransportAudio.Kind>> heard) {
        return new ProgressiveMediaSource.Factory(() -> new ReceiverDataSource(client, active, service, heard))
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(0) {
                    @Override
                    public long getRetryDelayMsFor(LoadErrorInfo error) {
                        return C.TIME_UNSET;
                    }
                }).createMediaSource(MediaItem.fromUri(Uri.parse(address.toString())));
    }
}
