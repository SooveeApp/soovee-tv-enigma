package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class ReconnectTest {
    @Test
    public void anOutageIsTriedForAMinuteEverMorePatiently() {
        Reconnect reconnect = new Reconnect();
        reconnect.picture(0);
        long now = 60_000;
        assertEquals(300, reconnect.next(now));
        assertEquals(1000, reconnect.next(now + 300));
        assertEquals(2000, reconnect.next(now + 1300));
        assertEquals(4000, reconnect.next(now + 3300));
        assertEquals(5000, reconnect.next(now + 7300));
        assertEquals(5000, reconnect.next(now + 60_000));
        assertEquals(Reconnect.GIVE_UP, reconnect.next(now + 60_001));
    }

    @Test
    public void aSteadyPictureForgetsTheOutageAFlashDoesNot() {
        Reconnect reconnect = new Reconnect();
        reconnect.picture(0);
        reconnect.next(20_000);
        reconnect.picture(21_000);
        assertEquals("a flash", 1000, reconnect.next(22_000));
        reconnect.picture(25_000);
        assertEquals("steady", 300, reconnect.next(300_000));
        reconnect.picture(301_000);
        assertNotEquals(Reconnect.GIVE_UP, reconnect.next(320_000));
    }

    @Test
    public void aChannelThatNeverShowedAnythingIsNotWaitedFor() {
        Reconnect reconnect = new Reconnect();
        assertEquals(300, reconnect.next(0));
        assertEquals(Reconnect.GIVE_UP, reconnect.next(5000));
    }
}
