package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

import java.io.File;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class HbbtvTest {
    private static Channel channel(String name, String service) {
        return new Channel(1, "tuner", "1", name, "TYPE_DVB_T2", service, true, true, 8395, 257, false);
    }

    private static String page(String name) {
        return Hbbtv.page(channel(name, "SERVICE_TYPE_AUDIO_VIDEO"));
    }

    @Test
    public void onlyChannelsWithAKnownPageOpenOne() {
        for (String ct : new String[]{"ČT1", "ČT1 HD", "ČT2 HD", "ČT24", "ČT sport HD", "ČT :D/ČT art", "CT 1"}) assertNotNull(ct, page(ct));
        for (String station : new String[]{"Nova", "Nova Cinema", "Nova HD", "Prima", "Prima +1", "CNN Prima News", "Óčko Star", "TV Barrandov", "Kino Barrandov", "Barrandov Krimi"})
            assertTrue(station, page(station).startsWith("http://dispatcher.hybridtv.cra.cz/"));
        for (String other : new String[]{"CTV", "Novac", "TV Noe", "JOJ Family", "Seznam.cz TV"}) assertNull(other, page(other));
        assertNull(Hbbtv.page(channel("Óčko", "SERVICE_TYPE_AUDIO")));
        assertNull(Hbbtv.page(channel("ČT1", "SERVICE_TYPE_AUDIO")));
    }

    @Test
    public void onlyNovaAndPrimaPlayLiveOnline() {
        for (String nova : new String[]{"Nova HD", "Nova Krimi"}) assertEquals(nova, 2, Hbbtv.online(channel(nova, "SERVICE_TYPE_AUDIO_VIDEO")).size());
        for (String prima : new String[]{"Prima", "Prima COOL", "CNN Prima News"}) assertEquals(prima, 1, Hbbtv.online(channel(prima, "SERVICE_TYPE_AUDIO_VIDEO")).size());
        for (String other : new String[]{"ČT1", "Óčko", "TV Barrandov", "JOJ Family"}) assertTrue(other, Hbbtv.online(channel(other, "SERVICE_TYPE_AUDIO_VIDEO")).isEmpty());
        assertTrue(Hbbtv.online(channel("Nova", "SERVICE_TYPE_AUDIO")).isEmpty());
        // Closing such a page leads back to the channel's own.
        for (Hbbtv.Online one : Hbbtv.online(channel("Nova", "SERVICE_TYPE_AUDIO_VIDEO"))) assertFalse(Hbbtv.home(one.url(), page("Nova")));
    }

    /** The crossing sends each station to a page of its own; closing that one is not a return from an archive. */
    @Test
    public void aRadioOpensOnlyWhatItBroadcasts() {
        Channel radio = channel("CRo RADIO WAVE", "SERVICE_TYPE_AUDIO");
        String page = "http://dispatcher.hybridtv.cra.cz/tv/5a0d6627e3a3ab1cf9267922/";
        assertEquals(page, Hbbtv.address(radio, page));
        assertNull(Hbbtv.address(radio, null));
        assertNull(Hbbtv.address(radio, "dvb://current.ait/1.1"));
    }

    @Test
    public void aPageWithOnlyItsRedButtonWaits() {
        assertTrue(Hbbtv.waiting(0));
        assertTrue(Hbbtv.waiting(Hbbtv.RED));
        assertFalse(Hbbtv.waiting(Hbbtv.RED | Hbbtv.NAVIGATION));
    }

    @Test
    public void theStationsOwnPageIsHome() {
        String nova = page("Nova"), ct = page("ČT1");
        assertTrue(Hbbtv.home("http://dispatcher.hybridtv.cra.cz/tv/5f27e7e2e3a3ab22dc0b3c96/index.html", nova));
        assertFalse(Hbbtv.home("http://dispatcher.hybridtv.cra.cz/apps/archiv/prima-plus/index.html", nova));
        assertTrue(Hbbtv.home(ct + "?x", ct));
        assertFalse(Hbbtv.home(nova, ct));
        assertFalse(Hbbtv.home(null, ct));
        // Nova asks for red and blue (9), Prima for red and yellow (5).
        assertTrue(Hbbtv.wants(9, 406) && !Hbbtv.wants(9, 405) && Hbbtv.wants(5, 405) && !Hbbtv.wants(5, 406));
    }

    /** As received from the air in December 2026. */
    @Test
    public void theCrossingGetsTheNumbersItKnows() {
        Object[][] told = {{"Nova", 525, 513}, {"Nova Cinema HD", 524, 514}, {"Prima", 786, 773}, {"Prima Krimi", 789, 788}, {"Prima Cool", 787, 773},
                {"CNN Prima News", 795, 795}, {"Óčko", 1028, 1025}, {"TV Barrandov", 2060, 2049}, {"ČT1 HD", 257, 257}, {"A11", 600, 600}};
        for (Object[] one : told) assertEquals((String) one[0], (int) one[2],
                Hbbtv.service(new Channel(1, "tuner", "1", (String) one[0], "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 8395, (int) one[1], false)));
    }

    @Test
    public void thePageGetsTheNameAsBroadcast() {
        assertEquals("CT1 HD", Hbbtv.plain("ČT1 HD"));
        assertEquals("CT SPORT", Hbbtv.plain("ČT sport"));
    }

    @Test
    public void onlyInternetAddressesOpen() {
        // Encrypted, ČT's films do not play: their servers refuse it.
        assertTrue(page("ČT1").startsWith("http://"));
        assertEquals("https://example.cz/", Hbbtv.address("https://example.cz/"));
        assertEquals("http://example.cz/", Hbbtv.address("http://example.cz/"));
        for (String bad : new String[]{null, "", "file:///data/x", "intent://x", "javascript:alert(1)", "content://x", "dvb://current.ait/"})
            assertNull(bad, Hbbtv.address(bad));
        assertTrue(Hbbtv.broadcast("dvb://current.ait/"));
        assertFalse(Hbbtv.broadcast("http://dvb/"));
    }

    @Test
    public void theTelevisionsObjectsComeBeforeThePagesScripts() {
        String page = Hbbtv.inject("<html><HEAD lang=\"cs\"><script src=\"app.js\"></script></HEAD><header></header></html>");
        assertTrue(page.indexOf("/__soovee/hbbtv.js") < page.indexOf("app.js"));
        assertEquals(1, page.split("__soovee", -1).length - 1);
        assertEquals("<header></header>", Hbbtv.inject("<header></header>"));
        assertEquals("application/xhtml+xml", Hbbtv.mime("application/vnd.hbbtv.xhtml+xml; charset=utf-8"));
        assertEquals("text/html", Hbbtv.mime("text/html; charset=UTF-8"));
        assertFalse(Hbbtv.page("application/json"));
    }

    /** ČT first asks only for the coloured keys (15) and, with its menu open, for everything (319). */
    @Test
    public void arrowsStayWithTheTelevisionUntilThePageOpens() {
        int red = Hbbtv.code(KeyEvent.KEYCODE_PROG_RED), up = Hbbtv.code(KeyEvent.KEYCODE_DPAD_UP), back = Hbbtv.code(KeyEvent.KEYCODE_BACK),
                one = Hbbtv.code(KeyEvent.KEYCODE_1);
        assertTrue(Hbbtv.wants(15, red));
        for (int code : new int[]{up, back, one}) {
            assertFalse(Hbbtv.wants(15, code));
            assertTrue(Hbbtv.wants(319, code));
        }
        for (int never : new int[]{KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER})
            assertEquals(-1, Hbbtv.code(never));
        assertFalse(Hbbtv.wants(319, -1));
    }

    /** These few are for things this television does not offer; they get null and the page goes on. */
    @Test
    public void everyQuestionOfThePageScriptsHasAnAnswer() throws Exception {
        String all = read("src/main/assets/hbbtv/hbbtv.js"), ours = read("../tools/hbbtv/soovee.js");
        Matcher asked = Pattern.compile("hbbtv\\.native\\.request\\(\\s*['\"]([A-Za-z]+\\.[A-Za-z0-9_]+)['\"]").matcher(all);
        TreeSet<String> missing = new TreeSet<>();
        int count = 0;
        while (asked.find()) {
            count++;
            if (!ours.contains("'" + asked.group(1) + "':")) missing.add(asked.group(1));
        }
        assertTrue("found " + count, count > 80);
        missing.removeIf(name -> name.matches("(MediaSynchroniser|MediaSwitcher|CSManager|Drm|Debug)\\..*"));
        assertEquals("[Broadcast.abortSearch, Broadcast.getPrivateAudioComponent, Broadcast.getPrivateVideoComponent, "
                + "Broadcast.overrideComponentSelection, Broadcast.removeStreamEventListener, Broadcast.restoreComponentSelection, "
                + "Broadcast.startSearch, Manager.getKeyIcon, OrbDebug.publishTestReport, ParentalControl.requestApproval, "
                + "SoftKeyboard.show]", missing.toString());
    }

    @Test
    public void theJoinedFileHoldsOurLatestAnswers() throws Exception {
        String ours = read("../tools/hbbtv/soovee.js").trim();
        for (String file : new String[]{"hbbtv.js", "player.js"}) assertTrue(file, read("src/main/assets/hbbtv/" + file).contains(ours));
        // The live streams' part has to be there before the player starts, and once.
        String player = read("src/main/assets/hbbtv/player.js"), live = read("../tools/hbbtv/live.js");
        assertTrue(player.contains(live) && player.indexOf(live) == player.lastIndexOf(live));
        assertTrue(player.indexOf(live) < player.indexOf("\nhbbtv.native.initialise();"));
        assertTrue(read("src/main/assets/hbbtv/LICENSE-MPEGTS.txt").contains("Apache License"));
        assertTrue(read("src/main/assets/hbbtv/LICENSE-ORB.txt").contains("Apache License"));
    }

    @Test
    public void onlyLiveStreamsFromOutsideAreRepacked() throws Exception {
        byte[] stream = new byte[189], film = new byte[189];
        stream[0] = stream[188] = film[0] = 0x47;
        assertTrue(Hbbtv.transportStream(stream));
        assertFalse(Hbbtv.transportStream(film) || Hbbtv.transportStream(new byte[]{0x47}));
        for (String home : new String[]{"127.0.0.1", "192.168.1.20", "10.0.0.1", "172.16.0.1", "169.254.1.1", "0.0.0.0", "100.64.0.1", "224.0.0.1", "::1", "fe80::1", "fd00::1", "::ffff:192.168.1.20"})
            assertFalse(home, Hbbtv.outside(InetAddress.getByName(home)));
        for (String out : new String[]{"185.48.120.249", "8.8.8.8", "100.128.0.1", "2a00:1450::1"}) assertTrue(out, Hbbtv.outside(InetAddress.getByName(out)));
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }
}
