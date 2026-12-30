package online.soovee.tv;

import android.content.Context;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.MediaSource;

import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Where the picture of a channel comes from: the receiver at home or an address from a playlist. */
@UnstableApi
interface Feed {
    /** What is remembered about its picture goes by this. */
    String id();

    /**
     * @param active false once nobody wants it any more
     * @param heard  told what kinds of sound the broadcast announces, by their numbers
     */
    MediaSource source(Context context, BooleanSupplier active, Consumer<Map<Integer, TransportAudio.Kind>> heard);

    /** Another way to read the same when the first one does not understand it, or null. */
    default Feed otherwise() {
        return null;
    }
}
