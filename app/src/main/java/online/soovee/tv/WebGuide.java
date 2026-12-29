package online.soovee.tv;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

/**
 * The public guide: the TV itself writes programmes down only for the channel it is tuned to. Read as it comes in,
 * 45 MB unpacked, and only our channels are kept. By {@link Names#slug}, which the guide's names lead to as well.
 */
final class WebGuide {
    private static final String ADDRESS = BuildConfig.GUIDE;
    private static final int TIMEOUT = 20_000, TITLE = 200;
    private static final long HOUR = 3600_000L, FRESH = 20 * HOUR, AGAIN = HOUR / 2, AHEAD = 3 * 24 * HOUR;
    /** Where the guide calls a channel otherwise than the broadcast; ČT :D and ČT art share one place. */
    private static final Map<String, String> OTHERWISE = Map.of("barrandov", "tvbarrandov", "barrandovkino", "kinobarrandov",
            "noe", "tvnoe", "retromusic", "retromusictv", "ctd", "ctdart", "ctart", "ctdart",
            "impuls", "radioimpuls", "radiozurnalsport", "croradiozurnalsport");

    private WebGuide() { }

    /** Off unless the build was given an address of an XMLTV file, see the README. */
    static boolean on() { return !ADDRESS.isEmpty(); }

    /** Once a day; after a failure again in half an hour. A clock put back must not stop it. */
    static boolean due(long read, long tried, long now) {
        return Math.abs(now - read) >= FRESH && Math.abs(now - tried) >= AGAIN;
    }

    static GuideMemory download(Set<String> wanted, long now) throws IOException {
        HttpURLConnection call = (HttpURLConnection) new URL(ADDRESS).openConnection();
        try {
            call.setConnectTimeout(TIMEOUT);
            call.setReadTimeout(TIMEOUT);
            call.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (call.getResponseCode() != 200) throw new IOException("HTTP " + call.getResponseCode());
            try (InputStream in = new GZIPInputStream(new BufferedInputStream(call.getInputStream()), 65536)) {
                return read(in, wanted, now);
            }
        } finally {
            call.disconnect();
        }
    }

    /** All of it or an exception: half a guide must not replace a whole one. */
    static GuideMemory read(InputStream xml, Set<String> wanted, long now) throws IOException {
        Map<String, List<Programme>> found = new HashMap<>();
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(xml, new Reader(found, wanted, now));
        } catch (SAXException | ParserConfigurationException damaged) {
            throw new IOException(damaged);
        }
        GuideMemory guide = new GuideMemory();
        found.forEach((channel, programmes) -> guide.learn(channel, GuideMemory.fill(List.of(), programmes), now));
        return guide;
    }

    static String channel(String id) {
        String slug = Names.slug(id.replaceAll("\\.cz$", ""));
        return OTHERWISE.getOrDefault(slug, slug);
    }

    /** "20261227050000 +0100" */
    static long time(String text) {
        LocalDateTime local = LocalDateTime.of(number(text, 0, 4), number(text, 4, 6), number(text, 6, 8),
                number(text, 8, 10), number(text, 10, 12), number(text, 12, 14));
        ZoneOffset zone = text.length() > 15 ? ZoneOffset.of(text.substring(15).trim()) : ZoneOffset.UTC;
        return local.toInstant(zone).toEpochMilli();
    }

    private static int number(String text, int from, int to) {
        return Integer.parseInt(text.substring(from, to));
    }

    private static final class Reader extends DefaultHandler {
        private final Map<String, List<Programme>> found;
        private final Set<String> wanted;
        private final long now;
        private final Map<String, String> channels = new HashMap<>();
        private final StringBuilder title = new StringBuilder();
        private String channel;
        private long start, end;
        private boolean inTitle, named;

        Reader(Map<String, List<Programme>> found, Set<String> wanted, long now) {
            this.found = found;
            this.wanted = wanted;
            this.now = now;
        }

        @Override
        public void startElement(String uri, String local, String name, Attributes facts) {
            if (name.equals("programme")) {
                channel = null;
                title.setLength(0);
                named = false;
                String id = facts.getValue("channel");
                String ours = id == null ? "" : channels.computeIfAbsent(id, WebGuide::channel);
                if (!wanted.contains(ours)) return;
                try {
                    start = time(facts.getValue("start"));
                    end = time(facts.getValue("stop"));
                } catch (RuntimeException odd) {
                    return;
                }
                if (end > now && start < now + AHEAD) channel = ours;
            } else if (name.equals("title")) inTitle = channel != null && !named;
        }

        @Override
        public void characters(char[] text, int from, int length) {
            if (inTitle && title.length() < TITLE) title.append(text, from, Math.min(length, TITLE - title.length()));
        }

        @Override
        public void endElement(String uri, String local, String name) {
            if (name.equals("title")) {
                named |= inTitle;
                inTitle = false;
            } else if (name.equals("programme") && channel != null) {
                found.computeIfAbsent(channel, c -> new ArrayList<>()).add(new Programme(title.toString().trim(), start, end));
                channel = null;
            }
        }

        /** Nothing else is ever fetched because the file says so. */
        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            return new InputSource(new StringReader(""));
        }
    }
}
