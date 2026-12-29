package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TvTest {
    private static Channel channel(String number, String name) {
        return new Channel(1, "tuner", number, name, "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0, 0, false);
    }

    @Test
    public void channelsGoByTheNumberOnTheRemote() {
        List<Channel> list = new ArrayList<>(Arrays.asList(channel("10", "Ten"), channel("", "None"), channel("2", "Two"),
                channel("7.2", "B"), channel("7-1", "A"), channel(null, "Also none"), channel("x", "Odd")));
        list.sort(Channel.BY_NUMBER);
        List<String> names = new ArrayList<>();
        for (Channel c : list) names.add(c.name());
        assertEquals(Arrays.asList("Two", "A", "B", "Ten", "Also none", "None", "Odd"), names);
    }

    @Test
    public void steppingGoesRound() {
        assertEquals(0, Channel.step(4, 1, 5));
        assertEquals(4, Channel.step(0, -1, 5));
        assertEquals(-1, Channel.step(0, 1, 0));
    }

    @Test
    public void nowAndNextComeFromTheGuide() {
        Programme news = new Programme("News", 100, 200), film = new Programme("Film", 200, 400), late = new Programme("Late", 400, 500);
        List<Programme> guide = Arrays.asList(late, film, news);
        assertEquals(news, Programme.now(guide, 199));
        assertEquals(film, Programme.now(guide, 200));
        assertEquals(film, Programme.next(guide, 150));
        assertNull(Programme.now(guide, 500));
        assertNull(Programme.next(guide, 450));
        assertEquals(50, news.progress(150));
        assertEquals(100, news.progress(900));
        assertEquals(0, new Programme("Broken", 5, 5).progress(5));
    }

    @Test
    public void theRemotesKeys() {
        assertEquals(Keys.Key.NEXT, Keys.of(KeyEvent.KEYCODE_CHANNEL_UP));
        assertEquals(Keys.Key.OK, Keys.of(KeyEvent.KEYCODE_DPAD_CENTER));
        assertNull(Keys.of(KeyEvent.KEYCODE_VOLUME_UP));
        assertNull(Keys.of(KeyEvent.KEYCODE_HOME));
        assertEquals(7, Keys.digit(KeyEvent.KEYCODE_7));
        assertEquals(-1, Keys.digit(KeyEvent.KEYCODE_DPAD_UP));
        assertTrue(Keys.session(KeyEvent.KEYCODE_PROG_RED) && Keys.session(KeyEvent.KEYCODE_TV_TELETEXT));
        assertFalse(Keys.session(KeyEvent.KEYCODE_BACK));
    }

    @Test
    public void theReportCountsKindsAndNamesTheProgramme() {
        String text = Report.channels(Arrays.asList(channel("1", "A"), channel("2", "B")));
        assertTrue(text, text.startsWith("channels: 2\n  2x tuner TYPE_DVB_T2"));
        assertEquals("1 | 1 | A | guide 1 | now News 50% | next -",
                Report.line(channel("1", "A"), Collections.singletonList(new Programme("News", 100, 200)), 150));
    }

    private static Channel service(String name, String type) {
        return new Channel(1, "tuner", "1", name, "TYPE_DVB_T2", type, true, true, 0, 0, false);
    }

    @Test
    public void radiosAreKeptApartFromTelevision() {
        Channel tv = service("TV", "SERVICE_TYPE_AUDIO_VIDEO"), radio = service("Radio", "SERVICE_TYPE_AUDIO"),
                odd = service("Unknown", ""), data = service("Data", "SERVICE_TYPE_OTHER");
        List<Channel> all = Arrays.asList(tv, radio, odd, data);
        assertEquals(Arrays.asList(tv, odd), Channel.of(all, Channel.Kind.TV));
        assertEquals(Collections.singletonList(radio), Channel.of(all, Channel.Kind.RADIO));
        assertEquals(Channel.Kind.RADIO, Channel.turn(all, Channel.Kind.TV, 1));
        assertEquals(Channel.Kind.OTHER, Channel.turn(all, Channel.Kind.TV, -1));
        // Kinds without channels are skipped.
        assertEquals(Channel.Kind.TV, Channel.turn(Arrays.asList(tv, data), Channel.Kind.OTHER, 1));
        assertEquals(Channel.Kind.TV, Channel.turn(Collections.singletonList(tv), Channel.Kind.TV, 1));
        assertEquals(Channel.Kind.TV, Channel.turn(Collections.emptyList(), Channel.Kind.TV, 1));
    }

    @Test
    public void coverageTellsWhatTheTvFillsIn() {
        Coverage facts = new Coverage();
        for (String genre : new String[]{"", "NEWS", "SPORTS"}) {
            facts.row();
            facts.value("genre", genre);
            facts.value("logo", null);
        }
        assertEquals("programme: 3 rows\n  genre: 2, e.g. NEWS\n  empty: logo\n", facts.text("programme"));
    }

    @Test
    public void namesReadAsPeopleKnowThem() {
        String[][] names = {{"CT 2 HD T2", "ČT2 HD"}, {"CT 24 HD T2", "ČT24 HD"}, {"CT sport HD T2", "ČT sport HD"},
                {"CT :D/art HD T2", "ČT :D/art HD"}, {"CT 1 JZC HD T2", "ČT1 JZC HD"}, {"CT 1 HD T2", "ČT1 HD"}, {"CT 2 T2", "ČT2"}, {"NOVA", "Nova"},
                {"Nova Cinema", "Nova Cinema"}, {"KINO BARRANDOV", "Kino Barrandov"}, {"SPEKTRUM HOME", "Spektrum Home"},
                {"Tv NOE", "TV Noe"}, {"A11", "A11"}, {"JOJ Family", "JOJ Family"}, {"Seznam.cz TV", "Seznam.cz TV"},
                {"CRo RADIOZURNAL", "ČRo Radiožurnál"}, {"CRo RZ SPORT T2", "ČRo Radiožurnál Sport"}, {"Ocko STAR", "Óčko Star"},
                {"Cesky Impuls", "Český Impuls"}, {"UKRAJINSKE RADIO", "Ukrajinské rádio"}, {"CRo RADIO WAVE T2", "ČRo Radio Wave"}, {"HD", "HD"}, {"", ""}};
        for (String[] name : names) assertEquals(name[1], Names.clean(name[0]));
    }

    private static Channel numbered(long id, String number, String name) {
        return new Channel(id, "tuner", number, name, "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0, 0, false);
    }

    @Test
    public void ct1IsThereOnce() {
        List<Channel> all = Arrays.asList(numbered(1, "1", "CT 1 PHA HD T2"), numbered(2, "2", "CT 2 HD T2"),
                numbered(3, "61", "CT 1 SM HD T2"), numbered(4, "63", "CT 1 JZC HD T2"), numbered(5, "70", "NOVA"));
        List<Channel> tidy = Names.tidy(all);
        assertEquals(Arrays.asList(numbered(1, "1", "ČT1 HD"), numbered(2, "2", "ČT2 HD"), numbered(5, "70", "Nova")), tidy);
        // Without Prague the next region in the list, and an unknown region is better than no ČT1.
        assertEquals(4, Names.tidy(all.subList(2, 5)).get(0).id());
        assertEquals(9, Names.tidy(Collections.singletonList(numbered(9, "1", "CT 1 XX HD"))).get(0).id());
        assertEquals(Collections.emptyList(), Names.tidy(Collections.emptyList()));
    }

    @Test
    public void hdIsMarkedAlsoWhenOnlyTheTvKnows() {
        Channel nova = new Channel(1, "tuner", "3", "NOVA", "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 1, 7, true);
        assertEquals("Nova HD", Names.tidy(Collections.singletonList(nova)).get(0).name());
        assertEquals("ČT1", Names.tidy(Collections.singletonList(numbered(1, "1", "CT 1 T2"))).get(0).name());
    }

    private static Channel scanned(long id, String number, String name, int service) {
        return new Channel(id, "tuner", number, name, "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 8395, service, false);
    }

    @Test
    public void aNewScanKeepsTheGuideAndANewChannelFallsIn() {
        List<Channel> before = Names.tidy(Arrays.asList(scanned(10, "3", "NOVA", 513), scanned(11, "4", "Prima", 773)));
        GuideMemory memory = new GuideMemory();
        assertTrue(memory.learn(before.get(0).key(), Collections.singletonList(new Programme("News", 100, 200)), 150));
        // Other ids, Nova renamed and moved, one channel nobody has heard of, Prima gone.
        List<Channel> after = Names.tidy(Arrays.asList(scanned(90, "2", "ZCELA NOVY KANAL T2", 999), scanned(91, "8", "NOVA HD", 513)));
        assertEquals("Zcela Novy Kanal", after.get(0).name());
        assertEquals("News", memory.of(after.get(1).key()).get(0).title());
        assertEquals(1, Channel.find(after, before.get(0).key()));
        assertEquals(-1, Channel.find(after, before.get(1).key()));
        assertEquals(0, Channel.step(-1, -1, 2));
    }

    @Test
    public void onlyMarkedChannelsUnlessTheTvMarksNone() {
        Channel hidden = new Channel(1, "tuner", "1", "A", "", "", false, true, 0, 0, false), shown = channel("2", "B");
        assertEquals(Collections.singletonList(shown), Channel.offered(Arrays.asList(hidden, shown)));
        assertEquals(Collections.singletonList(hidden), Channel.offered(Collections.singletonList(hidden)));
    }

    @Test
    public void theGuideIsRememberedAndCorrected() {
        List<Programme> old = Arrays.asList(new Programme("Over", 0, 100), new Programme("Film", 200, 400), new Programme("Late", 400, 500));
        List<Programme> fresh = Arrays.asList(new Programme("Match", 200, 450), new Programme("", 500, 600));
        // The changed evening replaces both programmes it covers, a nameless one replaces nothing.
        assertEquals(Collections.singletonList(new Programme("Match", 200, 450)), GuideMemory.merge(old, fresh, 150));
        // Nothing read now (another multiplex): what is known stays, only the ended goes.
        assertEquals(old.subList(1, 3), GuideMemory.merge(old, Collections.emptyList(), 150));
        GuideMemory memory = new GuideMemory();
        memory.learn("1:2", old, 50);
        assertFalse(memory.learn("1:2", old, 50));
    }

    @Test
    public void theGuideSurvivesARestartAndADamagedFile() {
        GuideMemory memory = new GuideMemory();
        memory.learn("1:2", Collections.singletonList(new Programme("Příběh\to\nvlku", 100, 200)), 0);
        List<String> lines = new ArrayList<>(memory.lines());
        lines.addAll(Arrays.asList("", "1:2\tx\ty\tbad", "half a li"));
        assertEquals(Collections.singletonList(new Programme("Příběh o vlku", 100, 200)), GuideMemory.from(lines, 0).of("1:2"));
        assertTrue(GuideMemory.from(lines, 300).of("1:2").isEmpty());
    }

    @Test
    public void eventsKeepOnlyTheLatest() {
        for (int i = 0; i <= Events.KEPT; i++) Events.keep("line" + i + ";");
        assertFalse(Events.text().contains("line0;"));
        assertTrue(Events.text().endsWith("line" + Events.KEPT + ";"));
    }

    /** This separate build offers only its own launcher entry, with no background component. */
    @Test
    public void theTvGetsOneIconAndNothingElse() throws Exception {
        String manifest = read("AndroidManifest.xml");
        assertEquals(2, manifest.split("android.intent.category.", -1).length - 1);
        assertTrue(manifest.contains("android.intent.category.LEANBACK_LAUNCHER"));
        assertTrue(manifest.contains("android:banner="));
        // Never the TV's home, nor the app that channels open in.
        assertFalse(manifest.contains("category.HOME"));
        assertFalse(manifest.contains("<service"));
        assertFalse(manifest.contains("BOOT_COMPLETED"));
        assertEquals(1, manifest.split("android:exported=\"true\"", -1).length - 1);
        assertFalse(manifest.contains("<receiver"));
        assertTrue(manifest.contains(".EnigmaActivity"));
        assertTrue(manifest.contains(".TvActivity\" android:exported=\"false\""));
    }

    /** Nobody may look into the pages of a released app. */
    @Test
    public void onlyDebugBuildsOpenThePagesToTools() throws Exception {
        String code = read("java/online/soovee/tv/TvActivity.java");
        for (String line : code.split("\n"))
            if (line.contains("setWebContentsDebuggingEnabled")) assertTrue(line, line.contains("BuildConfig.DEBUG &&"));
        assertTrue(code.contains("setWebContentsDebuggingEnabled"));
    }

    /** The report runs while somebody watches: it must have no way to the picture. */
    @Test
    public void theReportNeverTouchesTheTuner() throws Exception {
        for (String name : new String[]{"ReportReceiver", "Report", "Catalog", "Coverage", "Names", "GuideMemory", "GuideFile", "WebGuide", "Events"}) {
            String code = read("java/online/soovee/tv/" + name + ".java");
            for (String touch : new String[]{"TvView", ".tune(", "startActivity", "acquireTvInputHardware"})
                assertFalse(name + " " + touch, code.contains(touch));
        }
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File("src/main/" + path).toPath()), StandardCharsets.UTF_8);
    }
}
