package online.soovee.tv;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What one programme is about and what follows it, in the panel at the right side of the screen. */
final class About {
    private static final int WHITE = 0xFFFFFFFF, SKY = 0xFF72D6EC, SUB = 0xFFADC0CD, LIGHT = 0xFFD4DFE8, LINE = 0x60536572;
    private static final float X = 604.5f, WIDE = 327.5f, IN = 287.5f, TEXT = 11.5f;
    private static final int MOST = 12, SHORT = 7, LONG = 17;

    private final Channel channel;
    private final List<Programme> list = new ArrayList<>();
    private final Lines lines = new Lines();
    private final ZoneId zone;
    private int at, from, last;
    private boolean whole, more, closed;

    /** @param time the first programme shown is the one running then */
    About(Channel channel, List<Programme> guide, long time, ZoneId zone) {
        this.channel = channel;
        this.zone = zone;
        for (Programme p : guide) if (p.end() > time && list.size() < MOST) list.add(p);
    }

    boolean closed() {
        return closed;
    }

    Programme shown() {
        return list.isEmpty() ? null : list.get(at);
    }

    /** False for a key that is none of the panel's: it closes and the key goes where it would have gone. */
    boolean key(Keys.Key key) {
        switch (key) {
            case UP:
                if (whole) from = Math.max(0, from - 1);
                else at = Math.max(0, at - 1);
                return true;
            case DOWN:
                if (whole) from = Math.min(last, from + 1);
                else at = Math.min(Math.max(0, list.size() - 1), at + 1);
                return true;
            case OK:
                if (whole) whole = false;
                else whole = more;
                from = 0;
                return true;
            case BACK:
                if (whole) {
                    whole = false;
                    from = 0;
                    return true;
                }
                closed = true;
                return true;
            case LEFT: case RIGHT: case INFO:
                closed = true;
                return true;
            case HOLD: return true;
            default:
                closed = true;
                return false;
        }
    }

    private String at(long time) {
        return DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(Instant.ofEpochMilli(time));
    }

    /** "" for today. */
    static String day(long time, long now, ZoneId zone) {
        java.time.LocalDate day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate(), today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        if (day.equals(today)) return "";
        if (day.equals(today.plusDays(1))) return "zítra";
        return DateTimeFormatter.ofPattern("EEEE d. M.", Locale.forLanguageTag("cs-CZ")).format(day);
    }

    /** Length and what else is known, as small labels; where the next one would start. */
    static float facts(Paper p, Programme on, float x, float y, float right) {
        List<String> facts = new ArrayList<>();
        // Some radios announce one programme for the whole day.
        if (on.end() - on.start() < 12 * 60 * 60_000L) facts.add((on.end() - on.start()) / 60_000 + " min");
        facts.addAll(on.facts());
        for (String fact : facts) {
            float w = p.width(fact, 9.5f, 700) + 16;
            if (x + w > right) break;
            p.box(x, y, w, 18, 9, 0x1872D6EC, 0x6072D6EC, 1);
            p.text(fact, x + 8, y + 12.7f, 9.5f, 700, LIGHT, 0);
            x += w + 6;
        }
        return x;
    }

    void draw(Paper p, long now) {
        float x = X + 20;
        p.box(X, 29, WIDE, 482, 12, 0xF20B111B, 0x38A8C0D4, .7f);
        Tile.draw(p, channel.name(), channel.key(), x, 46, 56, 32, 11);
        p.text(channel.name(), x + 68, 60, 12, 750, WHITE, 215);
        Programme on = shown();
        if (on == null) {
            p.text("Program není k dispozici", x, 112, 15, 750, WHITE, IN);
            lines.draw(p, "Stanice ho teď nevysílá, nebo se ještě nenačetl.", x, 134, TEXT, IN, 0, 3, SUB);
            foot(p, "Zpět zavřít");
            return;
        }
        boolean running = on.start() <= now && now < on.end();
        String day = day(on.start(), now, zone);
        p.text(running ? "Právě vysílá" : day.isEmpty() ? "Bude vysílat" : "Bude vysílat · " + day, x + 68, 75, 10, 600, SUB, 215);
        List<String> title = lines.of(p, on.title(), 18, 800, IN - 16);
        float y = 108;
        for (int i = 0; i < Math.min(2, title.size()); i++, y += 22) {
            boolean cut = i == 1 && title.size() > 2;
            p.text(cut ? title.get(1) + " " + title.get(2) : title.get(i), x, y, 18, 800, WHITE, IN);
        }
        String start = at(on.start()), end = at(on.end());
        if (running) {
            float left = p.width(start, 10.5f, 700) + 9, right = p.width(end, 10.5f, 700);
            p.text(start, x, y, 10.5f, 700, LIGHT, 0);
            p.box(x + left, y - 5, IN - left - right - 9, 3, 1.5f, 0x40FFFFFF, 0, 0);
            p.box(x + left, y - 5, Math.max(1, (IN - left - right - 9) * on.progress(now) / 100), 3, 1.5f, SKY, 0, 0);
            p.text(end, x + IN - right, y, 10.5f, 700, LIGHT, 0);
        } else p.text(start + "–" + end, x, y, 10.5f, 700, LIGHT, 0);
        facts(p, on, x, y + 11, x + IN);
        y += 50;
        String text = on.text().isEmpty() ? "Popis pořadu stanice neposílá." : on.text();
        int all = lines.of(p, text, TEXT, 550, IN).size();
        if (whole) {
            last = Math.max(0, all - LONG);
            from = Math.min(from, last);
            lines.draw(p, text, x, y, TEXT, IN, from, LONG, LIGHT);
            foot(p, last > 0 ? "↑ ↓ číst dál · Zpět" : "Zpět");
            return;
        }
        more = !lines.draw(p, text, x, y, TEXT, IN, 0, SHORT, on.text().isEmpty() ? SUB : LIGHT);
        p.box(x, 312, IN, .5f, 0, LINE, 0, 0);
        p.text("DÁL NA TÉHLE STANICI", x, 330, 9.5f, 800, SKY, IN);
        for (int i = 1; i <= 3 && at + i < list.size(); i++) {
            Programme next = list.get(at + i);
            float row = 335 + (i - 1) * 45;
            p.text(at(next.start()), x, row + 20, 12, 750, SUB, 0);
            p.text(next.title(), x + 46, row + 20, 13, 750, WHITE, IN - 46);
            String later = day(next.start(), now, zone);
            p.text((next.end() - next.start()) / 60_000 + " min" + (later.isEmpty() ? "" : " · " + later), x + 46, row + 35, 10, 600, SUB, IN - 46);
        }
        foot(p, (list.size() > 1 ? "↑ ↓ další pořady · " : "") + (more ? "OK celý popis · " : "") + "Zpět zavřít");
    }

    private static void foot(Paper p, String keys) {
        p.box(X + 20, 474, IN, .5f, 0, LINE, 0, 0);
        p.text(keys, X + 20, 496, 10, 650, SUB, IN);
    }
}
