package online.soovee.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Channel names as people know them: the multiplex sends "CT 2 HD T2" and "KINO BARRANDOV". */
final class Names {
    /**
     * ČT1 is broadcast once per region; only the regional news in the evening differ. The first one found is kept:
     * "" and PHA are Prague and Bohemia, JZC the south-west. An aerial mostly gets only its own.
     */
    static final List<String> REGIONS = Arrays.asList("", "PHA", "JZC", "SVC", "SM", "JM");

    private static final Pattern TECHNICAL = Pattern.compile("(?i)\\s+(T2|HEVC)(?=\\s|$)");
    private static final Pattern HIGH = Pattern.compile("(?i)\\s+U?HD$");
    private static final Pattern CT = Pattern.compile("(?i)^[CČ]T\\s*(\\d+|sport|:D|art)(.*)$");
    private static final Pattern CT1 = Pattern.compile("^ČT1(?: (?!HD$)([A-ZČŽŠ]{2,3}))?(?: HD)?$");

    /**
     * Stations known to be broadcast once per region, each country's own. What follows the name is the region and
     * everybody writes it differently ("BBC One Lon", "BBC One London HD"), so it is not checked where it cannot be mistaken.
     */
    private static final String[][] REGIONAL = {
            {"WDR", "WDR(?: .+)?"}, {"NDR", "NDR(?: .+)?"}, {"MDR", "MDR(?: .+)?"}, {"SWR", "SWR(?: .+)?"}, {"rbb", "rbb(?: .+)?"},
            {"BR Fernsehen", "BR(?: Fernsehen| FS)? (?:Nord|S(?:ü|ue)d)"}, {"ORF 2", "ORF ?2(?: .+)?"},
            {"BBC One", "BBC (?:One|1)(?: .+)?"}, {"ITV1", "ITV ?1(?: .+)?"}, {"TVP3", "TVP ?3(?: .+)?"},
            {"France 3", "France 3(?: .+)?"}, {"Rai 3", "Rai 3(?: .+)?"}, {"La 1", "La 1(?: .+)?"}};
    /** The same an hour later is another channel. */
    private static final Pattern LATER = Pattern.compile("\\+ ?\\d");

    /** Tests and notices of the transmitter's operator, with no programme to watch. */
    private static final Pattern SERVICE = Pattern.compile("(?i)^(test[ -]?\\d*|nala[dď]te se .*)$");
    /** The multiplex sends some names without accents. */
    private static final String[][] ACCENTS = {{"Ocko", "Óčko"}, {"Radiozurnal", "Radiožurnál"}, {"RZ Sport", "Radiožurnál Sport"},
            {"Cesky", "Český"}, {"Ukrajinske Radio", "Ukrajinské rádio"}, {"D-DUR", "D-dur"}, {"Radio Junior", "Rádio Junior"},
            {"Radio Dechovka", "Rádio Dechovka"}, {"Radio Impuls", "Rádio Impuls"}, {"Radio Cas", "Rádio Čas"}, {"RADIO PROGLAS|Radio Proglas", "Rádio Proglas"}, {"STAR", "Star"}, {"MAX", "Max"}, {"ZOOM", "Zoom"}};

    private Names() { }

    static String clean(String sent) {
        String name = TECHNICAL.matcher(sent.trim().replaceAll("\\s+", " ")).replaceAll("").trim();
        if (name.isEmpty()) return sent.trim();
        Matcher ct = CT.matcher(name);
        if (ct.matches()) {
            String which = ct.group(1);
            boolean number = Character.isDigit(which.charAt(0));
            return "ČT" + (number ? which : " " + (which.equalsIgnoreCase(":D") ? ":D" : which.toLowerCase(Locale.ROOT))) + ct.group(2);
        }
        if (name.equalsIgnoreCase("TV NOE")) return "TV Noe";
        if (name.startsWith("CRo ")) name = "ČRo " + name.substring(4);
        StringBuilder words = new StringBuilder();
        for (String word : name.split(" ")) {
            // Short ones are abbreviations: TV, JOJ, CNN, A11.
            boolean shouted = word.length() > 3 && word.chars().allMatch(Character::isUpperCase);
            if (words.length() > 0) words.append(' ');
            words.append(shouted ? word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT) : word);
        }
        String clean = words.toString();
        for (String[] accent : ACCENTS) clean = clean.replaceAll("\\b(?:" + accent[0] + ")\\b", accent[1]);
        return clean;
    }

    /** Only what tells channels apart, "ČT :D/art HD" is ctdart: the logos and the public guide go by it. */
    static String slug(String name) {
        return Normalizer.normalize(HIGH.matcher(name).replaceAll(""), Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
    }

    /** HD stays in the name, most aerial channels are not; also where only the TV's own facts say so. */
    private static String marked(String name, Channel channel) {
        return channel.high() && channel.kind() == Channel.Kind.TV && !HIGH.matcher(name).find() ? name + " HD" : name;
    }

    /** The region of a cleaned ČT1 name ("" without one), or null for every other channel. */
    static String region(String name) {
        Matcher ct1 = CT1.matcher(name);
        if (!ct1.matches()) return null;
        return ct1.group(1) == null ? "" : ct1.group(1).replace('Č', 'C');
    }

    /** Whose regional variant a cleaned name is, or null for a channel that is not known to have any. */
    static String station(String name) {
        if (region(name) != null) return "ČT1";
        String plain = HIGH.matcher(name).replaceAll("");
        if (LATER.matcher(plain).find()) return null;
        for (String[] one : REGIONAL) if (plain.matches("(?iu)" + one[1])) return one[0];
        return null;
    }

    /** Readable names, tests and notices left out; every region stays, the list chooses among them. */
    static List<Channel> readable(List<Channel> channels) {
        List<Channel> readable = new ArrayList<>();
        for (Channel channel : channels) {
            String name = clean(channel.name());
            if (!SERVICE.matcher(name).matches()) readable.add(channel.as(channel.number(), marked(name, channel)));
        }
        return readable;
    }

    /** Readable names, and one ČT1: the preferred region under the lowest number. Expects the list in order. */
    static List<Channel> tidy(List<Channel> channels) {
        Map<String, Channel> regions = new LinkedHashMap<>();
        List<Channel> tidy = new ArrayList<>();
        int place = -1;
        for (Channel channel : channels) {
            String name = clean(channel.name()), region = channel.kind() == Channel.Kind.TV ? region(name) : null;
            if (SERVICE.matcher(name).matches()) continue;
            if (region == null) {
                tidy.add(channel.as(channel.number(), marked(name, channel)));
                continue;
            }
            if (place < 0) place = tidy.size();
            regions.putIfAbsent(region, channel);
        }
        if (place < 0) return tidy;
        Channel first = regions.values().iterator().next(), chosen = first;
        for (String region : REGIONS) {
            if (!regions.containsKey(region)) continue;
            chosen = regions.get(region);
            break;
        }
        tidy.add(place, chosen.as(first.number(), marked(HIGH.matcher(clean(chosen.name())).find() ? "ČT1 HD" : "ČT1", chosen)));
        return tidy;
    }
}
