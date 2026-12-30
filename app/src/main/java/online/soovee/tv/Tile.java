package online.soovee.tv;

import java.util.ArrayList;
import java.util.List;

/** A channel's sign: its logo from the app on white, or the name on its own colour. The broadcast carries no logos. */
final class Tile {
    private static final Object[][] KNOWN = {{"ČT1", 0xFF1F6FD6}, {"ČT24", 0xFF1C4FA8}, {"ČT2", 0xFFC9781F}, {"ČT sport", 0xFF1D8A5A},
            {"ČT :D", 0xFF2F9EC4}, {"Nova", 0xFF7A3FC4}, {"CNN", 0xFF9E1B1B}, {"Prima", 0xFFC23A3A}, {"Barrandov", 0xFFB0701C},
            {"Kino Barrandov", 0xFFB0701C}, {"TV Barrandov", 0xFFB0701C}, {"Óčko", 0xFFB8327E}, {"JOJ", 0xFFD0542A}, {"ČRo", 0xFF2A5FA8}};
    private static final int[] OTHERS = {0xFF3F6E8C, 0xFF6A5AA8, 0xFF3C7F6B, 0xFF8C5A3F, 0xFF7A4468, 0xFF4B6480};

    private Tile() { }

    static int color(String name) {
        for (Object[] known : KNOWN) if (name.startsWith((String) known[0])) return (int) known[1];
        return OTHERS[Math.floorMod(name.hashCode(), OTHERS.length)];
    }

    static boolean high(String name) {
        return name.endsWith(" HD");
    }

    /** One line, or two of about the same length for a long name. */
    static List<String> lines(String name) {
        String plain = high(name) ? name.substring(0, name.length() - 3) : name;
        // The colour says whose it is; without the prefix the rest can be read.
        if (plain.startsWith("ČRo ")) plain = plain.substring(4);
        List<String> lines = new ArrayList<>();
        int best = -1;
        for (int i = plain.indexOf(' '); i > 0; i = plain.indexOf(' ', i + 1)) {
            if (best < 0 || Math.abs(plain.length() - 2 * i) < Math.abs(plain.length() - 2 * best)) best = i;
        }
        if (plain.length() <= 8 || best < 0) lines.add(plain);
        else {
            lines.add(plain.substring(0, best));
            lines.add(plain.substring(best + 1));
        }
        return lines;
    }

    static void draw(Paper paper, String name, float x, float y, float w, float h, float size) {
        draw(paper,name,Names.slug(name),x,y,w,h,size);
    }

    static void draw(Paper paper,String name,String logo,float x,float y,float w,float h,float size) {
        float wide = paper.logo(logo);
        if (wide > 0) {
            paper.box(x, y, w, h, 9, paper.ground(logo), 0, 0);
            float tall = Math.min(h * .74f, w * .84f / wide);
            paper.picture(logo, x + (w - tall * wide) / 2, y + (h - tall) / 2, tall * wide, tall);
            return;
        }
        paper.shade(x, y, w, h, 9, color(name));
        List<String> lines = lines(name);
        float fit = lines.size() > 1 ? Math.min(size, h * .36f) : size;
        for (String line : lines) fit = Math.min(fit, fit * (w - 8) / Math.max(1, paper.width(line, fit, 800)));
        float step = fit * 1.12f, base = y + h / 2 + fit * .36f - step * (lines.size() - 1) / 2;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            paper.text(line, x + (w - paper.width(line, fit, 800)) / 2, base + i * step, fit, 800, 0xFFFFFFFF, 0);
        }
    }
}
