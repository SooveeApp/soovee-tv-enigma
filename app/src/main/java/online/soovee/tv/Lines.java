package online.soovee.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Longer texts cut into lines. Measuring is slow on a TV, so the last few texts are remembered. */
final class Lines {
    private record Asked(String text, float size, float wide) { }

    private final Map<Asked, List<String>> known = new HashMap<>();

    List<String> of(Paper p, String text, float size, int weight, float wide) {
        Asked asked = new Asked(text, size, wide);
        List<String> lines = known.get(asked);
        if (lines != null) return lines;
        lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            if (line.length() > 0 && p.width(line + " " + word, size, weight) > wide) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        if (known.size() > 12) known.clear();
        known.put(asked, lines);
        return lines;
    }

    /** Draws at most so many lines, the last one with an ellipsis when there is more; true when all of it fitted. */
    boolean draw(Paper p, String text, float x, float y, float size, float wide, int from, int most, int color) {
        List<String> lines = of(p, text, size, 550, wide);
        for (int i = from; i < Math.min(lines.size(), from + most); i++) {
            boolean cut = i == from + most - 1 && i < lines.size() - 1;
            p.text(cut ? lines.get(i) + " " + lines.get(i + 1) : lines.get(i), x, y + (i - from) * size * 1.5f, size, 550, color, cut ? wide : 0);
        }
        return lines.size() <= from + most;
    }
}
