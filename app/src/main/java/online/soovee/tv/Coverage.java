package online.soovee.tv;

import java.util.LinkedHashMap;
import java.util.Map;

/** Which facts the TV really fills in: for each column how many rows have it, and one example. */
final class Coverage {
    private static final int EXAMPLE = 80;
    private final Map<String, Integer> filled = new LinkedHashMap<>();
    private final Map<String, String> examples = new LinkedHashMap<>();
    private int rows;

    void row() {
        rows++;
    }

    void value(String column, String value) {
        boolean has = value != null && !value.isEmpty();
        filled.merge(column, has ? 1 : 0, Integer::sum);
        if (has) examples.putIfAbsent(column, value.replaceAll("\\s+", " "));
    }

    String text(String title) {
        StringBuilder text = new StringBuilder(title).append(": ").append(rows).append(" rows\n");
        StringBuilder empty = new StringBuilder();
        filled.forEach((column, count) -> {
            if (count == 0) {
                empty.append(' ').append(column);
                return;
            }
            String example = examples.get(column);
            if (example.length() > EXAMPLE) example = example.substring(0, EXAMPLE) + "…";
            text.append("  ").append(column).append(": ").append(count).append(", e.g. ").append(example).append('\n');
        });
        if (empty.length() > 0) text.append("  empty:").append(empty).append('\n');
        return text.toString();
    }
}
