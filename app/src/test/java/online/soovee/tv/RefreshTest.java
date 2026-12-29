package online.soovee.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

public class RefreshTest {
    /** As a projector with a 4K panel offers them. */
    private static final List<Refresh.Mode> MODES = List.of(mode(1, 1080, 59.94006f), mode(2, 1080, 60.000004f), mode(3, 2160, 59.94006f),
            mode(4, 2160, 60.000004f), mode(5, 2160, 50), mode(8, 2160, 25), mode(10, 2160, 24.000002f), mode(11, 1080, 50));

    private static Refresh.Mode mode(int id, int height, float rate) {
        return new Refresh.Mode(id, height * 16 / 9, height, rate);
    }

    @Test
    public void televisionGetsFiftyAtTheSameSize() {
        assertEquals(5, Refresh.pick(MODES, MODES.get(3), 50));
        assertEquals(11, Refresh.pick(MODES, MODES.get(1), 50));
    }

    @Test
    public void aModeThatFitsStays() {
        assertEquals(5, Refresh.pick(MODES, MODES.get(4), 50));
        Refresh.Mode hundred = mode(20, 2160, 100);
        assertEquals(20, Refresh.pick(List.of(hundred, MODES.get(4)), hundred, 50));
    }

    @Test
    public void aScreenWithoutOneIsLeftAlone() {
        assertEquals(0, Refresh.pick(List.of(MODES.get(3)), MODES.get(3), 50));
        assertEquals("25 would show every other picture only", 0, Refresh.pick(List.of(MODES.get(3), MODES.get(5)), MODES.get(3), 50));
    }
}
