package online.soovee.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What to call the sounds and subtitles, so that people know which one to choose. */
final class Tracks {
    /** @param channels of the sound, 0 when unknown or for subtitles */
    record Track(String language, int channels, boolean described, boolean hearing, boolean dolby, String description) { }

    record Words(String track, String original, String several, String described, String hearing) { }

    private static final Map<String, String> SHORT = Map.of("cze", "cs", "ces", "cs", "slo", "sk", "slk", "sk", "ger", "de",
            "deu", "de", "fre", "fr", "fra", "fr", "eng", "en", "pol", "pl");

    private Tracks() { }

    /**
     * Some televisions (MediaTek) leave Android's own fields empty and tell it in their extras: kind 2 is the description
     * for the blind and 3 the clear sound, coding 1 is AC-3. Its count of channels is a code of its own, not a number.
     */
    static Track of(String language, int channels, boolean described, boolean hearing, String description, Map<String, String> extra) {
        boolean maker = extra.containsKey("key_AudioEditorialClass");
        String kind = extra.getOrDefault("key_AudioEditorialClass", "");
        return new Track(language.trim(), maker ? 0 : channels, described || kind.equals("2"),
                hearing || kind.equals("3") || "true".equals(extra.get("key_HearingImpaired")), "1".equals(extra.get("key_AudioEncodeType")), description);
    }

    /** One name each. Two that would read the same get what the station says about them, or a number. */
    static List<String> names(List<Track> tracks, Words words, Locale locale) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < tracks.size(); i++) names.add(name(tracks.get(i), i + 1, words, locale));
        List<String> told = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String more = tracks.get(i).description();
            boolean twice = Collections.frequency(names, names.get(i)) > 1;
            told.add(twice && !more.isEmpty() ? names.get(i) + ", " + more : names.get(i));
        }
        List<String> unique = new ArrayList<>();
        for (int i = 0; i < told.size(); i++)
            unique.add(Collections.frequency(told, told.get(i)) > 1 ? told.get(i) + " (" + (i + 1) + ")" : told.get(i));
        return unique;
    }

    private static String name(Track track, int number, Words words, Locale locale) {
        String code = track.language().toLowerCase(Locale.ROOT);
        StringBuilder name = new StringBuilder(language(code, words, locale));
        if (name.length() == 0) name.append(String.format(words.track(), number));
        if (track.channels() == 6) name.append(" 5.1");
        else if (track.channels() == 8) name.append(" 7.1");
        if (track.dolby()) name.append(", Dolby");
        // "qad" is what some stations send in place of a language.
        if (track.described() || code.equals("qad")) name.append(", ").append(words.described());
        if (track.hearing()) name.append(", ").append(words.hearing());
        return name.toString();
    }

    private static String language(String code, Words words, Locale locale) {
        switch (code) {
            case "": case "und": case "mis": case "zxx": case "qad": return "";
            case "qaa": return words.original();
            case "mul": return words.several();
            default:
                String name = Locale.forLanguageTag(SHORT.getOrDefault(code, code)).getDisplayLanguage(locale);
                return name.isEmpty() ? code : name.substring(0, 1).toUpperCase(locale) + name.substring(1);
        }
    }
}
