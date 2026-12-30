package online.soovee.tv;

import java.util.function.Consumer;

/**
 * A page playing its own video sends the broadcast away at once, but gets it back only after a while: between an
 * advertisement and the programme pages call for it for a moment, and the channel below would flash through.
 */
final class MakeWay {
    interface Clock {
        void later(Runnable what, long ms);
        void never(Runnable what);
    }

    static final long BACK_AFTER = 1200;

    private final Consumer<Boolean> television;
    private final Clock clock;
    private final Runnable back = this::now;

    MakeWay(Consumer<Boolean> television, Clock clock) {
        this.television = television;
        this.clock = clock;
    }

    /** What the page wants. */
    void suspend(boolean on) {
        clock.never(back);
        if (on) television.accept(true);
        else clock.later(back, BACK_AFTER);
    }

    /** The page is gone or another one comes, so there is nothing to wait for. */
    void now() {
        clock.never(back);
        television.accept(false);
    }
}
