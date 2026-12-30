package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class PlaylistTest {
    private static final String AT = "http://lists.example/tv/list.m3u";

    private static Playlist read(String text) throws IOException {
        return Playlist.read(text.getBytes(StandardCharsets.UTF_8), AT);
    }

    private static String brief(Playlist list) {
        StringBuilder all = new StringBuilder();
        for (Playlist.Station s : list.stations) all.append(s.name()).append('|').append(s.url()).append('|').append(s.group()).append(s.radio() ? "|R" : "").append('\n');
        return all.toString();
    }

    @Test
    public void extendedM3uWithAllItsFacts() throws IOException {
        Playlist list = read("\uFEFF#EXTM3U x-tvg-url=\"https://guide.example/a.xml.gz, https://guide.example/b.xml\" tvg-shift=0\r\n"
                + "#EXTINF:-1 tvg-id=\"one.cz\" tvg-logo=\"http://x.example/1.png\" group-title=\"News, talk\",One, the first\r\nhttp://x.example/1.m3u8\r\n"
                + "#EXTINF:-1 radio=\"true\" group-title=Music,Tune\n#EXTVLCOPT:http-user-agent=Box/1.0\n#EXTVLCOPT:network-caching=1000\n#EXTVLCOPT:http-referrer=http://r.example/\n../radio/tune.mp3\n"
                + "#EXTINF:0,Third\n#EXTGRP:Sport\nhttps://x.example/3.ts|User-Agent=My%20Box&Referer=http%3A%2F%2Fq.example\n"
                + "#EXTINF:-1 tvg-name=\"Fourth\",\n#EXTHTTP:{\"cookie\":\"a=b\"}\nudp://@239.1.1.1:1234\n#EXTINF:-1,Odd\nplugin://video/1\n");
        assertEquals("One, the first|http://x.example/1.m3u8|News, talk\nTune|http://lists.example/radio/tune.mp3|Music|R\n"
                + "Third|https://x.example/3.ts|Sport\nFourth|udp://239.1.1.1:1234|\n", brief(list));
        assertEquals("[https://guide.example/a.xml.gz, https://guide.example/b.xml]", list.guides.toString());
        assertEquals("one.cz", list.stations.get(0).guideId());
        assertEquals("http://x.example/1.png", list.stations.get(0).logo());
        assertEquals(Map.of("User-Agent", "Box/1.0", "Referer", "http://r.example/"), list.stations.get(1).headers());
        assertEquals(Map.of("User-Agent", "My Box", "Referer", "http://q.example"), list.stations.get(2).headers());
        assertEquals(Map.of("Cookie", "a=b"), list.stations.get(3).headers());
        assertEquals(1, list.skipped);
    }

    @Test
    public void aGroupWrittenBeforeHoldsForAll() throws IOException {
        assertEquals("A|http://x.example/a|News\nB|http://x.example/b|News\nC|http://x.example/c|Kids\n",
                brief(read("#EXTM3U\n#EXTGRP:News\n#EXTINF:-1,A\nhttp://x.example/a\n#EXTINF:-1,B\nhttp://x.example/b\n#EXTINF:-1 group-title=\"Kids\",C\nhttp://x.example/c")));
    }

    /** An address of one stream looks like a list as well; its parts are no stations. */
    @Test
    public void oneStreamIsOneStation() throws IOException {
        assertEquals("list|" + AT + "|\n", brief(read("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2\nhigh.m3u8")));
    }

    @Test
    public void theOtherForms() throws IOException {
        assertEquals("One|http://x.example/1|\n2|http://x.example/2|\n", brief(read("[playlist]\nNumberOfEntries=2\nFile1=http://x.example/1\nTitle1=One\nLength1=-1\nFile2=http://x.example/2\nVersion=2")));
        assertEquals("One & only|http://x.example/1?a=1&b=2|News\n", brief(read("<?xml version=\"1.0\"?><playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\"><title>All</title><trackList><track><location>http://x.example/1?a=1&amp;b=2</location>"
                + "<title>One &amp; only</title><album>News</album></track></trackList></playlist>")));
        assertEquals("One|http://x.example/1?a=1&b=2|\n", brief(read("<ASX version=\"3.0\"><Entry><Title>One</Title><Ref href=\"http://x.example/1?a=1&b=2\"/></Entry></ASX>")));
        assertEquals("One|http://x.example/1|News\nTwo|http://x.example/2|News\nThree|http://x.example/3|\n",
                brief(read("News,#genre#\nOne,http://x.example/1#http://y.example/1\nTwo,http://x.example/2\n,#genre#\nThree;http://x.example/3")));
        assertEquals("One|http://x.example/1|News\nTwo|http://x.example/2|Fun|R\n", brief(read("{\"playlist\":[{\"name\":\"News\",\"channels\":[{\"name\":\"One\",\"url\":\"http://x.example/1\"}]},"
                + "{\"title\":\"Two\",\"stream\":\"http://x.example/2\",\"category\":\"Fun\",\"type\":\"radio\"}]}")));
    }

    @Test
    public void aBouquetOfTheReceiver() throws IOException {
        assertEquals("One|http://x.example:8080/1|News\nTwo|http://x.example/2|News|R\n", brief(read("#NAME Internet\n#SERVICE 1:0:19:1001:2111:20CB:EEEE0000:0:0:0:\n#SERVICE 1:64:1:0:0:0:0:0:0:0::News\n#DESCRIPTION News\n"
                + "#SERVICE 4097:0:1:1:0:0:0:0:0:0:http%3a//x.example%3a8080/1:One\n#DESCRIPTION One\n#SERVICE 5001:0:2:2:0:0:0:0:0:0:http%3a//x.example/2#User-Agent=Box:Two")));
    }

    @Test
    public void olderWritingAndWhatIsNoList() throws IOException {
        byte[] older = "#EXTM3U\n#EXTINF:-1,Žlutá\nhttp://x.example/1".getBytes(Charset.forName("windows-1250"));
        assertEquals("Žlutá", Playlist.read(older, AT).stations.get(0).name());
        assertTrue(assertThrows(IOException.class, () -> read("<?xml version=\"1.0\"?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv></tv>")).getMessage().contains("program"));
        assertThrows(IOException.class, () -> read("<html><body>404</body></html>"));
        assertThrows(IOException.class, () -> read("{\"error\": 1"));
        assertThrows(IOException.class, () -> read(" "));
        assertThrows(IOException.class, () -> read("#EXTM3U\n#EXTINF:-1,A\nacestream://1"));
    }

    @Test
    public void aStrangeHeaderNeverGetsOut() throws IOException {
        assertEquals(Map.of("Referer", "http://a.example"), read("#EXTM3U\n#EXTINF:-1,A\nhttp://x.example/1|Host=evil&Referer=http://a.example&User-Agent=a%0D%0Ab").stations.get(0).headers());
    }

    @Test
    public void packedInAnyWay() throws IOException {
        byte[] plain = "#EXTM3U\n#EXTINF:-1,A\nhttp://x.example/1".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream gz = new ByteArrayOutputStream(), zip = new ByteArrayOutputStream(), xz = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(gz)) { out.write(plain); }
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("in/"));
            out.putNextEntry(new ZipEntry("in/list.m3u"));
            out.write(gz.toByteArray());
        }
        try (XZOutputStream out = new XZOutputStream(xz, new LZMA2Options())) { out.write(plain); }
        for (byte[] one : new byte[][]{plain, gz.toByteArray(), zip.toByteArray(), xz.toByteArray()})
            assertEquals(new String(plain), new String(Unpack.all(new ByteArrayInputStream(one), 1000)));
        assertThrows(IOException.class, () -> Unpack.all(new ByteArrayInputStream(gz.toByteArray()), 10));
        assertEquals(0, Unpack.all(new ByteArrayInputStream(new byte[0]), 10).length);
    }
}
