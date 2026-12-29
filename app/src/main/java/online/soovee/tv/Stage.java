package online.soovee.tv;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Everything on the screen: channels, guide and radios, and over the picture the side list
 * and the information panel. Knows nothing of Android; answers a key with what the activity should do.
 */
final class Stage {
    enum Page { CHANNELS, GUIDE, RADIOS }

    enum Area { TABS, FAVOURITES, ROWS }

    enum Over { NONE, INFO, LIST }

    enum Do { NOTHING, PLAY, MENU, TRACKS, STOP, EXIT }

    record Act(Do what, Channel channel) { }

    private static final int WHITE = 0xFFFFFFFF, SOFT = 0xB8FFFFFF, ACCENT = 0xFF5CC8FF, PANEL = 0xD90F1A2C, EDGE = 0x2EFFFFFF;
    private static final float ROW = 56, CARD = 148, MINUTE_WIDE = 5.5f, GUIDE_LEFT = 136, GUIDE_ROW = 49;
    static final long MINUTE = 60_000, HALF = 30 * MINUTE, AHEAD = 7 * 24 * 60 * MINUTE;
    private static final int GUIDE_ROWS = 7, SIDE_ROWS = 7;
    private static final Act NOTHING = new Act(Do.NOTHING, null);

    private final Words words;
    private final DateTimeFormatter clock;
    private List<Channel> tv = Collections.emptyList(), radios = Collections.emptyList(), favourites = Collections.emptyList();
    private Map<String, List<Programme>> guides = Collections.emptyMap();

    private Page page = Page.CHANNELS;
    private Area area = Area.ROWS;
    private int favourite, row, side;
    private boolean sideAll, loaded;
    private long time, from;
    private float scroll, drawn;
    private Over over = Over.NONE;
    private Channel playing;
    private String note = "", typed = "";

    Stage(Words words, ZoneId zone) {
        this.words = words;
        clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone);
    }

    // What there is to show

    /** After every reading: the selection stays on its channel wherever a scan has moved it. */
    void channels(List<Channel> all, List<String> chosen) {
        String selected = key(rows(), row), starred = key(favourites, favourite), listed = key(sideRows(), side);
        tv = Channel.of(all, Channel.Kind.TV);
        radios = Channel.of(all, Channel.Kind.RADIO);
        favourites = Favourites.of(tv, chosen);
        row = place(rows(), selected, row);
        favourite = place(favourites, starred, favourite);
        if (!loaded && !favourites.isEmpty()) area = Area.FAVOURITES;
        if (area == Area.FAVOURITES && favourites.isEmpty()) area = Area.ROWS;
        if (!sideAll && favourites.isEmpty()) sideAll = true;
        side = place(sideRows(), listed, side);
        loaded = true;
        if (playing != null) {
            int at = Channel.find(all, playing.key());
            if (at >= 0) playing = all.get(at);
        }
        aim();
    }

    void guides(Map<String, List<Programme>> read) {
        guides = read;
    }

    private static String key(List<Channel> list, int at) {
        return at >= 0 && at < list.size() ? list.get(at).key() : null;
    }

    private static int place(List<Channel> list, String key, int old) {
        int at = key == null ? -1 : Channel.find(list, key);
        return at >= 0 ? at : Math.max(0, Math.min(old, list.size() - 1));
    }

    private List<Channel> rows() {
        return page == Page.RADIOS ? radios : tv;
    }

    private List<Channel> sideRows() {
        if (playing != null && playing.kind() == Channel.Kind.RADIO) return radios;
        return sideAll ? tv : favourites;
    }

    private List<Programme> guide(Channel channel) {
        return guides.getOrDefault(channel.key(), Collections.emptyList());
    }

    // Watching

    Channel playing() {
        return playing;
    }

    Over over() {
        return over;
    }

    void play(Channel channel) {
        playing = channel;
        note = "";
        over = Over.INFO;
    }

    /** Back to the page the channel belongs to, standing on it. */
    void stopped() {
        if (playing == null) return;
        if (page != Page.GUIDE) {
            page = playing.kind() == Channel.Kind.RADIO ? Page.RADIOS : Page.CHANNELS;
            area = Area.ROWS;
        }
        row = place(rows(), playing.key(), row);
        playing = null;
        over = Over.NONE;
        typed = "";
        aim();
        drawn = scroll;
    }

    void note(String text) {
        note = text;
        if (over == Over.NONE) over = Over.INFO;
    }

    void hideInfo() {
        if (over == Over.INFO && playing != null && playing.kind() != Channel.Kind.RADIO) over = Over.NONE;
    }

    /** The channel after the playing one among its own kind, or null. */
    Channel step(int by) {
        List<Channel> list = playing != null && playing.kind() == Channel.Kind.RADIO ? radios : tv;
        int at = Channel.step(playing == null ? -1 : Channel.find(list, playing.key()), by, list.size());
        return at < 0 ? null : list.get(at);
    }

    void digit(int digit) {
        typed = typed.length() >= 3 ? String.valueOf(digit) : typed + digit;
    }

    /** The channel with the typed number, or null; the number is spent either way. */
    Channel typed() {
        String number = typed.replaceFirst("^0+(?=.)", "");
        typed = "";
        for (List<Channel> list : List.of(tv, radios)) for (Channel channel : list) if (channel.number().equals(number)) return channel;
        return null;
    }

    // Keys

    Act key(Keys.Key key, long now) {
        if (playing == null) return page == Page.GUIDE && area == Area.ROWS ? inGuide(key, now) : onPage(key, now);
        return over == Over.LIST ? inList(key) : watching(key, now);
    }

    private Act watching(Keys.Key key, long now) {
        switch (key) {
            case UP: case NEXT: return tune(step(1));
            case DOWN: case PREVIOUS: return tune(step(-1));
            case OK: case HOLD:
                over = Over.LIST;
                sideAll = favourites.isEmpty() || Channel.find(favourites, playing.key()) < 0;
                side = place(sideRows(), playing.key(), 0);
                return NOTHING;
            case RIGHT: case INFO:
                if (over == Over.INFO && key == Keys.Key.RIGHT) return new Act(Do.TRACKS, playing);
                over = Over.INFO;
                return NOTHING;
            case GUIDE:
                page = Page.GUIDE;
                area = Area.ROWS;
                aimGuide(now);
                return new Act(Do.STOP, playing);
            case BACK:
                if (over == Over.INFO && playing.kind() != Channel.Kind.RADIO) {
                    over = Over.NONE;
                    return NOTHING;
                }
                return new Act(Do.STOP, playing);
            default:
                hideInfo();
                return NOTHING;
        }
    }

    private Act inList(Keys.Key key) {
        List<Channel> list = sideRows();
        switch (key) {
            case UP: side = Channel.step(side, -1, list.size()); break;
            case DOWN: side = Channel.step(side, 1, list.size()); break;
            case NEXT: side = Math.max(0, side - SIDE_ROWS); break;
            case PREVIOUS: side = Math.max(0, Math.min(list.size() - 1, side + SIDE_ROWS)); break;
            case LEFT: case RIGHT:
                if (playing.kind() == Channel.Kind.RADIO || favourites.isEmpty()) break;
                String on = key(list, side);
                sideAll = !sideAll;
                side = place(sideRows(), on, 0);
                break;
            case OK:
                if (key(list, side) == null) break;
                if (list.get(side).key().equals(playing.key())) over = Over.NONE;
                else return tune(list.get(side));
                break;
            case HOLD: return at(Do.MENU, list, side);
            default: over = Over.NONE;
        }
        return NOTHING;
    }

    private Act onPage(Keys.Key key, long now) {
        List<Channel> list = area == Area.FAVOURITES ? favourites : rows();
        int at = area == Area.FAVOURITES ? favourite : row;
        if (key == Keys.Key.BACK) {
            if (area == Area.TABS) return new Act(Do.EXIT, null);
            area = Area.TABS;
        } else if (key == Keys.Key.GUIDE) {
            page = Page.GUIDE;
            area = Area.ROWS;
            aimGuide(now);
        } else if (area == Area.TABS) {
            if (key == Keys.Key.LEFT || key == Keys.Key.RIGHT) {
                int next = page.ordinal() + (key == Keys.Key.RIGHT ? 1 : -1);
                if (next < 0 || next >= Page.values().length) return NOTHING;
                page = Page.values()[next];
                row = 0;
                drawn = 0;
                if (page == Page.GUIDE) aimGuide(now);
            } else if (key == Keys.Key.DOWN || key == Keys.Key.OK) {
                if (page == Page.CHANNELS && !favourites.isEmpty()) area = Area.FAVOURITES;
                else if (!rows().isEmpty()) area = Area.ROWS;
            }
        } else if (key == Keys.Key.OK) return at(Do.PLAY, list, at);
        else if (key == Keys.Key.HOLD) return at(Do.MENU, list, at);
        else if (area == Area.FAVOURITES) {
            if (key == Keys.Key.LEFT) favourite = Math.max(0, favourite - 1);
            else if (key == Keys.Key.RIGHT) favourite = Math.min(favourites.size() - 1, favourite + 1);
            else if (key == Keys.Key.UP) area = Area.TABS;
            else if (key == Keys.Key.DOWN) {
                area = Area.ROWS;
                row = 0;
            }
        } else if (key == Keys.Key.UP && row == 0) area = page == Page.CHANNELS && !favourites.isEmpty() ? Area.FAVOURITES : Area.TABS;
        else if (key == Keys.Key.UP) row--;
        else if (key == Keys.Key.DOWN) row = Math.max(0, Math.min(list.size() - 1, row + 1));
        else if (key == Keys.Key.NEXT) row = Math.max(0, row - 5);
        else if (key == Keys.Key.PREVIOUS) row = Math.max(0, Math.min(list.size() - 1, row + 5));
        aim();
        return NOTHING;
    }

    private Act inGuide(Keys.Key key, long now) {
        if (tv.isEmpty()) return onPage(Keys.Key.BACK, now);
        Programme cell = Programme.cell(guide(tv.get(row)), time);
        switch (key) {
            case LEFT:
                // Without a programme by the hour, so a channel nobody knows about can be crossed too.
                time = Math.max(now, cell.title().isEmpty() ? Math.max(cell.start() - 1, time - 2 * HALF) : cell.start() - 1);
                break;
            case RIGHT:
                time = Math.min(now + AHEAD, cell.title().isEmpty() ? Math.min(cell.end(), time + 2 * HALF) : cell.end());
                break;
            case UP:
                if (row == 0) area = Area.TABS;
                else row--;
                break;
            case DOWN: row = Math.min(tv.size() - 1, row + 1); break;
            case NEXT: row = Math.max(0, row - GUIDE_ROWS); break;
            case PREVIOUS: row = Math.min(tv.size() - 1, row + GUIDE_ROWS); break;
            case OK: return at(Do.PLAY, tv, row);
            case HOLD: return at(Do.MENU, tv, row);
            case BACK: area = Area.TABS; break;
            default: break;
        }
        while (time >= from + 4 * HALF) from += HALF;
        while (time < from) from -= HALF;
        return NOTHING;
    }

    private void aimGuide(long now) {
        time = now;
        from = now - Math.floorMod(now, HALF);
        row = playing == null ? Math.min(row, Math.max(0, tv.size() - 1)) : place(tv, playing.key(), 0);
    }

    private static Act tune(Channel channel) {
        return channel == null ? NOTHING : new Act(Do.PLAY, channel);
    }

    private static Act at(Do what, List<Channel> list, int at) {
        return at < 0 || at >= list.size() ? NOTHING : new Act(what, list.get(at));
    }

    // Drawing

    private float firstRow() {
        return page == Page.CHANNELS && !favourites.isEmpty() ? 242 : 78;
    }

    private void aim() {
        float top = firstRow() + ROW * row;
        if (area != Area.ROWS || row == 0) scroll = 0;
        else scroll = Math.max(0, Math.max(top - 410, Math.min(scroll, top - 134)));
    }

    /** One step of the scrolling; true while there is more. */
    boolean move() {
        drawn += (scroll - drawn) * .4f;
        if (Math.abs(scroll - drawn) < .5f) drawn = scroll;
        return drawn != scroll;
    }

    void draw(Paper p, long now) {
        if (playing == null) {
            if (page == Page.GUIDE) guide(p, now);
            else page(p, now);
            top(p, now);
        } else {
            if (playing.kind() == Channel.Kind.RADIO) Tile.draw(p, playing.name(), 360, 170, 240, 130, 40);
            if (over == Over.INFO) info(p, now);
            if (over == Over.LIST) list(p, now);
        }
        if (!typed.isEmpty()) {
            p.box(800, 30, 130, 66, 20, PANEL, EDGE, 1);
            p.text(typed, 865 - p.width(typed, 36, 700) / 2, 76, 36, 700, WHITE, 0);
        }
    }

    private void top(Paper p, long now) {
        p.text("Soovee", 40, 43, 17, 600, WHITE, 0);
        p.text("TV", 46 + p.width("Soovee", 17, 600), 43, 17, 600, ACCENT, 0);
        float x = 170;
        String[] names = {words.channels(), words.guide(), words.radios()};
        for (int i = 0; i < names.length; i++) {
            float w = p.width(names[i], 14, 500) + 32;
            boolean on = page.ordinal() == i, focus = on && area == Area.TABS;
            if (on) p.box(x, 22, w, 31, 15.5f, focus ? 0x60FFFFFF : 0x2EFFFFFF, focus ? WHITE : 0x38FFFFFF, focus ? 2 : 1);
            p.text(names[i], x + 16, 42.5f, 14, 500, on ? WHITE : 0xCCFFFFFF, 0);
            x += w + 6;
        }
        String time = at(now);
        p.text(time, 920 - p.width(time, 21, 500), 45, 21, 500, WHITE, 0);
    }

    private void page(Paper p, long now) {
        List<Channel> list = rows();
        if (list.isEmpty()) {
            p.text(loaded ? words.noProgramme() : words.loading(), 40, 110, 16, 500, SOFT, 0);
            return;
        }
        p.clip(0, 64, 960, 476);
        if (page == Page.CHANNELS && !favourites.isEmpty()) {
            float y = -drawn;
            p.text(words.favourites(), 40, 87 + y, 14, 600, SOFT, 0);
            float left = 40 - CARD * Math.max(0, favourite - 5);
            for (int i = 0; i < favourites.size() && y > -220; i++) {
                float x = left + CARD * i;
                if (x < -CARD || x > 960) continue;
                card(p, favourites.get(i), x, 98 + y, area == Area.FAVOURITES && i == favourite, now);
            }
            p.text(words.allChannels(), 40, 231 + y, 14, 600, SOFT, 0);
        }
        for (int i = 0; i < list.size(); i++) {
            float y = firstRow() + ROW * i - drawn;
            if (y > 10 && y < 540) row(p, list.get(i), y, area == Area.ROWS && i == row, now);
        }
        p.unclip();
        float all = firstRow() + ROW * list.size() - 64 + 20, seen = 476;
        if (all > seen) {
            p.box(937, 78, 5, 442, 2.5f, 0x26FFFFFF, 0, 0);
            float tall = Math.max(40, 442 * seen / all);
            p.box(937, 78 + (442 - tall) * Math.min(1, drawn / (all - seen)), 5, tall, 2.5f, 0xE6FFFFFF, 0, 0);
        }
    }

    private void card(Paper p, Channel channel, float x, float y, boolean focus, long now) {
        glass(p, x, y, 136, 110, 15, focus, 0x14FFFFFF);
        Tile.draw(p, channel.name(), x + 7, y + 7, 122, 54, 20);
        boolean high = Tile.high(channel.name());
        if (high) high(p, x + 105, y + 70);
        Programme on = Programme.now(guide(channel), now);
        p.text(on == null ? channel.name() : on.title(), x + 9, y + 81, 13, 500, on == null ? SOFT : WHITE, high ? 92 : 118);
        if (on != null) bar(p, x + 9, y + 93, 118, on.progress(now));
    }

    private void row(Paper p, Channel channel, float y, boolean focus, long now) {
        glass(p, 40, y, 880, 50, 14, focus, 0x12FFFFFF);
        number(p, channel, 84, y + 31, 17);
        Tile.draw(p, channel.name(), 98, y + 7, 80, 36, 13);
        if (Tile.high(channel.name())) high(p, 184, y + 19);
        List<Programme> guide = guide(channel);
        Programme on = Programme.now(guide, now), next = Programme.next(guide, now);
        if (on == null) {
            p.text(channel.name(), 222, y + 31, 15, 500, WHITE, 370);
            p.text(words.noProgramme(), 612, y + 30, 12.5f, 500, 0x80FFFFFF, 290);
            return;
        }
        p.text(on.title(), 222, y + 25, 15, 500, WHITE, 370);
        bar(p, 222, y + 34, 370, on.progress(now));
        p.text(span(on), 612, y + 30, 12.5f, 500, SOFT, 0);
        if (next != null) p.text(String.format(words.next(), next.title()), 712, y + 30, 12.5f, 500, SOFT, 194);
    }

    private void list(Paper p, long now) {
        List<Channel> list = sideRows();
        p.box(20, 20, 380, 500, 24, PANEL, EDGE, 1);
        boolean radio = playing.kind() == Channel.Kind.RADIO;
        p.text(radio ? words.radios() : sideAll ? words.allChannels() : words.favourites(), 42, 50, 15, 600, WHITE, 0);
        if (!radio && !favourites.isEmpty()) {
            String other = "‹ ›  " + (sideAll ? words.sideFavourites() : words.sideAll());
            p.text(other, 378 - p.width(other, 12, 500), 50, 12, 500, 0x99FFFFFF, 0);
        }
        int first = Math.max(0, Math.min(side - SIDE_ROWS / 2, list.size() - SIDE_ROWS));
        for (int i = first; i < Math.min(list.size(), first + SIDE_ROWS); i++) {
            float y = 66 + 63 * (i - first);
            Channel channel = list.get(i);
            if (i == side) glass(p, 32, y, 356, 57, 14, true, 0);
            number(p, channel, 72, y + 34, 15);
            Tile.draw(p, channel.name(), 84, y + 10, 72, 37, 12);
            Programme on = Programme.now(guide(channel), now);
            p.text(on == null ? channel.name() : on.title(), 170, y + (on == null ? 34 : 28), 14, 500, WHITE, 204);
            if (on != null) bar(p, 170, y + 38, 204, on.progress(now));
        }
    }

    private void info(Paper p, long now) {
        p.box(30, 412, 900, 102, 24, PANEL, EDGE, 1);
        Tile.draw(p, playing.name(), 52, 434, 104, 58, 20);
        List<Programme> guide = guide(playing);
        Programme on = Programme.now(guide, now), next = Programme.next(guide, now);
        p.text(on == null ? playing.name() : on.title(), 176, 449, 25, 600, WHITE, 560);
        if (on != null) {
            p.text(at(on.start()), 176, 473, 12.5f, 500, SOFT, 0);
            bar(p, 220, 467, 460, on.progress(now));
            p.text(at(on.end()), 692, 473, 12.5f, 500, SOFT, 0);
        }
        String below = !note.isEmpty() ? note : next != null ? String.format(words.next(), at(next.start()) + " " + next.title())
                : on == null ? words.noProgramme() : "";
        p.text(playing.number() + "  " + playing.name() + (below.isEmpty() ? "" : "  ·  " + below), 176, 496, 12.5f, 500, SOFT, 560);
        pill(p, "OK  " + words.channels(), 436);
        pill(p, "›  " + words.tracks(), 468);
    }

    private static void pill(Paper p, String text, float y) {
        float w = p.width(text, 12.5f, 500) + 26;
        p.box(908 - w, y, w, 27, 13.5f, 0x1FFFFFFF, 0, 0);
        p.text(text, 921 - w, y + 18, 12.5f, 500, WHITE, 0);
    }

    private void guide(Paper p, long now) {
        if (tv.isEmpty()) return;
        List<Programme> focused = guide(tv.get(row));
        Programme cell = Programme.cell(focused, Math.max(time, now));
        boolean known = !cell.title().isEmpty();
        p.text(known ? cell.title() : words.noProgramme(), 40, 98, 25, 600, WHITE, 880);
        String detail = tv.get(row).name() + (known ? "  ·  " + span(cell) : "");
        if (known && cell.start() <= now) detail += "  ·  " + String.format(words.running(), (now - cell.start()) / MINUTE);
        p.text(detail, 40, 121, 12.5f, 500, SOFT, 880);
        p.clip(0, 132, 924, 408);
        for (int i = 0; i < 5; i++) p.text(at(from + i * HALF), GUIDE_LEFT + i * 30 * MINUTE_WIDE, 152, 12.5f, 500, SOFT, 0);
        int first = Math.max(0, Math.min(row - GUIDE_ROWS / 2, tv.size() - GUIDE_ROWS));
        long until = from + 150 * MINUTE;
        for (int i = first; i < Math.min(tv.size(), first + GUIDE_ROWS); i++) {
            float y = 164 + GUIDE_ROW * (i - first);
            Channel channel = tv.get(i);
            Tile.draw(p, channel.name(), 40, y, 84, 42, 14);
            List<Programme> guide = guide(channel);
            for (long t = from; t < until; ) {
                Programme c = Programme.cell(guide, t);
                float x = GUIDE_LEFT + wide(Math.max(from, c.start()) - from), end = GUIDE_LEFT + wide(Math.min(until, c.end()) - from);
                boolean focus = area == Area.ROWS && i == row && c.start() <= time && time < c.end();
                boolean empty = c.title().isEmpty();
                glass(p, x, y, Math.max(3, end - x - 6), 42, 11, focus, empty ? 0x08FFFFFF : c.start() <= now && now < c.end() ? 0x24FFFFFF : 0x10FFFFFF);
                if (end - x > 40) p.text(empty ? words.noProgramme() : c.title(), x + 13, y + 26, 14, 500, empty ? 0x66FFFFFF : WHITE, Math.min(end, 920) - x - 30);
                t = c.end();
            }
        }
        if (now >= from && now < until) p.box(GUIDE_LEFT + wide(now - from), 158, 2, GUIDE_ROW * GUIDE_ROWS, 1, ACCENT, 0, 0);
        p.unclip();
    }

    private static float wide(long millis) {
        return millis * MINUTE_WIDE / MINUTE;
    }

    private static void glass(Paper p, float x, float y, float w, float h, float round, boolean focus, int fill) {
        if (focus) p.box(x, y, w, h, round, 0x38FFFFFF, WHITE, 2);
        else p.box(x, y, w, h, round, fill, 0x14FFFFFF, 1);
    }

    private static void bar(Paper p, float x, float y, float w, int percent) {
        p.box(x, y, w, 4, 2, 0x30FFFFFF, 0, 0);
        if (percent > 0) p.box(x, y, Math.max(4, w * percent / 100), 4, 2, ACCENT, 0, 0);
    }

    private static void high(Paper p, float x, float y) {
        p.box(x, y, 22, 13, 4, 0xB30A1322, 0x59FFFFFF, 1);
        p.text("HD", x + 11 - p.width("HD", 8.5f, 800) / 2, y + 9.6f, 8.5f, 800, WHITE, 0);
    }

    private static void number(Paper p, Channel channel, float right, float base, float size) {
        p.text(channel.number(), right - p.width(channel.number(), size, 500), base, size, 500, SOFT, 0);
    }

    private String at(long time) {
        return clock.format(Instant.ofEpochMilli(time));
    }

    private String span(Programme p) {
        return at(p.start()) + "–" + at(p.end());
    }
}
