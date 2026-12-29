package online.soovee.tv;

import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.ZoneId;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** The app's own screens drawn on the Mac: no TV and no emulator needed. See README. */
public class Preview implements Paper {
    private static Font font;
    private final Graphics2D g;
    private Shape before;

    private Preview(Graphics2D g) { this.g = g; }

    @Override public void box(float x, float y, float w, float h, float r, int fill, int edge, float t) {
        g.setPaint(new Color(fill, true));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, 2 * r, 2 * r));
        if (t <= 0) return;
        g.setPaint(new Color(edge, true));
        g.setStroke(new BasicStroke(t));
        g.draw(new RoundRectangle2D.Float(x + t / 2, y + t / 2, w - t, h - t, 2 * r - t, 2 * r - t));
    }

    @Override public void shade(float x, float y, float w, float h, float r, int color) {
        g.setPaint(new GradientPaint(x, y, new Color(color, true), x + w, y + h, new Color(color & 0xFFFFFF | 0x99000000, true)));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, 2 * r, 2 * r));
    }

    private Font pen(float size, int weight) {
        return font.deriveFont(Map.of(TextAttribute.SIZE, size, TextAttribute.WEIGHT, weight >= 600 ? 2f : 1f));
    }

    @Override public void text(String s, float x, float base, float size, int weight, int color, float max) {
        if (max > 0 && width(s, size, weight) > max) {
            while (!s.isEmpty() && width(s + "…", size, weight) > max) s = s.substring(0, s.length() - 1);
            s += "…";
        }
        g.setPaint(new Color(color, true));
        g.setFont(pen(size, weight));
        g.drawString(s, x, base);
    }

    @Override public float width(String s, float size, int weight) {
        return (float) pen(size, weight).getStringBounds(s, g.getFontRenderContext()).getWidth();
    }

    private static BufferedImage read(String name) {
        try { return ImageIO.read(new File("app/src/main/assets/logos/" + name + ".png")); } catch (java.io.IOException none) { return null; }
    }

    @Override public float logo(String name) {
        BufferedImage logo = read(name);
        return logo == null ? 0 : logo.getWidth() / (float) logo.getHeight();
    }

    @Override public void picture(String name, float x, float y, float w, float h) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        BufferedImage logo = read(name);
        java.awt.geom.AffineTransform place = java.awt.geom.AffineTransform.getTranslateInstance(x, y);
        place.scale(w / logo.getWidth(), h / logo.getHeight());
        g.drawImage(logo, place, null);
    }

    @Override public void clip(float x, float y, float w, float h) { before = g.getClip(); g.clip(new java.awt.geom.Rectangle2D.Float(x, y, w, h)); }

    @Override public void unclip() { g.setClip(before); }

    private static void shot(Stage stage, String file, boolean picture) throws Exception {
        BufferedImage image = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(2, 2);
        g.setPaint(picture ? new GradientPaint(0, 0, new Color(0x6FA3C9), 0, 540, new Color(0x2F4A3A))
                : new LinearGradientPaint(0, 0, 960, 540, new float[]{0, .5f, 1}, new Color[]{new Color(0x1B2A44), new Color(0x0D1626), new Color(0x1A1430)}));
        g.fillRect(0, 0, 960, 540);
        if (picture) scene(g, 0, 0, 960, 540);
        for (int i = 0; i < 60; i++) stage.move();
        stage.draw(new Preview(g), NOW);
        ImageIO.write(image, "png", new File(file));
    }

    /** A landscape in place of the broadcast. */
    private static void scene(Graphics2D g, float x, float y, float w, float h) {
        java.awt.Shape clip = g.getClip();
        java.awt.geom.AffineTransform before = g.getTransform();
        g.clip(new java.awt.geom.Rectangle2D.Float(x, y, w, h));
        g.translate(x, y);
        g.scale(w / 960, h / 540);
        g.setPaint(new LinearGradientPaint(0, 0, 0, 380, new float[]{0, .6f, 1}, new Color[]{new Color(0x2B4C7E), new Color(0xD9826B), new Color(0xF6C98A)}));
        g.fillRect(0, 0, 960, 540);
        g.setColor(new Color(0xFFE9BF));
        g.fillOval(560, 215, 92, 92);
        int[][] ridges = {{0x7A5C7D, 300, 70, 210}, {0x4B4569, 350, 60, 150}, {0x2C3350, 405, 45, 110}, {0x161D33, 465, 30, 75}};
        for (int[] ridge : ridges) {
            java.awt.geom.Path2D hill = new java.awt.geom.Path2D.Double();
            hill.moveTo(0, 540);
            for (int at = 0; at <= 960; at += 6)
                hill.lineTo(at, ridge[1] - ridge[2] * Math.sin(at / (double) ridge[3] + ridge[1]) - ridge[2] * .4 * Math.sin(at / (ridge[3] * .37) + ridge[2]));
            hill.lineTo(960, 540);
            g.setColor(new Color(ridge[0]));
            g.fill(hill);
        }
        g.setTransform(before);
        g.setClip(clip);
    }

    private static final long NOW = 1798443660000L;   // 28 Dec 2026, 8:41 in Prague

    private static Channel channel(int id, String number, String name, boolean radio) {
        return new Channel(id, "tuner", number, name, "TYPE_DVB_T2", radio ? "SERVICE_TYPE_AUDIO" : "SERVICE_TYPE_AUDIO_VIDEO", true, true, 1, id, false);
    }

    public static void main(String[] args) throws Exception {
        font = Font.createFont(Font.TRUETYPE_FONT, new File("app/src/main/res/font/manrope.ttf"));
        String[] sent = {"CT 1 HD T2", "CT 2 HD T2", "CT 24 HD T2", "CT sport HD T2", "CT :D/art HD T2", "Nova Cinema", "NOVA", "Tv NOE",
                "TV Barrandov", "BARRANDOV KRIMI", "KINO BARRANDOV", "Seznam.cz TV", "A11", "SPEKTRUM HOME", "Warner TV", "JOJ Family", "Test-1",
                "Prima", "Prima COOL", "CNN Prima News", "Ocko STAR", "Retro Music TV"};
        String[] radio = {"CRo RADIOZURNAL T2", "CRo DVOJKA T2", "CRo RADIO WAVE T2", "Cesky Impuls", "Rock Zone 105,9"};
        List<Channel> all = new ArrayList<>();
        for (int i = 0; i < sent.length; i++) all.add(channel(i + 1, "" + (i + 1), sent[i], false));
        for (int i = 0; i < radio.length; i++) all.add(channel(i + 101, "" + (i + 39), radio[i], true));
        all = Names.tidy(all);
        Map<String, List<Programme>> guides = new HashMap<>();
        String[][] shows = {{"Ranní zprávy", "Tajemství staré mapy", "Zprávy"}, {"Divoké řeky", "Koncert pod hvězdami", "Rozhovor"}, {"Zprávy", "Studio dnes", "Počasí"}, {"Lední hokej: finále", "Sportovní magazín", "Sestřihy"}, {"Kouzelný domek", "Pohádka o ztracené koruně", "Večerníček"}, {"Půlnoční vlak", "Poslední maják", "Filmové novinky"}, {"Kuchař na cestách", "Detektiv z přístavu", "Zprávy"}, {"Hudba v klášteře", "Poutní cesty", "Zamyšlení"}, {"Dům a zahrada", "Soudní síň", "Zprávy"}, {"Stopa v mlze", "Případ zmizelého obrazu", "Kriminální magazín"}, {"Kapitán a moře", "Léto na horách", "Zítřek začíná dnes"}, {"Výlety po hradech", "Retro kuchyně", "Cestopis"}, {"Hity dopoledne", "Klipy na přání", "Noční jízda"}, {"Proměny domů", "Opravdoví truhláři", "Dílna"}, {"Hvězdná hlídka", "Útěk z ostrova", "Rychlá kola"}, {"Rodinná sešlost", "Přátelé od vedle", "Veselé příhody"}, {"Doktorka z hor", "Vůně kávy", "Zprávy"}, {"Parta z garáže", "Vynálezci", "Smích na závěr"}, {"Zprávy naživo", "Ekonomika", "Svět dnes"}, {"Písničky pro radost", "Hudební žebříček", "Koncert"}, {"Zlaté desky", "Tanec v rytmu", "Vzpomínky"}, {"Odpolední magazín", "Zprávy", "Večerní host"}, {"Čtení na pokračování", "Rozhlasová hra", "Hudba"}, {"Nová hudba", "Host ve studiu", "Noční výběr"}, {"České písničky", "Na přání", "Večer s hudbou"}, {"Rockové odpoledne", "Kytary naplno", "Novinky"}};
        for (int i = 0; i < shows.length; i++) {
            long t = NOW - (17 + 9 * (i % 5)) * Stage.MINUTE;
            List<Programme> guide = new ArrayList<>();
            for (int j = 0; j < shows[i].length; j++) {
                long end = t + (35 + (i * 13 + j * 22) % 50) * Stage.MINUTE;
                guide.add(new Programme(shows[i][j], t, end));
                t = end;
            }
            guides.put(all.get(i).key(), guide);
        }
        Words words = new Words("Kanály", "Program", "Rádia", "Oblíbené kanály", "Všechny kanály", "Potom %1$s", "Program není k dispozici",
                "běží %1$d minut", "Zvuk a titulky", "Načítám kanály…", "všechny", "oblíbené");
        Stage stage = new Stage(words, ZoneId.of("Europe/Prague"));
        stage.guides(guides);
        stage.channels(all, null);
        String to = args[0] + "/";
        shot(stage, to + "1-kanaly.png", false);
        for (int i = 0; i < 9; i++) stage.key(Keys.Key.DOWN, NOW);
        shot(stage, to + "2-kanaly-dole.png", false);
        stage.play(all.get(0));
        shot(stage, to + "3-informace.png", true);
        stage.key(Keys.Key.OK, NOW);
        stage.key(Keys.Key.DOWN, NOW);
        shot(stage, to + "4-seznam.png", true);
        stage.key(Keys.Key.BACK, NOW);
        stage.key(Keys.Key.GUIDE, NOW);
        stage.stopped();
        stage.key(Keys.Key.DOWN, NOW);
        stage.key(Keys.Key.RIGHT, NOW);
        shot(stage, to + "5-program.png", false);
        stage.key(Keys.Key.BACK, NOW);
        stage.key(Keys.Key.RIGHT, NOW);
        stage.key(Keys.Key.DOWN, NOW);
        shot(stage, to + "6-radia.png", false);
    }
}
