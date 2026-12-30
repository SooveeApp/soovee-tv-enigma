package online.soovee.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class LogoPackTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static LogoPack.Logo logo(String name) {
        return LogoPack.known().get(NetworkLogos.slug(name));
    }

    /** The names as the multiplexes send them. */
    @Test
    public void theChannelsFindTheirLogo() {
        for (String name : new String[]{"CT 1 JZC HD T2", "CT 2 HD T2", "CT :D/art HD T2", "Nova HD", "Nova Krimi", "Prima +1", "Prima COOL", "Prima sport", "CNN Prima News",
                "KINO BARRANDOV", "TV BARRANDOV", "BARRANDOV KRIMI", "Ocko STAR", "TV NOE", "Seznam.cz TV", "Slager muzika", "A11", "Hit TV", "CRo RADIOZURNAL T2", "CRo D-DUR T2",
                "CRo RADIO JUNIOR T2", "CRo JAZZ T2", "Radio Proglas"}) assertTrue(name + " " + NetworkLogos.slug(name), logo(name) != null);
        // Another country's station of the same name, and those nobody has drawn yet.
        for (String name : new String[]{"ABC TV", "Radio Impuls", "CRo POHODA T2"}) assertEquals(name, null, logo(name));
    }

    /** One look: only logos with white letters lie on a dark tile. */
    @Test
    public void theTilesAreWhite() {
        for (String name : new String[]{"CT 1 JZC HD T2", "Nova HD", "Prima", "TV NOE", "Tv BARRANDOV", "CRo D-DUR T2", "CRo RADIO WAVE T2"}) assertEquals(name, LogoPack.WHITE, logo(name).ground());
        assertTrue((logo("Oneplay Sport 1").ground() & 0xFF) < 0x60);
    }

    @Test
    public void allComeFromTheTwoCollections() {
        for (LogoPack.Logo logo : LogoPack.known().values()) assertTrue(logo.url(),
                logo.url().matches("https://raw\\.githubusercontent\\.com/(tv-logo/tv-logos/main/countries/czech-republic/[a-z0-9-]+\\.png|picons/picons/master/build-source/logos/[a-z0-9_.]+\\.(svg|png))"));
    }

    @Test
    public void aTileTakesTheGroundOfItsLogo() {
        List<Integer> grounds = new ArrayList<>();
        Paper paper = (Paper) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Paper.class}, (self, method, given) -> {
            if (method.getName().equals("logo")) return 2f;
            if (method.getName().equals("ground")) return 0xFF1E293E;
            if (method.getName().equals("box")) grounds.add((Integer) given[5]);
            return null;
        });
        Tile.draw(paper, "Nova Krimi", 0, 0, 66, 36, 12);
        assertEquals(List.of(0xFF1E293E), grounds);
    }

    @Test
    public void aLogoIsKeptAndAskedForAgainMuchLater() throws Exception {
        File into = new File(folder.getRoot(), "logo-pack"), file = LogoPack.file(into, "nova");
        long now = System.currentTimeMillis(), day = 24 * 3600 * 1000L;
        assertTrue(LogoPack.due(file, now));
        LogoPack.save(into, "nova", new byte[]{1, 2, 3});
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(file.toPath()));
        assertEquals(1, into.list().length);
        assertFalse(LogoPack.due(file, now + 89 * day));
        assertTrue(LogoPack.due(file, now + 91 * day));
    }

    @Test
    public void somethingHugeIsNoLogo() throws Exception {
        assertEquals(LogoPack.LIMIT, LogoPack.limited(new ByteArrayInputStream(new byte[LogoPack.LIMIT])).length);
        assertThrows(IOException.class, () -> LogoPack.limited(new ByteArrayInputStream(new byte[LogoPack.LIMIT + 1])));
    }

    private static DrawnLogo read(String inside) throws IOException {
        return DrawnLogo.read(("<svg viewBox=\"10 0 100 50\" xmlns=\"http://www.w3.org/2000/svg\">" + inside + "</svg>").getBytes(StandardCharsets.UTF_8));
    }

    private static String drawn(DrawnLogo logo) {
        StringBuilder all = new StringBuilder();
        for (DrawnLogo.Shape shape : logo.shapes) {
            all.append(String.format("#%08X%s", shape.color(), shape.evenOdd() ? "e" : ""));
            shape.draw(new DrawnLogo.Pen() {
                private void add(String what, float... n) { all.append(' ').append(what); for (float one : n) all.append(' ').append(Math.round(one * 10) / 10f); }
                @Override public void move(float x, float y) { add("M", x, y); }
                @Override public void line(float x, float y) { add("L", x, y); }
                @Override public void curve(float x1, float y1, float x2, float y2, float x, float y) { add("C", x1, y1, x2, y2, x, y); }
                @Override public void close() { add("Z"); }
            });
        }
        return all.toString();
    }

    @Test
    public void aDrawnLogoLandsWhereItBelongs() throws Exception {
        DrawnLogo logo = read("<g transform=\"translate(10,5) scale(2)\" fill=\"#fd0\"><path d=\"m1 1h2v-.5l1.5.5zm5 0 1 1\" fill=\"\"/><path fill=\"none\" d=\"M0 0\"/></g>");
        assertEquals(100, logo.width, 0);
        assertEquals("#FFFFDD00 M 2.0 7.0 L 6.0 7.0 L 6.0 6.0 L 9.0 7.0 Z M 12.0 7.0 L 14.0 9.0", drawn(logo));
        assertEquals("#FF000000e M 0.0 0.0 C 1.0 0.0 2.0 1.0 2.0 2.0 C 2.0 3.0 3.0 4.0 4.0 4.0",
                drawn(read("<path fill-rule=\"evenodd\" d=\"M10 0c1 0 2 1 2 2s1 2 2 2\"/>")));
    }

    @Test
    public void theSimplerCurveIsDrawnToo() throws Exception {
        assertEquals("#FF000000 M 0.0 0.0 C 2.0 2.0 4.0 2.0 6.0 0.0", drawn(read("<path d=\"M10 0q3 3 6 0\"/>")));
    }

    @Test
    public void arcsAndSimpleShapesAreDrawn() throws Exception {
        // A quarter of a circle, once with its flags written together.
        String quarter = "#FF000000 M 0.0 0.0 C 0.0 5.5 4.5 10.0 10.0 10.0";
        assertEquals(quarter, drawn(read("<path d=\"M10 0A10 10 0 0 0 20 10\"/>")));
        assertEquals(quarter, drawn(read("<path d=\"M10 0a10 10 0 0010 10\"/>")));
        assertEquals("#FF000000 M 1.0 2.0 L 4.0 2.0 L 4.0 6.0 L 1.0 6.0 Z", drawn(read("<rect x=\"11\" y=\"2\" width=\"3\" height=\"4\"/>")));
        assertEquals("#FF000000 M 0.0 0.0 L 5.0 0.0 L 5.0 5.0 Z", drawn(read("<polygon points=\"10,0 15,0 15,5\"/>")));
    }

    @Test
    public void coloursComeFromTheSheetAndFromGradients() throws Exception {
        assertEquals("#FFF7E10D M 0.0 0.0 L 1.0 0.0", drawn(read("<style>.st0{fill:#F7E10D;}</style><path class=\"st0\" d=\"M10 0h1\"/>")));
        // The rule of the group counts for what is in it.
        assertTrue(read("<g fill-rule=\"evenodd\"><path d=\"M10 0h1\"/></g>").shapes.get(0).evenOdd());
        DrawnLogo.Shape shape = read("<defs><linearGradient id=\"a\"><stop offset=\"0\" stop-color=\"#f00\"/><stop offset=\"50%\" stop-color=\"#00f\"/></linearGradient>"
                + "<linearGradient id=\"b\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" xlink:href=\"#a\" x1=\"1\" x2=\"5\" gradientUnits=\"userSpaceOnUse\" gradientTransform=\"scale(2)\"/>"
                + "<clipPath id=\"c\"><path d=\"M10 0h5v5z\"/></clipPath></defs><g clip-path=\"url(#c)\"><path fill=\"url(#b)\" d=\"M10 0h1\"/></g>").shapes.get(0);
        assertArrayEquals(new int[]{0xFFFF0000, 0xFF0000FF}, shape.gradient().colors());
        assertArrayEquals(new float[]{0, .5f}, shape.gradient().stops(), 0);
        assertArrayEquals(new float[]{1, 0, 5, 0}, shape.gradient().from(), 0);
        assertArrayEquals(new float[]{2, 0, 0, 2, -10, 0}, shape.gradient().by(), 0);
        assertEquals("M10 0h5v5z", shape.within().get(0).path());
    }

    @Test
    public void aPictureWithoutAViewBoxHasItsSize() throws Exception {
        assertEquals(60, DrawnLogo.read("<svg width=\"60\" height=\"25.5\" xmlns=\"http://www.w3.org/2000/svg\"><path d=\"M0 0h1\"/></svg>".getBytes(StandardCharsets.UTF_8)).width, 0);
    }

    /** Half a logo would be worse than none. */
    @Test
    public void whatCannotBeDrawnIsRefused() {
        for (String bad : new String[]{"", "<path d=\"M0 0A1 1 0 2 0 1 1\"/>", "<circle r=\"1\"/>", "<rect rx=\"1\" width=\"1\" height=\"1\"/>", "<g clip-path=\"url(#a)\"><path d=\"M0 0h1\"/></g>", "<path d=\"M0 0h1\" fill=\"url(#a)\"/>", "<path d=\"M0 0h1\" stroke=\"red\"/>",
                "<path transform=\"rotate(3)\" d=\"M0 0h1\"/>", "<path d=\"M0 0h1\""}) assertThrows(bad, IOException.class, () -> read(bad));
    }
}
