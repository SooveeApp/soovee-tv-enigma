package online.soovee.tv;

/** One press tunes at once; in a quick row only the channel it ends on does, each tuning takes the TV seconds. */
final class Zapping {
    static final long QUICK = 700, PAUSE = 350;

    private Zapping() { }

    /** How long to wait with tuning, from the time since the press before. */
    static long pause(long since) {
        return since < QUICK ? PAUSE : 0;
    }
}
