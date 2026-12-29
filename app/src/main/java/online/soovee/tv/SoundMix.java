package online.soovee.tv;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** What goes to the loudspeaker for each piece of the main sound: the piece itself, or its copy with the commentary. */
final class SoundMix {
    /** How long the main sound may wait for the commentary before it goes on without it, in ms. */
    static final long PATIENCE = 150;

    private final Commentary commentary;
    /** The commentary is coming. */
    private boolean speaking;
    private int channels, rate;
    /** The piece the decoder keeps offering until it is taken, and what the loudspeaker was handed for it. */
    private ByteBuffer offered, handed, copy;
    private long since;
    private int mixed, late;

    SoundMix(Commentary commentary) {
        this.commentary = commentary;
    }

    /** The main sound; a rate of 0 for one nothing can be laid into. */
    void format(int channels, int rate) {
        this.channels = channels;
        this.rate = rate;
    }

    /** The commentary, false when there is enough of it for now. */
    boolean voice(ByteBuffer buffer, int channels, int rate, long time) {
        if (commentary.full()) return false;
        // Said with every piece: a flushed decoder goes on without telling its format again.
        speaking = true;
        commentary.add(samples(buffer), channels, rate, time);
        return true;
    }

    void silence() {
        speaking = false;
        commentary.clear();
    }

    /** What to hand to the loudspeaker, null to wait a little. It must get the same until it has taken it all. */
    ByteBuffer ready(ByteBuffer buffer, long time, long now) {
        if (offered == buffer) return handed;
        if (!speaking || rate == 0) {
            offered = buffer;
            return handed = buffer;
        }
        long end = time + buffer.remaining() / 2 / channels * 1_000_000L / rate;
        if (commentary.until() < end) {
            if (since == 0) since = now;
            if (now - since < PATIENCE) return null;
            late++;
        } else {
            since = 0;
            mixed++;
        }
        short[] sound = samples(buffer);
        commentary.mix(sound, channels, rate, time);
        if (copy == null || copy.capacity() < sound.length * 2) copy = ByteBuffer.allocateDirect(sound.length * 2).order(ByteOrder.nativeOrder());
        copy.clear();
        copy.asShortBuffer().put(sound);
        copy.limit(sound.length * 2);
        offered = buffer;
        return handed = copy;
    }

    /** The loudspeaker has it all. */
    void taken() {
        if (handed != offered) offered.position(offered.limit());
        offered = handed = null;
    }

    void flush() {
        offered = handed = null;
        since = 0;
    }

    /** For the log: pieces with the commentary and those it came too late for since the last time; null for none. */
    String told() {
        if (mixed + late == 0) return null;
        String told = "commentary laid into " + mixed + ", late for " + late + ", spoken " + commentary.spoken() + " ms";
        mixed = late = 0;
        return told;
    }

    private static short[] samples(ByteBuffer from) {
        short[] made = new short[from.remaining() / 2];
        from.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer().get(made);
        return made;
    }
}
