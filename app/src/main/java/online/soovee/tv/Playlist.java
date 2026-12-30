package online.soovee.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

/**
 * A list of stations from the internet in any of the usual forms: M3U and M3U8 with everything players write into them,
 * PLS, XSPF, ASX, a bouquet of Enigma2, JSON, and plain lines of "name,address". Which one it is, is seen from the text.
 */
final class Playlist {
    static final int MOST = 20_000;

    /** @param guideId what the guide calls it, empty when the list does not say */
    record Station(String name, String url, String group, String logo, String guideId, boolean radio, Map<String, String> headers) { }

    final List<Station> stations = new ArrayList<>();
    /** Addresses of guides the list names itself. */
    final Set<String> guides = new LinkedHashSet<>();
    /** Entries whose kind of address no player here understands. */
    int skipped;

    private final String base;

    private Playlist(String base) {
        this.base = base;
    }

    static Playlist read(byte[] data, String address) throws IOException {
        String text = text(data);
        Playlist list = new Playlist(address);
        String start = text.substring(0, Math.min(text.length(), 4000)).trim(), low = start.toLowerCase(Locale.ROOT);
        if (start.isEmpty()) throw new IOException(Say.it("Seznam je prázdný.", "The list is empty."));
        try {
            if (low.startsWith("#name") || low.startsWith("#service")) list.bouquet(text);
            else if (low.startsWith("[playlist]")) list.pls(text);
            else if (start.startsWith("<")) list.xml(text);
            else if (start.startsWith("{") || start.startsWith("[")) list.json(new JSONTokener(text).nextValue(), "", 0);
            else if (low.startsWith("#ext") || text.contains("#EXTINF")) list.m3u(text);
            else list.plain(text);
        } catch (JSONException | SAXException | ParserConfigurationException damaged) {
            throw new IOException(Say.it("Seznam je poškozený.", "The list is damaged."), damaged);
        }
        if (list.stations.isEmpty()) throw new IOException(list.skipped > 0
                ? Say.it("Adresy v seznamu neumím přehrát.", "I cannot play the addresses in the list.")
                : Say.it("V seznamu jsem nenašel žádné stanice.", "I found no stations in the list."));
        return list;
    }

    /** UTF-8 as it should be, otherwise the older Central European writing. */
    static String text(byte[] data) {
        if (data.length > 1 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        if (data.length > 1 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            return text.startsWith("\uFEFF") ? text.substring(1) : text;
        } catch (CharacterCodingException older) {
            return new String(data, Charset.forName("windows-1250"));
        }
    }

    // M3U

    private static final Pattern FACT = Pattern.compile("([A-Za-z0-9_-]+)=(\"[^\"]*\"|'[^']*'|[^\\s,\"']+)");
    /** Written in the parts of a stream, never in a list of stations. */
    private static final Pattern STREAM = Pattern.compile("(?m)^#EXT-X-(?:TARGETDURATION|STREAM-INF|MEDIA-SEQUENCE)");

    private void m3u(String text) {
        if (STREAM.matcher(text).find()) {
            String path = base.replaceAll("[?#|].*$", ""), name = path.substring(path.lastIndexOf('/') + 1).replaceAll("(?i)\\.m3u8?$", "");
            add(name.isEmpty() ? "Stream" : name, base, "", "", "", false, Map.of());
            return;
        }
        String name = "", group = "", common = "";
        Map<String, String> facts = Map.of(), headers = new LinkedHashMap<>();
        boolean described = false;
        for (String raw : text.split("\\r\\n|\\r|\\n")) {
            String line = raw.trim(), low = line.toLowerCase(Locale.ROOT);
            if (line.isEmpty()) continue;
            if (low.startsWith("#extm3u")) {
                Map<String, String> all = facts(line);
                for (String key : new String[]{"url-tvg", "x-tvg-url", "tvg-url", "url-epg"}) if (all.containsKey(key)) guide(all.get(key));
            } else if (low.startsWith("#extinf")) {
                int comma = comma(line);
                name = comma < 0 ? "" : line.substring(comma + 1).trim();
                facts = facts(comma < 0 ? line : line.substring(0, comma));
                group = "";
                described = true;
            } else if (low.startsWith("#extgrp:")) {
                // Before the first line of a station it holds for all that follow, after it for that one.
                if (described) group = line.substring(8).trim();
                else common = line.substring(8).trim();
            } else if (low.startsWith("#extvlcopt:")) {
                option(headers, line.substring(11), "http-");
            } else if (low.startsWith("#kodiprop:")) {
                Matcher sent = Pattern.compile("(?i)(?:stream|manifest|common)_headers=(.*)").matcher(line);
                if (sent.find()) headers(headers, sent.group(1));
            } else if (low.startsWith("#exthttp:")) {
                try {
                    JSONObject sent = new JSONObject(line.substring(9));
                    for (Iterator<String> i = sent.keys(); i.hasNext(); ) {
                        String key = i.next();
                        header(headers, key, sent.optString(key));
                    }
                } catch (JSONException odd) {
                    // The station may well play without them.
                }
            } else if (!line.startsWith("#")) {
                Map<String, String> own = new LinkedHashMap<>(headers);
                header(own, "User-Agent", facts.getOrDefault("user-agent", facts.getOrDefault("http-user-agent", "")));
                header(own, "Referer", facts.getOrDefault("referer", facts.getOrDefault("http-referrer", "")));
                String in = facts.getOrDefault("group-title", ""), called = facts.getOrDefault("tvg-name", "");
                String type = facts.getOrDefault("type", "") + facts.getOrDefault("tvg-type", "");
                add(!name.isEmpty() ? name : called, line, !in.isEmpty() ? in : !group.isEmpty() ? group : common,
                        facts.getOrDefault("tvg-logo", facts.getOrDefault("logo", "")), facts.getOrDefault("tvg-id", ""),
                        "true".equalsIgnoreCase(facts.get("radio")) || "1".equals(facts.get("radio")) || type.toLowerCase(Locale.ROOT).contains("radio"), own);
                name = group = "";
                facts = Map.of();
                headers.clear();
                described = false;
            }
        }
    }

    private static Map<String, String> facts(String line) {
        Map<String, String> facts = new LinkedHashMap<>();
        for (Matcher m = FACT.matcher(line); m.find(); ) facts.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT), m.group(2).replaceAll("^[\"']|[\"']$", "").trim());
        return facts;
    }

    /** The one before the name: commas stand in the quoted facts and in the names as well. */
    private static int comma(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) return i;
        }
        return line.lastIndexOf(',');
    }

    // What to tell the server

    private static void option(Map<String, String> headers, String option, String prefix) {
        int is = option.indexOf('=');
        String key = is < 0 ? "" : option.substring(0, is).trim().toLowerCase(Locale.ROOT);
        if (key.startsWith(prefix)) header(headers, key.substring(prefix.length()), option.substring(is + 1).trim().replaceAll("^\"|\"$", ""));
    }

    private static void headers(Map<String, String> headers, String written) {
        for (String one : written.split("&")) {
            int is = one.indexOf('=');
            if (is <= 0) continue;
            String value = one.substring(is + 1);
            try {
                value = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
            } catch (IOException | IllegalArgumentException asWritten) {
                // Not encoded.
            }
            header(headers, one.substring(0, is), value);
        }
    }

    private static final List<String> SENT = Arrays.asList("User-Agent", "Referer", "Origin", "Cookie", "Authorization", "Accept", "Accept-Language");

    private static void header(Map<String, String> headers, String name, String value) {
        name = name.trim();
        if (name.equalsIgnoreCase("referrer")) name = "Referer";
        for (String known : SENT) if (known.equalsIgnoreCase(name)) name = known;
        boolean fits = SENT.contains(name) || name.toLowerCase(Locale.ROOT).startsWith("x-");
        if (fits && !value.isEmpty() && value.chars().allMatch(c -> c >= 32 && c < 127)) headers.put(name, value);
    }

    // The others

    private void pls(String text) {
        Map<Integer, String[]> entries = new TreeMap<>();
        for (Matcher m = Pattern.compile("(?im)^\\s*(File|Title)(\\d{1,6})\\s*=\\s*(.*?)\\s*$").matcher(text); m.find(); )
            entries.computeIfAbsent(Integer.parseInt(m.group(2)), n -> new String[]{"", ""})[m.group(1).equalsIgnoreCase("File") ? 0 : 1] = m.group(3);
        for (String[] one : entries.values()) if (!one[0].isEmpty()) add(one[1], one[0], "", "", "", false, Map.of());
    }

    /** "#SERVICE 4097:0:1:…:http%3a//address:Name"; what comes from an aerial has no address and is left out. */
    private void bouquet(String text) {
        String group = "", url = "", name = "";
        boolean radio = false;
        for (String line : (text + "\n#SERVICE end").split("\\r?\\n")) {
            line = line.trim();
            String low = line.toLowerCase(Locale.ROOT);
            if (low.startsWith("#description")) {
                String said = line.substring(12).replaceFirst("^:?\\s*", "").trim();
                if (!said.isEmpty()) {
                    if (url.isEmpty() && name.equals("group")) group = said;
                    else name = said;
                }
            } else if (low.startsWith("#service")) {
                if (!url.isEmpty()) add(name, url, group, "", "", radio, Map.of());
                String[] parts = line.substring(8).replaceFirst("^:?\\s*", "").split(":", 12);
                url = name = "";
                if (parts.length > 10 && parts[1].equals("64")) {
                    group = parts.length > 11 ? parts[11].trim() : "";
                    name = "group";
                } else if (parts.length > 10 && parts[10].toLowerCase(Locale.ROOT).contains("%3a//")) {
                    url = parts[10].replaceAll("(?i)%3a", ":");
                    name = parts.length > 11 ? parts[11].trim() : "";
                    radio = parts[2].equals("2") || parts[2].equalsIgnoreCase("A");
                }
            }
        }
    }

    /** "Name,address" with "Group,#genre#" between, or addresses alone. */
    private void plain(String text) {
        String group = "";
        for (String line : text.split("\\r?\\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            int genre = line.toLowerCase(Locale.ROOT).indexOf(",#genre#");
            Matcher address = Pattern.compile("(?i)(?:^|[,;\\t|]\\s*)([a-z][a-z0-9+.-]*://\\S.*)$").matcher(line);
            if (genre >= 0) group = line.substring(0, genre).trim();
            // Several addresses of one station stand behind each other with a cross between.
            else if (address.find()) add(line.substring(0, address.start()).trim(), address.group(1).replaceAll("#[a-zA-Z]+://.*$", ""), group, "", "", false, Map.of());
        }
    }

    private void json(Object node, String group, int depth) throws JSONException {
        if (depth > 6) return;
        if (node instanceof JSONArray all) {
            for (int i = 0; i < all.length(); i++) json(all.get(i), group, depth + 1);
            return;
        }
        if (!(node instanceof JSONObject one)) return;
        String url = said(one, "url", "stream_url", "streamUrl", "stream", "src", "link", "file", "manifest"), name = said(one, "name", "title", "channel", "label");
        if (url.contains("://")) {
            String in = said(one, "group", "group-title", "category", "genre", "country");
            add(name, url, in.isEmpty() ? group : in, said(one, "logo", "tvg-logo", "icon", "image", "stream_icon", "favicon"),
                    said(one, "tvg-id", "tvg_id", "epg_id", "epg_channel_id", "epgId"), said(one, "type", "kind", "media").toLowerCase(Locale.ROOT).contains("radio"), Map.of());
            return;
        }
        guide(said(one, "epg", "epg_url", "url-tvg", "xmltv"));
        for (Iterator<String> i = one.keys(); i.hasNext(); ) {
            Object in = one.get(i.next());
            if (in instanceof JSONArray || in instanceof JSONObject) json(in, name.isEmpty() ? group : name, depth + 1);
        }
    }

    private static String said(JSONObject from, String... keys) {
        for (String key : keys) if (from.opt(key) instanceof String text && !text.trim().isEmpty()) return text.trim();
        return "";
    }

    private void xml(String text) throws IOException, SAXException, ParserConfigurationException {
        if (Pattern.compile("(?s)^\\s*(?:<\\?.*?\\?>|<!.*?>|\\s)*<tv[\\s>]").matcher(text).find())
            throw new IOException(Say.it("Tohle je televizní program, ne seznam stanic. Přidejte ho jako program.", "This is a guide, not a list of stations. Add it as a guide."));
        // ASX is written loosely, with any letters and unescaped addresses.
        if (Pattern.compile("(?i)<asx").matcher(text).find()) {
            for (Matcher entry = Pattern.compile("(?is)<entry.*?</entry>").matcher(text); entry.find(); ) {
                Matcher at = Pattern.compile("(?i)<ref\\s+href\\s*=\\s*[\"']([^\"']+)").matcher(entry.group()), title = Pattern.compile("(?is)<title>(.*?)</title>").matcher(entry.group());
                if (at.find()) add(title.find() ? title.group(1).trim() : "", at.group(1).replace("&amp;", "&"), "", "", "", false, Map.of());
            }
            return;
        }
        SAXParserFactory.newInstance().newSAXParser().parse(new InputSource(new StringReader(text)), new DefaultHandler() {
            private final StringBuilder said = new StringBuilder();
            private final Map<String, String> track = new LinkedHashMap<>();
            private boolean inside;

            @Override
            public void startElement(String uri, String local, String name, Attributes facts) {
                said.setLength(0);
                if (!plain(name).equals("track")) return;
                inside = true;
                track.clear();
            }

            @Override
            public void characters(char[] text, int from, int length) {
                if (said.length() < 4000) said.append(text, from, length);
            }

            @Override
            public void endElement(String uri, String local, String name) {
                String element = plain(name);
                if (!inside) return;
                if (element.equals("track")) {
                    inside = false;
                    if (track.containsKey("location")) add(track.getOrDefault("title", ""), track.get("location"), track.getOrDefault("album", ""), track.getOrDefault("image", ""),
                            track.getOrDefault("identifier", ""), false, Map.of());
                } else track.putIfAbsent(element, said.toString().trim());
                said.setLength(0);
            }

            private String plain(String name) {
                return name.substring(name.indexOf(':') + 1).toLowerCase(Locale.ROOT);
            }

            @Override
            public InputSource resolveEntity(String publicId, String systemId) {
                return new InputSource(new StringReader(""));
            }
        });
    }

    // Both ends of it

    private void guide(String written) {
        for (String one : written.split("[,;\\s]+(?=https?://)|,$")) if (one.trim().matches("(?i)https?://.+") && guides.size() < 5) guides.add(one.trim());
    }

    private static final Pattern PLAYS = Pattern.compile("(?i)^(?:https?|rtsp|udp)://.+");

    private void add(String name, String url, String group, String logo, String guideId, boolean radio, Map<String, String> headers) {
        if (stations.size() >= MOST) return;
        Map<String, String> sent = new LinkedHashMap<>(headers);
        // "address|User-Agent=…&Referer=…"; bouquets write the same behind a cross.
        Matcher behind = Pattern.compile("(?i)(?:\\|([a-z-]+=.*)|#((?:user-agent|referer|referrer|origin|cookie)=.*))$").matcher(url);
        if (behind.find()) {
            headers(sent, behind.group(1) != null ? behind.group(1) : behind.group(2));
            url = url.substring(0, behind.start());
        }
        url = url.trim();
        if (!url.contains("://")) try {
            url = URI.create(base).resolve(url.replace(" ", "%20")).toString();
        } catch (IllegalArgumentException odd) {
            skipped++;
            return;
        }
        url = url.replaceFirst("(?i)^udp://@", "udp://");
        if (!PLAYS.matcher(url).matches()) {
            skipped++;
            return;
        }
        if (name.trim().isEmpty()) {
            String path = url.replaceAll("[?#].*$", "").replaceAll("/+$", "");
            name = path.substring(path.lastIndexOf('/') + 1);
        }
        String in = Names.slug(group);
        stations.add(new Station(name.trim().replaceAll("\\s+", " "), url, group.trim(), logo.trim(), guideId.trim(), radio || in.startsWith("radi") || in.endsWith("radio") || in.endsWith("radia"), Map.copyOf(sent)));
    }
}
