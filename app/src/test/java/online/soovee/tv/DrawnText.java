package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.function.Consumer;

/** What a screen writes, and that it draws nothing impossible. */
final class DrawnText implements Paper {
    private final StringBuilder written = new StringBuilder("|");
    private float top, bottom = 540;
    private int clips;

    static String of(Consumer<Paper> screen) {
        DrawnText paper = new DrawnText();
        screen.accept(paper);
        assertEquals(0, paper.clips);
        return paper.written.toString();
    }

    @Override public void text(String text, float x, float base, float size, int weight, int color, float max) {
        if (base <= bottom && base - size * .7f >= top) written.append(text).append('|');
    }

    @Override public void box(float x, float y, float w, float h, float r, int fill, int edge, float t) { assertTrue(w > 0 && h > 0); }
    @Override public void shade(float x, float y, float w, float h, float r, int color) { }
    @Override public float width(String text, float size, int weight) { return text.length() * size * .6f; }
    @Override public float logo(String name) { return 0; }
    @Override public void picture(String name, float x, float y, float w, float h) { }

    @Override public void clip(float x, float y, float w, float h) {
        clips++;
        top = y;
        bottom = y + h;
    }

    @Override public void unclip() {
        clips--;
        top = 0;
        bottom = 540;
    }
}
