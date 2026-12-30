package online.soovee.tv;

import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Playlists and guides come packed in several ways. What is inside says so, not the name or the server. */
final class Unpack {
    private Unpack() { }

    /** @param most of bytes once unpacked: a small file can hold an endless one */
    static InputStream open(InputStream raw, long most) throws IOException {
        InputStream in = new BufferedInputStream(raw, 65536);
        for (int layer = 0; layer < 3; layer++) {
            byte[] head = new byte[6];
            in.mark(16);
            int n = 0;
            while (n < head.length) {
                int got = in.read(head, n, head.length - n);
                if (got < 0) break;
                n += got;
            }
            in.reset();
            if (at(head, 0x1F, 0x8B)) in = buffered(new GZIPInputStream(in, 65536));
            else if (at(head, 'P', 'K', 3, 4)) in = buffered(first(new ZipInputStream(in)));
            else if (at(head, 0xFD, '7', 'z', 'X', 'Z', 0)) in = buffered(new XZInputStream(in, 128 * 1024));
            else if (at(head, 'B', 'Z', 'h')) throw new IOException(Say.it("Soubory .bz2 neumím otevřít.", "I cannot open .bz2 files."));
            else break;
        }
        return new Limited(in, most);
    }

    static byte[] all(InputStream raw, int most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[16384];
        try (InputStream in = open(raw, most)) {
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        }
        return out.toByteArray();
    }

    private static InputStream buffered(InputStream in) {
        return new BufferedInputStream(in, 65536);
    }

    private static boolean at(byte[] head, int... wanted) {
        for (int i = 0; i < wanted.length; i++) if ((head[i] & 0xFF) != wanted[i]) return false;
        return true;
    }

    private static InputStream first(ZipInputStream zip) throws IOException {
        for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) if (!entry.isDirectory()) return zip;
        throw new IOException(Say.it("Archiv je prázdný.", "The archive is empty."));
    }

    private static final class Limited extends FilterInputStream {
        private long left;

        Limited(InputStream in, long most) {
            super(in);
            left = most;
        }

        private int took(int n) throws IOException {
            if (n > 0 && (left -= n) < 0) throw new IOException(Say.it("Soubor je příliš velký.", "The file is too large."));
            return n;
        }

        @Override
        public int read() throws IOException {
            int one = in.read();
            if (one >= 0) took(1);
            return one;
        }

        @Override
        public int read(byte[] to, int from, int length) throws IOException {
            return took(in.read(to, from, length));
        }

        @Override
        public boolean markSupported() {
            return false;
        }
    }
}
