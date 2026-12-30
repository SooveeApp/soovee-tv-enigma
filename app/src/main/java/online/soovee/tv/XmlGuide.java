package online.soovee.tv;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

/** A guide in XMLTV, read as it comes in: tens of megabytes, of which only our channels and the coming week are kept. */
final class XmlGuide {
    private static final int TITLE = 200, TEXT = 1500, EACH = 1500;
    private static final long AHEAD = 8 * 24 * 3600_000L;

    /** Our channels, by what the list says the guide calls them and by their names. */
    static final class Wanted {
        private final Map<String, Set<String>> ids = new HashMap<>(), names = new HashMap<>();

        void add(String key, String name, String guideId) {
            if (!guideId.isEmpty()) ids.computeIfAbsent(guideId.toLowerCase(Locale.ROOT), id -> new LinkedHashSet<>()).add(key);
            String clean = Names.clean(name), station = Names.station(clean);
            for (String called : station == null ? List.of(clean) : List.of(clean, station)) {
                String slug = WebGuide.channel(called);
                if (!slug.isEmpty()) names.computeIfAbsent(slug, one -> new LinkedHashSet<>()).add(key);
            }
        }

        private Set<String> byId(String id) {
            Set<String> exact = ids.get(id.toLowerCase(Locale.ROOT));
            return exact != null ? exact : byName(id);
        }

        private Set<String> byName(String name) {
            return names.getOrDefault(WebGuide.channel(name), Set.of());
        }
    }

    private XmlGuide() { }

    /** All of it or an exception: half a guide must not replace a whole one. */
    static Map<String, List<Programme>> read(InputStream xml, Wanted wanted, long now) throws IOException {
        Reader reader = new Reader(wanted, now);
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(xml, reader);
        } catch (SAXException | ParserConfigurationException damaged) {
            throw new IOException(Say.it("Program je poškozený nebo není ve formátu XMLTV.", "The guide is damaged or is not XMLTV."), damaged);
        }
        if (!reader.any) throw new IOException(Say.it("V souboru není televizní program.", "There is no guide in the file."));
        reader.found.values().forEach(XmlGuide::ends);
        return reader.found;
    }

    /** Where no end is written, the next programme makes it. */
    private static void ends(List<Programme> guide) {
        guide.sort(Comparator.comparingLong(Programme::start));
        for (int i = 0; i < guide.size(); i++) {
            Programme p = guide.get(i);
            if (p.end() != 0) continue;
            long next = i + 1 < guide.size() ? guide.get(i + 1).start() : p.start() + 3600_000L;
            guide.set(i, new Programme(p.title(), p.start(), Math.min(next, p.start() + 6 * 3600_000L), p.text(), p.facts()));
        }
    }

    /** "20261227050000 +0100"; the seconds, the minutes, the blank and the zone may be missing. */
    static long time(String written) {
        String text = written.trim();
        int digits = 0;
        while (digits < text.length() && Character.isDigit(text.charAt(digits))) digits++;
        String all = text.substring(0, Math.min(14, digits)), zone = text.substring(digits).trim();
        if (all.length() < 8) throw new IllegalArgumentException(written);
        all += "00000000000000".substring(all.length());
        LocalDateTime local = LocalDateTime.of(number(all, 0, 4), number(all, 4, 6), number(all, 6, 8), number(all, 8, 10), number(all, 10, 12), number(all, 12, 14));
        return local.toInstant(zone.matches("[+-]\\d\\d:?\\d\\d") ? ZoneOffset.of(zone) : ZoneOffset.UTC).toEpochMilli();
    }

    private static int number(String text, int from, int to) {
        return Integer.parseInt(text.substring(from, to));
    }

    private static final class Reader extends DefaultHandler {
        final Map<String, List<Programme>> found = new HashMap<>();
        boolean any;
        private final Wanted wanted;
        private final long now;
        private final Map<String, Set<String>> channels = new HashMap<>();
        private final StringBuilder said = new StringBuilder();
        private String id, title, under, about, genre;
        private Set<String> ours = Set.of();
        private long start, end;
        private int most;

        Reader(Wanted wanted, long now) {
            this.wanted = wanted;
            this.now = now;
        }

        private Set<String> ours(String id) {
            return channels.computeIfAbsent(id, one -> new LinkedHashSet<>(wanted.byId(one)));
        }

        @Override
        public void startElement(String uri, String local, String name, Attributes facts) {
            most = 0;
            said.setLength(0);
            switch (name) {
                case "tv": any = true; break;
                case "channel":
                    id = facts.getValue("id");
                    break;
                case "display-name": most = id == null ? 0 : TITLE; break;
                case "programme":
                    title = under = about = genre = "";
                    ours = Set.of();
                    String of = facts.getValue("channel");
                    Set<String> keys = of == null ? Set.of() : ours(of);
                    if (keys.isEmpty()) return;
                    try {
                        start = time(facts.getValue("start"));
                        String stop = facts.getValue("stop");
                        end = stop == null || stop.trim().isEmpty() ? 0 : time(stop);
                    } catch (RuntimeException odd) {
                        return;
                    }
                    if ((end == 0 ? start + 6 * 3600_000L : end) > now && start < now + AHEAD) ours = keys;
                    break;
                // The first of each is in the language of the station.
                case "title": most = title(title); break;
                case "sub-title": most = title(under); break;
                case "category": most = title(genre); break;
                case "desc": most = ours.isEmpty() || !about.isEmpty() ? 0 : TEXT; break;
                default: break;
            }
        }

        private int title(String known) {
            return ours.isEmpty() || !known.isEmpty() ? 0 : TITLE;
        }

        @Override
        public void characters(char[] text, int from, int length) {
            if (said.length() < most) said.append(text, from, Math.min(length, most - said.length()));
        }

        @Override
        public void endElement(String uri, String local, String name) {
            String text = most == 0 ? "" : said.toString().replaceAll("\\s+", " ").trim();
            most = 0;
            said.setLength(0);
            switch (name) {
                case "channel": id = null; break;
                case "display-name": if (id != null && !text.isEmpty() && !wanted.ids.containsKey(id.toLowerCase(Locale.ROOT))) ours(id).addAll(wanted.byName(text)); break;
                case "title": if (title.isEmpty()) title = text; break;
                case "sub-title": if (under.isEmpty()) under = text; break;
                case "category": if (genre.isEmpty()) genre = text; break;
                case "desc": if (about.isEmpty()) about = text; break;
                case "programme":
                    if (title.isEmpty()) return;
                    if (!under.isEmpty() && !under.equalsIgnoreCase(title) && !about.startsWith(under)) about = under + (about.isEmpty() ? "" : under.matches(".*[.!?…]") ? " " + about : ". " + about);
                    Programme one = new Programme(title, start, end, about, genre.isEmpty() ? List.of() : List.of(genre));
                    for (String key : ours) {
                        List<Programme> guide = found.computeIfAbsent(key, k -> new ArrayList<>());
                        if (guide.size() < EACH) guide.add(one);
                    }
                    ours = Set.of();
                    break;
                default: break;
            }
        }

        /** Nothing else is ever fetched because the file says so. */
        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            return new InputSource(new StringReader(""));
        }
    }
}
