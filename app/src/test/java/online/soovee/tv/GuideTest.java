package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The public guide, the names of sounds and the logos. */
public class GuideTest {
    private static final long MINUTE = 60_000, NOW = WebGuide.time("20261228090000 +0100");

    private static String show(String channel, String start, String stop, String title) {
        return "<programme channel=\"" + channel + "\" start=\"" + start + " +0100\" stop=\"" + stop + " +0100\"><title lang=\"cs\">" + title
                + "</title><title>Other</title><desc>Text</desc></programme>";
    }

    private static GuideMemory read(String body, String... wanted) throws IOException {
        return WebGuide.read(new ByteArrayInputStream(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>" + body).getBytes(StandardCharsets.UTF_8)), Set.of(wanted), NOW);
    }

    @Test
    public void thePublicGuideKeepsOurChannelsOnly() throws IOException {
        GuideMemory guide = read(show("Nova.cz", "20261228080000", "20261228100000", "Zprávy &amp; počasí") + show("Nova.cz", "20261228050000", "20261228060000", "Over")
                + show("Nova.cz", "20270105050000", "20270105060000", "Far") + show("Nova.cz", "odd", "20261228110000", "Odd")
                + show("Nova.TV.cz", "20261228080000", "20261228100000", "Slovak") + show("ČT.:D.cz", "20261228080000", "20261228200000", "Pohádka")
                + show("ČT.art.cz", "20261228200000", "20261228220000", "Koncert") + "</tv>", "nova", "ctdart");
        assertEquals(Set.of("nova", "ctdart"), guide.all().keySet());
        assertEquals(List.of(new Programme("Zprávy & počasí", NOW - 60 * MINUTE, NOW + 60 * MINUTE)), guide.of("nova"));
        assertEquals("Koncert", guide.of("ctdart").get(1).title());
    }

    @Test
    public void halfAFileIsNoGuide() {
        try {
            read(show("Nova.cz", "20261228080000", "20261228100000", "News"), "nova");
            fail();
        } catch (IOException expected) {
            // The old guide stays.
        }
    }

    @Test
    public void namesOfTheBroadcastAndOfTheGuideMeet() {
        String[][] pairs = {{"ČT1 HD", "ČT1.cz"}, {"ČT :D/art HD", "ČT.:D.cz"}, {"ČT sport HD", "ČT.sport.cz"}, {"TV Noe", "Noe.cz"}, {"Prima love", "Prima.LOVE.cz"},
                {"TV Barrandov", "Barrandov.cz"}, {"Kino Barrandov", "Barrandov.Kino.cz"}, {"Barrandov Krimi", "Barrandov.Krimi.cz"},
                {"Seznam.cz TV", "Seznam.cz.TV.cz"}, {"Retro Music TV", "Retro.Music.cz"}, {"Óčko Star", "Óčko.Star.cz"}, {"Rádio Impuls", "Impuls.cz"},
                {"ČRo Radiožurnál Sport", "Radiožurnál.Sport.cz"}, {"ČRo Rádio Junior", "ČRo.Rádio.Junior.cz"}};
        for (String[] pair : pairs) assertEquals(pair[0], Names.slug(pair[0]), WebGuide.channel(pair[1]));
    }

    @Test
    public void theBroadcastWinsAndTheGuideFillsTheGaps() {
        List<Programme> aired = List.of(new Programme("Film", 102, 200));
        List<Programme> web = List.of(new Programme("News", 50, 100), new Programme("Film web", 100, 198), new Programme("Late", 198, 300));
        assertEquals(Arrays.asList(new Programme("News", 50, 100), new Programme("Film", 102, 200), new Programme("Late", 200, 300)), GuideMemory.fill(aired, web));
        assertEquals(web, GuideMemory.fill(List.of(), web));
        assertEquals(aired, GuideMemory.fill(aired, List.of()));
    }

    @Test
    public void onceADayAndNotAgainAtOnceAfterAFailure() {
        long hour = 60 * MINUTE;
        assertTrue(WebGuide.due(0, 0, NOW));
        assertFalse(WebGuide.due(0, NOW - 10 * MINUTE, NOW));
        assertFalse(WebGuide.due(NOW - 10 * hour, NOW - 10 * hour, NOW));
        assertTrue(WebGuide.due(NOW - 21 * hour, NOW - 21 * hour, NOW));
        assertTrue(WebGuide.due(NOW + 900 * hour, NOW + 900 * hour, NOW));
    }

    private static Tracks.Track sound(String language, int channels, boolean described, String description) {
        return new Tracks.Track(language, channels, described, false, false, description);
    }

    @Test
    public void soundsSayWhatTheyAre() {
        Tracks.Words words = new Tracks.Words("Zvuk %1$d", "Původní znění", "Více jazyků", "popis pro nevidomé", "pro neslyšící");
        Locale czech = Locale.forLanguageTag("cs");
        assertEquals(Arrays.asList("Čeština", "Čeština 5.1", "Čeština, popis pro nevidomé", "Původní znění", "Angličtina", "Zvuk 6", "Více jazyků"),
                Tracks.names(Arrays.asList(sound("cze", 2, false, "x"), sound("ces", 6, false, ""), sound("cs", 2, true, ""), sound("qaa", 2, false, ""),
                        sound("eng", 2, false, ""), sound("und", 0, false, ""), sound("mul", 2, false, "")), words, czech));
        // The same twice: the station's own words, or at least a number.
        assertEquals(Arrays.asList("Čeština, Komentář", "Čeština (2)", "Čeština (3)"),
                Tracks.names(Arrays.asList(sound("cze", 2, false, "Komentář"), sound("cze", 2, false, ""), sound("cze", 2, false, "")), words, czech));
        assertEquals(List.of("Čeština, pro neslyšící"), Tracks.names(List.of(new Tracks.Track("cze", 0, false, true, false, "")), words, czech));
    }

    private static Tracks.Track maker(String language, int channels, String kind, String coding) {
        return Tracks.of(language, channels, false, false, "", Map.of("key_AudioEditorialClass", kind, "key_AudioEncodeType", coding));
    }

    /** ČT1 as a television with a MediaTek chip tells it. */
    @Test
    public void theMakersOwnFactsCount() {
        Tracks.Words words = new Tracks.Words("Zvuk %1$d", "Původní znění", "Více jazyků", "popis pro nevidomé", "pro neslyšící");
        Locale czech = Locale.forLanguageTag("cs");
        assertEquals(Arrays.asList("Čeština", "Původní znění", "Čeština, Dolby", "Čeština, popis pro nevidomé"),
                Tracks.names(Arrays.asList(maker("cze", 4, "0", "7"), maker("qaa", 0, "0", "7"), maker("cze", 0, "0", "1"), maker("cze", 0, "2", "7")), words, czech));
        assertEquals(List.of("Čeština, pro neslyšící"), Tracks.names(List.of(Tracks.of("cze ", 0, false, false, "", Map.of("key_HearingImpaired", "true"))), words, czech));
    }

    /** With SOOVEE_GUIDE=the whole public file, unpacked: how much of ours it covers. */
    @Test
    public void theRealFile() throws IOException {
        String path = System.getenv("SOOVEE_GUIDE");
        org.junit.Assume.assumeTrue(path != null);
        String[] ours = {"ct1", "ct2", "ct24", "ctsport", "ctdart", "novacinema", "nova", "tvnoe", "tvbarrandov", "barrandovkrimi", "kinobarrandov", "seznamcztv", "a11",
                "spektrumhome", "warnertv", "hittv", "jojfamily", "csmystery", "primalove", "primazoom", "primamax", "prima", "primacool", "primakrimi", "prima1",
                "cnnprimanews", "primastar", "primashow", "retromusictv", "ocko", "ockostar", "croradiozurnal", "crodvojka", "crovltava", "croradiowave", "croddur",
                "croradiojunior", "croplus", "crojazz", "croradiozurnalsport", "cropohoda", "ukrajinskeradio", "radiodechovka", "ceskyimpuls", "radioimpuls", "rockzone1059"};
        long begun = System.nanoTime();
        GuideMemory guide = WebGuide.read(Files.newInputStream(new File(path).toPath()), Set.of(ours), NOW);
        System.out.println("read in " + (System.nanoTime() - begun) / 1_000_000 + " ms, lines " + guide.lines().size());
        for (String one : ours) {
            List<Programme> found = guide.of(one);
            System.out.println(one + " " + found.size() + (found.isEmpty() ? "" : " " + found.get(0).title() + ", hours " + (found.get(found.size() - 1).end() - NOW) / 3600_000));
        }
    }
}
