package online.soovee.tv;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The guide as it was last read, kept between starts: the TV reads it anew from each multiplex, slowly, and only
 * for the one it is tuned to. By {@link Channel#key()}, so a new scan does not lose it.
 */
final class GuideMemory {
    private final Map<String, List<Programme>> guides = new HashMap<>();

    List<Programme> of(String channel) {
        return guides.getOrDefault(channel, List.of());
    }

    Map<String, List<Programme>> all() {
        return new HashMap<>(guides);
    }

    /** Adds what was read now; true when it changed anything. */
    boolean learn(String channel, List<Programme> fresh, long now) {
        List<Programme> old = of(channel), merged = merge(old, fresh, now);
        if (merged.equals(old)) return false;
        if (merged.isEmpty()) guides.remove(channel);
        else guides.put(channel, merged);
        return true;
    }

    /** The new reading wins wherever the two overlap (schedules change); what has ended is dropped. */
    static List<Programme> merge(List<Programme> old, List<Programme> fresh, long now) {
        List<Programme> merged = new ArrayList<>();
        for (Programme p : fresh) if (usable(p, now) && !merged.contains(p)) merged.add(p);
        int read = merged.size();
        for (Programme p : old) {
            boolean replaced = false;
            for (int i = 0; i < read && !replaced; i++) {
                Programme newer = merged.get(i);
                replaced = p.start() < newer.end() && newer.start() < p.end();
            }
            if (!replaced && usable(p, now)) merged.add(p);
        }
        merged.sort(Comparator.comparingLong(Programme::start));
        return merged;
    }

    /**
     * What is broadcast, with the public guide in the gaps. Its times differ by minutes: a programme is cut to its gap,
     * and one mostly covered is the same one again.
     */
    static List<Programme> fill(List<Programme> aired, List<Programme> web) {
        List<Programme> all = new ArrayList<>(aired);
        for (Programme p : web) {
            long start = p.start(), end = p.end();
            for (Programme q : all) {
                if (q.end() <= start || q.start() >= end) continue;
                if (q.start() > start) end = q.start();
                else start = q.end();
            }
            if (end > start && (end - start) * 2 >= p.end() - p.start()) all.add(new Programme(p.title(), start, end, p.text(), p.facts()));
        }
        all.sort(Comparator.comparingLong(Programme::start));
        return all;
    }

    private static boolean usable(Programme p, long now) {
        return p.end() > now && p.end() > p.start() && !p.title().trim().isEmpty();
    }

    List<String> lines() {
        List<String> lines = new ArrayList<>();
        guides.forEach((channel, guide) -> {
            for (Programme p : guide) lines.add(plain(channel) + '\t' + p.start() + '\t' + p.end() + '\t' + plain(p.title())
                    + (p.text().isEmpty() && p.facts().isEmpty() ? "" : '\t' + plain(p.text()) + '\t' + plain(String.join("\u001F", p.facts()))));
        });
        return lines;
    }

    /** A damaged line costs one programme, never the start of the app. */
    static GuideMemory from(Collection<String> lines, long now) {
        Map<String, List<Programme>> read = new HashMap<>();
        for (String line : lines) {
            String[] parts = line.split("\t", 6);
            if (parts.length < 4) continue;
            try {
                read.computeIfAbsent(parts[0], key -> new ArrayList<>())
                        .add(new Programme(parts[3], Long.parseLong(parts[1]), Long.parseLong(parts[2]), parts.length > 4 ? parts[4] : "",
                                parts.length > 5 && !parts[5].isEmpty() ? List.of(parts[5].split("\u001F")) : List.of()));
            } catch (NumberFormatException damaged) {
                // Skipped.
            }
        }
        GuideMemory memory = new GuideMemory();
        read.forEach((channel, guide) -> memory.learn(channel, guide, now));
        return memory;
    }

    private static String plain(String text) {
        return text.replaceAll("[\\t\\r\\n]+", " ");
    }
}
