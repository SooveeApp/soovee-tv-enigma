package online.soovee.tv;

/** How long to go on trying when the receiver stops sending: a short outage must not end the watching. */
final class Reconnect {
    static final long GIVE_UP = -1, PATIENCE = 60_000, STEADY = 10_000;
    private static final long[] WAITS = {300, 1000, 2000, 4000, 5000};
    private long since = -1, pictured = -1;
    private boolean seen;
    private int tries;

    void picture(long now) {
        seen = true;
        pictured = now;
    }

    /** The wait before the next try, or {@link #GIVE_UP}. A channel that has never shown anything gets one more try only. */
    long next(long now) {
        if (pictured >= 0 && now - pictured >= STEADY) {
            since = -1;
            tries = 0;
        }
        pictured = -1;
        if (since < 0) since = now;
        if (now - since > PATIENCE || !seen && tries > 0) return GIVE_UP;
        return WAITS[Math.min(tries++, WAITS.length - 1)];
    }
}
