package online.soovee.tv;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A station of a playlist: HLS, DASH, Smooth Streaming, RTSP, or a plain stream over HTTP or UDP.
 * @param id  the key of its channel; the address itself may hold somebody's password and is written nowhere
 * @param hls read as HLS whatever the address looks like
 */
@UnstableApi
record OnlineFeed(String id, String address, Map<String, String> headers, boolean hls) implements Feed {
    private static final String BROWSER = "Mozilla/5.0 (Linux; Android) SooveeTV";

    static OnlineFeed of(String id, Playlist.Station station) {
        return new OnlineFeed(id, station.url(), station.headers(), station.url().toLowerCase(java.util.Locale.ROOT).matches(".*(?:\\.m3u8?(?:[?#].*)?|[?&](?:output|type|format)=(?:m3u8|hls).*)$"));
    }

    @Override
    public MediaSource source(Context context, BooleanSupplier active, Consumer<Map<Integer, TransportAudio.Kind>> heard) {
        Map<String, String> sent = new HashMap<>(headers);
        String agent = sent.remove("User-Agent");
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory().setUserAgent(agent != null ? agent : BROWSER)
                .setConnectTimeoutMs(8000).setReadTimeoutMs(8000).setAllowCrossProtocolRedirects(true).setDefaultRequestProperties(sent);
        Uri uri = Uri.parse(address);
        MediaItem.Builder item = new MediaItem.Builder().setUri(uri);
        if (hls) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (Util.inferContentType(uri) == C.CONTENT_TYPE_HLS) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        return new DefaultMediaSourceFactory(new DefaultDataSource.Factory(context, http)).createMediaSource(item.build());
    }

    /** Many addresses do not say what is behind them. */
    @Override
    public Feed otherwise() {
        return address.startsWith("http") ? new OnlineFeed(id, address, headers, !hls) : null;
    }
}
