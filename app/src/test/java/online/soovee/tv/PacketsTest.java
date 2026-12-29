package online.soovee.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

public class PacketsTest {
    private static byte[] packet(int mark) {
        byte[] packet = new byte[188];
        Arrays.fill(packet, (byte) mark);
        packet[0] = 0x47;
        return packet;
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.write(part, 0, part.length);
        return all.toByteArray();
    }

    private static byte[] through(byte[] sent, int step, int portion) throws IOException {
        Packets packets = new Packets(new ByteArrayInputStream(sent) {
            @Override public synchronized int read(byte[] to, int at, int length) { return super.read(to, at, Math.min(length, portion)); }
        });
        ByteArrayOutputStream got = new ByteArrayOutputStream();
        byte[] some = new byte[step];
        for (int n; (n = packets.read(some, 0, step)) >= 0; ) got.write(some, 0, n);
        return got.toByteArray();
    }

    @Test
    public void aGoodStreamStaysWhole() throws IOException {
        byte[][] all = new byte[400][];
        for (int i = 0; i < all.length; i++) all[i] = packet(i % 60 + 1);
        byte[] sent = join(all);
        for (int step : new int[]{7, 188, 1000, 65536}) for (int portion : new int[]{100, 1460, 65536})
            // The last one has none after it to prove it; a live stream never ends anyway.
            assertArrayEquals(Arrays.copyOf(sent, sent.length - 188), through(sent, step, portion));
    }

    @Test
    public void tornPacketsAreLeftOut() throws IOException {
        byte[] torn = Arrays.copyOf(packet(9), 77), good = join(packet(1), packet(2));
        byte[] got = through(join(Arrays.copyOfRange(packet(8), 50, 188), good, torn, packet(3), packet(4)), 500, 300);
        assertEquals(0, got.length % 188);
        for (int i = 0; i < got.length; i += 188) assertEquals(0x47, got[i]);
        assertArrayEquals("before the tear", packet(1), Arrays.copyOf(got, 188));
        assertArrayEquals("after it", packet(3), Arrays.copyOfRange(got, got.length - 188, got.length));
    }
}
