package online.soovee.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class CommentaryTest {
    private static final int RATE = 48_000, FRAME = 1024;

    private static short[] flat(int value, int samples) {
        short[] made = new short[samples];
        Arrays.fill(made, (short) value);
        return made;
    }

    private static long at(int frame) {
        return 1_000_000_000_000L + Math.round(frame * FRAME * 1e6 / RATE);
    }

    @Test
    public void silenceLeavesTheMainSoundAsItIs() {
        Commentary commentary = new Commentary();
        for (int i = 0; i < 20; i++) commentary.add(new short[FRAME], 1, RATE, at(i));
        short[] main = flat(1000, FRAME * 2);
        for (int i = 0; i < 20; i++) commentary.mix(main, 2, RATE, at(i));
        assertArrayEquals(flat(1000, FRAME * 2), main);
    }

    @Test
    public void theVoiceIsHeardInBothEarsAndTheMainSoundStepsBack() {
        Commentary commentary = new Commentary();
        for (int i = 0; i < 140; i++) commentary.add(flat(i >= 40 && i < 60 ? 5000 : 0, FRAME), 1, RATE, at(i));
        short[][] out = new short[140][];
        for (int i = 0; i < 140; i++) commentary.mix(out[i] = flat(10_000, FRAME * 2), 2, RATE, at(i));
        assertEquals("long before", 10_000, out[20][0]);
        assertTrue("already going down just before", out[39][FRAME * 2 - 1] < 5000);
        assertEquals("under the voice", 3500 + 5000, out[50][200], 2);
        assertEquals("the other ear", out[50][200], out[50][201]);
        assertEquals("quiet still between two sentences", 3500, out[70][0], 2);
        assertEquals("long after", 10_000, out[139][FRAME * 2 - 1]);
    }

    @Test
    public void theVoiceKeepsItsTimeAlsoAtAnotherRate() {
        Commentary commentary = new Commentary();
        short[] voice = new short[24_000];
        Arrays.fill(voice, 12_000, 24_000, (short) 8000);
        commentary.add(voice, 1, 24_000, 5_000_000);
        short[] main = new short[RATE];
        commentary.mix(main, 1, RATE, 5_000_000);
        assertEquals(0, main[23_990]);
        assertEquals(8000, main[24_010], 2);
    }

    @Test
    public void aLoudMixtureDoesNotTurnOver() {
        Commentary commentary = new Commentary();
        commentary.add(flat(32_000, FRAME), 1, RATE, 0);
        short[] main = flat(32_000, FRAME);
        commentary.mix(main, 1, RATE, 0);
        assertEquals(32_767, main[0]);
    }

    @Test
    public void aMissingVoiceAndANewBeginningDoNoHarm() {
        Commentary commentary = new Commentary();
        short[] main = flat(700, FRAME);
        commentary.mix(main, 1, RATE, at(5));
        assertArrayEquals(flat(700, FRAME), main);
        for (int i = 0; i < 400; i++) commentary.add(flat(0, FRAME), 1, RATE, at(i));
        assertTrue(commentary.full());
        commentary.add(flat(0, FRAME), 1, RATE, 1000);
        assertTrue("the old one is forgotten", !commentary.full() && commentary.until() < 100_000);
    }

    /** ČT1 as measured on 28 December 2026. */
    @Test
    public void theDescriptionGoesWithTheCzechSoundThatCanBeMixed() {
        List<DescribedSound.Sound> ct = List.of(new DescribedSound.Sound(2121, "qaa", false), new DescribedSound.Sound(2122, "cs", true),
                new DescribedSound.Sound(2120, "cs", false), new DescribedSound.Sound(2123, "cs", false));
        assertArrayEquals(new int[]{2, 3}, DescribedSound.pair(ct, Map.of(2123, TransportAudio.Kind.DEPENDENT)));
        assertArrayEquals(new int[]{3, -1}, DescribedSound.pair(ct, Map.of(2123, TransportAudio.Kind.COMPLETE_AD)));
        assertNull(DescribedSound.pair(ct, Map.of()));
        assertNull("only Dolby to mix into", DescribedSound.pair(List.of(ct.get(1), ct.get(3)), Map.of(2123, TransportAudio.Kind.DEPENDENT)));
    }
}
