package online.soovee.tv;

import java.util.List;

/** A choice at the right side of the screen, in the same look as the list of channels. The same file in both apps. */
final class Menu {
    /** Beside a row: one of several, or a switch. */
    enum Mark { NONE, CHOSEN, OTHER, ON, OFF }

    /** @param section written over the first row of it, empty for none */
    record Row(String section, String title, String detail, Mark mark, Runnable run) { }

    private static final int WHITE = 0xFFFFFFFF, SKY = 0xFF72D6EC, SUB = 0xFFADC0CD, LINE = 0x60536572;
    private static final float X = 604.5f, WIDE = 327.5f, TOP = 108, BOTTOM = 474, ROW = 46, HEAD = 27;

    private final String title, sub, keys;
    private final List<Row> rows;
    private int at;
    private boolean pressed, closed;

    Menu(String title, String sub, String keys, List<Row> rows) {
        this.title = title;
        this.sub = sub;
        this.keys = keys;
        this.rows = rows;
        for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).mark() == Mark.CHOSEN) at = i;
        // A switch or something to open comes before what is chosen under it.
        if (!rows.isEmpty() && rows.get(0).mark() != Mark.CHOSEN && rows.get(0).mark() != Mark.OTHER) at = 0;
    }

    /** What was chosen, or null. OK counts when let go, and only if it was pressed here: holding it may have opened this. */
    Row key(Keys.Key key, boolean down, int repeat) {
        if (key == Keys.Key.OK) {
            if (down && repeat == 0) pressed = true;
            if (down || !pressed || rows.isEmpty()) return null;
            closed = true;
            return rows.get(at);
        }
        if (!down || key == null) return null;
        switch (key) {
            case UP: at = repeat > 0 ? Math.max(0, at - 1) : Math.floorMod(at - 1, Math.max(1, rows.size())); break;
            case DOWN: at = repeat > 0 ? Math.min(Math.max(0, rows.size() - 1), at + 1) : Math.floorMod(at + 1, Math.max(1, rows.size())); break;
            case NEXT: at = Math.max(0, at - 6); break;
            case PREVIOUS: at = Math.max(0, Math.min(rows.size() - 1, at + 6)); break;
            case BACK: case LEFT: case TRACKS: case MENU: closed = repeat == 0; break;
            default: break;
        }
        return null;
    }

    boolean closed() {
        return closed;
    }

    private boolean headed(int i) {
        String section = rows.get(i).section();
        return !section.isEmpty() && (i == 0 || !section.equals(rows.get(i - 1).section()));
    }

    void draw(Paper p) {
        p.box(X, 29, WIDE, 482, 12, 0xF20B111B, 0x38A8C0D4, .7f);
        p.text(title, X + 20, 66, 19, 800, WHITE, WIDE - 40);
        p.text(sub, X + 20, 86, 10.5f, 600, SUB, WIDE - 40);
        p.box(X + 20, 100, WIDE - 40, .5f, 0, LINE, 0, 0);
        float tall = 0, focus = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (headed(i)) tall += HEAD;
            if (i == at) focus = tall;
            tall += ROW;
        }
        float seen = BOTTOM - TOP, off = Math.max(0, Math.min(tall - seen, focus - seen / 2 + ROW / 2));
        p.clip(X, TOP, WIDE, seen);
        float y = TOP - off;
        for (int i = 0; i < rows.size(); i++) {
            if (headed(i)) {
                if (y + HEAD > TOP && y < BOTTOM) p.text(rows.get(i).section(), X + 20, y + 19, 9.5f, 800, SKY, WIDE - 40);
                y += HEAD;
            }
            if (y + ROW > TOP && y < BOTTOM) row(p, rows.get(i), y, i == at);
            y += ROW;
        }
        p.unclip();
        if (tall > seen) {
            float bar = seen * seen / tall;
            p.box(X + WIDE - 7, TOP + (seen - bar) * off / (tall - seen), 3, bar, 1.5f, 0x80FFFFFF, 0, 0);
        }
        p.box(X + 20, BOTTOM, WIDE - 40, .5f, 0, LINE, 0, 0);
        p.text(keys, X + 20, 496, 10, 650, SUB, WIDE - 40);
    }

    private static void row(Paper p, Row row, float y, boolean focus) {
        if (focus) {
            p.box(X, y, WIDE, ROW, 0, 0xD91B3444, 0x5C77D6E8, 1);
            p.box(X, y, 2.5f, ROW, 0, SKY, 0, 0);
        }
        float wide = WIDE - (row.mark() == Mark.NONE ? 40 : 82);
        boolean one = row.detail().isEmpty();
        p.text(row.title(), X + 20, y + (one ? 28 : 21), 13, 750, WHITE, wide);
        if (!one) p.text(row.detail(), X + 20, y + 36, 10, 600, focus ? 0xFFD4DFE8 : SUB, wide);
        mark(p, row.mark(), X + WIDE - 20, y + ROW / 2);
    }

    /** Ending at the right, in the middle of the height given. */
    static void mark(Paper p, Mark mark, float right, float middle) {
        if (mark == Mark.CHOSEN || mark == Mark.OTHER) {
            p.box(right - 15, middle - 7.5f, 15, 15, 7.5f, 0, mark == Mark.CHOSEN ? SKY : 0x80AEBAC3, 1.5f);
            if (mark == Mark.CHOSEN) p.box(right - 11.5f, middle - 4, 8, 8, 4, SKY, 0, 0);
        } else if (mark != Mark.NONE) {
            boolean on = mark == Mark.ON;
            p.box(right - 28, middle - 8, 28, 16, 8, on ? SKY : 0x40AEBAC3, on ? SKY : 0x80AEBAC3, 1);
            p.box(on ? right - 14 : right - 26, middle - 6, 12, 12, 6, on ? 0xFF0B111B : 0xFFD4DFE8, 0, 0);
        }
    }
}
