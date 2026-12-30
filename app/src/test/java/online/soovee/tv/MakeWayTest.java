package online.soovee.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class MakeWayTest {
    private final List<Boolean> told = new ArrayList<>();
    private Runnable waiting;
    private long at, now;
    private final MakeWay way = new MakeWay(told::add, new MakeWay.Clock() {
        @Override public void later(Runnable what, long ms) { waiting = what; at = now + ms; }
        @Override public void never(Runnable what) { if (waiting == what) waiting = null; }
    });

    private void pass(long ms) {
        now += ms;
        if (waiting != null && now >= at) {
            Runnable due = waiting;
            waiting = null;
            due.run();
        }
    }

    /** Measured with Nova Lady: the page wants the broadcast for 0.7 s after its advertisement. */
    @Test
    public void theBroadcastDoesNotFlashBetweenAnAdvertisementAndTheProgramme() {
        way.suspend(true);
        pass(20_000);
        way.suspend(false);
        pass(710);
        way.suspend(true);
        pass(10_000);
        assertEquals(List.of(true, true), told);
    }

    @Test
    public void itComesBackWhenThePageHasReallyFinished() {
        way.suspend(true);
        way.suspend(false);
        pass(MakeWay.BACK_AFTER);
        assertEquals(List.of(true, false), told);
    }

    @Test
    public void leavingThePageDoesNotWait() {
        way.suspend(true);
        way.suspend(false);
        way.now();
        pass(10_000);
        assertEquals(List.of(true, false), told);
    }
}
