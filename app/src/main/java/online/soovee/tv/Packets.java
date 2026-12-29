package online.soovee.tv;

import java.io.IOException;
import java.io.InputStream;

/**
 * Whole transport packets only. While the tuner settles the receiver sends torn ones, over which the player would give
 * up and the channel would start twice.
 */
final class Packets extends InputStream {
    private static final int SIZE = 188;
    private final InputStream from;
    private final byte[] held = new byte[SIZE * 175];
    private int start, end;

    Packets(InputStream from) {
        this.from = from;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
    }

    private int given = SIZE;

    @Override
    public int read(byte[] to, int at, int length) throws IOException {
        if (length == 0) return 0;
        while (given == SIZE && !next()) if (!more()) return -1;
        // As many good packets as there are, so that the player is not fed by crumbs.
        int copied = 0;
        while (copied < length) {
            if (given == SIZE && !next()) break;
            int part = Math.min(length - copied, SIZE - given);
            System.arraycopy(held, start + given, to, at + copied, part);
            given += part;
            copied += part;
            if (given == SIZE) start += SIZE;
        }
        return copied;
    }

    /** Finds a packet that is whole and followed by another one. */
    private boolean next() {
        while (end - start > SIZE) {
            if (held[start] == 0x47 && held[start + SIZE] == 0x47) {
                given = 0;
                return true;
            }
            start++;
        }
        return false;
    }

    private boolean more() throws IOException {
        System.arraycopy(held, start, held, 0, end - start);
        end -= start;
        start = 0;
        int read = from.read(held, end, held.length - end);
        if (read < 0) return false;
        end += read;
        return true;
    }

    @Override
    public void close() throws IOException {
        from.close();
    }
}
