package online.soovee.tv;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * The commentary for the blind, which stations send alone, laid over the main sound by time. While somebody describes,
 * the main sound steps back. Knows nothing of Android; used from the player's thread only.
 */
final class Commentary {
    /** How far ahead the commentary is kept, and how long the past is. */
    static final long AHEAD = 3_000_000, BEHIND = 500_000;
    private static final long EARLY = 150_000, LATE = 450_000, BLOCK = 10_000;
    private static final float QUIET = .35f, LOUD = 180;
    /** From full to quiet in 150 ms, back in 500 ms. */
    private static final float DOWN = (1 - QUIET) / 150_000, UP = (1 - QUIET) / 500_000;

    private record Piece(long time, int rate, float[] sound) {
        long end() {
            return time + sound.length * 1_000_000L / rate;
        }
    }

    /** When somebody speaks. */
    private static final class Speech {
        final long from;
        long until;

        Speech(long from, long until) {
            this.from = from;
            this.until = until;
        }
    }

    private final ArrayDeque<Piece> pieces = new ArrayDeque<>();
    private final ArrayDeque<Speech> speeches = new ArrayDeque<>();
    private long heard = Long.MIN_VALUE;
    private float gain = 1;
    private double spoken;

    void clear() {
        pieces.clear();
        speeches.clear();
        heard = Long.MIN_VALUE;
        gain = 1;
    }

    /** Up to when the commentary is known. */
    long until() {
        return pieces.isEmpty() ? Long.MIN_VALUE : pieces.getLast().end();
    }

    /** How long somebody has spoken since the last time, in ms. */
    long spoken() {
        long ms = Math.round(spoken / 1000);
        spoken = 0;
        return ms;
    }

    boolean full() {
        return !pieces.isEmpty() && until() - (heard == Long.MIN_VALUE ? pieces.getFirst().time : heard) > AHEAD;
    }

    void add(short[] sound, int channels, int rate, long time) {
        int frames = sound.length / channels;
        if (frames == 0) return;
        // Going back in time means a new beginning of the stream.
        if (!pieces.isEmpty() && time < pieces.getLast().time) clear();
        float[] one = new float[frames];
        for (int i = 0; i < frames; i++) {
            float sum = 0;
            for (int c = 0; c < channels; c++) sum += sound[i * channels + c];
            one[i] = sum / channels;
        }
        pieces.add(new Piece(time, rate, one));
        int block = Math.max(1, (int) (rate * BLOCK / 1_000_000));
        for (int i = 0; i < frames; i += block) {
            int end = Math.min(frames, i + block);
            double power = 0;
            for (int k = i; k < end; k++) power += one[k] * one[k];
            if (Math.sqrt(power / (end - i)) < LOUD) continue;
            long from = time + i * 1_000_000L / rate - EARLY, until = time + end * 1_000_000L / rate + LATE;
            if (!speeches.isEmpty() && speeches.getLast().until >= from) speeches.getLast().until = until;
            else speeches.add(new Speech(from, until));
        }
        while (pieces.size() > 1 && until() - pieces.getFirst().time > 2 * AHEAD + BEHIND) pieces.removeFirst();
    }

    /** Into the main sound, in place. */
    void mix(short[] sound, int channels, int rate, long time) {
        int frames = sound.length / channels;
        while (!pieces.isEmpty() && pieces.getFirst().end() < time - BEHIND) pieces.removeFirst();
        while (!speeches.isEmpty() && speeches.getFirst().until < time) speeches.removeFirst();
        Iterator<Piece> rest = pieces.iterator();
        Piece piece = rest.hasNext() ? rest.next() : null;
        Iterator<Speech> talks = speeches.iterator();
        Speech speech = talks.hasNext() ? talks.next() : null;
        float step = 1_000_000f / rate;
        for (int i = 0; i < frames; i++) {
            double now = time + i * 1_000_000d / rate;
            while (piece != null && now >= piece.end()) piece = rest.hasNext() ? rest.next() : null;
            while (speech != null && now >= speech.until) speech = talks.hasNext() ? talks.next() : null;
            boolean speaks = speech != null && now >= speech.from;
            gain = speaks ? Math.max(QUIET, gain - DOWN * step) : Math.min(1, gain + UP * step);
            float voice = 0;
            if (piece != null && now >= piece.time) {
                double at = (now - piece.time) * piece.rate / 1_000_000d;
                int whole = Math.min(piece.sound.length - 1, (int) at), next = Math.min(piece.sound.length - 1, whole + 1);
                float part = (float) (at - whole);
                voice = piece.sound[whole] * (1 - part) + piece.sound[next] * part;
            }
            if (speaks) spoken += step;
            if (gain == 1 && voice == 0) continue;
            for (int c = 0; c < channels; c++) {
                // The voice in front only: in 5.1 the first three are left, right and the middle one.
                float add = channels <= 2 ? voice : c == 2 ? voice : 0;
                sound[i * channels + c] = (short) Math.max(-32768, Math.min(32767, Math.round(sound[i * channels + c] * gain + add)));
            }
        }
        heard = time + frames * 1_000_000L / rate;
    }
}
