package online.soovee.tv;

import java.util.List;

/**
 * One programme of the guide, in milliseconds since 1970.
 * @param text what it is about, empty when the station sends nothing
 * @param facts short labels: the genre, subtitles, sound description
 */
record Programme(String title, long start, long end, String text, List<String> facts) {
    Programme(String title, long start, long end) {
        this(title, start, end, "", List.of());
    }

    static Programme now(List<Programme> guide, long time) {
        for (Programme p : guide) if (p.start <= time && time < p.end) return p;
        return null;
    }

    /** The first one that has not begun yet. */
    static Programme next(List<Programme> guide, long time) {
        Programme next = null;
        for (Programme p : guide) if (p.start > time && (next == null || p.start < next.start)) next = p;
        return next;
    }

    /** The programme at the time, or a nameless one filling the gap there: the guide's table has no holes. */
    static Programme cell(List<Programme> guide, long time) {
        Programme on = now(guide, time);
        if (on != null) return on;
        long start = Long.MIN_VALUE / 4, end = Long.MAX_VALUE / 4;
        for (Programme p : guide) {
            if (p.end <= time) start = Math.max(start, p.end);
            if (p.start > time) end = Math.min(end, p.start);
        }
        return new Programme("", start, end);
    }

    /** How much of it has been on air, 0 to 100. */
    int progress(long time) {
        if (end <= start) return 0;
        return (int) Math.max(0, Math.min(100, (time - start) * 100 / (end - start)));
    }
}
