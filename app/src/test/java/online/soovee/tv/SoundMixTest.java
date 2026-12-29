package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class SoundMixTest {
    private static final int RATE = 48_000, FRAME = 1024;

    private static ByteBuffer piece(int value, int channels) {
        ByteBuffer made = ByteBuffer.allocateDirect(FRAME * channels * 2).order(ByteOrder.nativeOrder());
        for (int i = 0; i < FRAME * channels; i++) made.putShort((short) value);
        made.flip();
        return made;
    }

    private static SoundMix mix() {
        SoundMix mix = new SoundMix(new Commentary());
        mix.format(2, RATE);
        return mix;
    }

    /** The loudspeaker had taken a part of a piece when the description was switched on: it stopped the sound on 29 December 2026. */
    @Test
    public void aPieceBegunWithoutTheCommentaryIsFinishedWithoutIt() {
        SoundMix mix = mix();
        ByteBuffer main = piece(1000, 2);
        assertSame(main, mix.ready(main, 0, 1));
        mix.voice(piece(5000, 1), 1, RATE, 0);
        assertSame(main, mix.ready(main, 0, 2));
        main.position(main.limit());
        mix.taken();
        ByteBuffer next = piece(1000, 2);
        assertNull("waits a little", mix.ready(next, 21_333, 3));
        mix.voice(piece(5000, 1), 1, RATE, 21_333);
        ByteBuffer mixed = mix.ready(next, 21_333, 4);
        assertNotSame(next, mixed);
        mix.silence();
        assertSame("and one begun with it with it", mixed, mix.ready(next, 21_333, 5));
        mix.taken();
        assertEquals(0, next.remaining());
    }

    /** A flushed decoder goes on without telling its format again: the voice was never heard because of that. */
    @Test
    public void theVoiceComesBackAfterAFlush() {
        SoundMix mix = mix();
        mix.voice(piece(5000, 1), 1, RATE, 0);
        mix.silence();
        mix.flush();
        mix.voice(piece(5000, 1), 1, RATE, 0);
        ByteBuffer out = mix.ready(piece(0, 2), 0, 1);
        assertEquals(5000, out.getShort(400), 2);
        assertEquals("commentary laid into 1, late for 0, spoken 21 ms", mix.told());
        assertNull(mix.told());
    }

    @Test
    public void aMissingVoiceHoldsNothingUpForLong() {
        SoundMix mix = mix();
        mix.voice(piece(0, 1), 1, RATE, 0);
        ByteBuffer main = piece(700, 2);
        assertNull(mix.ready(main, 900_000, 1000));
        ByteBuffer out = mix.ready(main, 900_000, 1000 + SoundMix.PATIENCE);
        assertEquals(700, out.getShort(0));
        mix.taken();
        assertEquals("no second waiting", 700, mix.ready(piece(700, 2), 921_333, 1200).getShort(0));
    }

    @Test
    public void aSoundThatCannotBeMixedGoesThroughUntouched() {
        SoundMix mix = mix();
        mix.format(6, 0);
        mix.voice(piece(5000, 1), 1, RATE, 0);
        ByteBuffer dolby = piece(1, 2);
        assertSame(dolby, mix.ready(dolby, 0, 1));
    }
}
