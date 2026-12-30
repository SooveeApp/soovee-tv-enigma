package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The stations somebody adds from the internet, beside those of the tuner or the receiver. */
public class OnlineListTest {
    private static final OnlineList LIST = new OnlineList("a1", false, "Mine", "http://example.com/tv.m3u", null);

    private static Playlist.Station station(String name, String url, String group, boolean radio) {
        return new Playlist.Station(name, url, group, "", "", radio, Map.of());
    }

    @Test
    public void addressesAsTheyAreTyped() {
        assertEquals("http://example.com/tv.m3u", OnlineList.address(" example.com/tv.m3u "));
        assertEquals("https://example.com/a?b=c", OnlineList.address("https://example.com/a?b=c"));
        assertEquals("", OnlineList.address("  "));
        assertEquals("", OnlineList.address("ftp://example.com/x"));
        assertEquals("", OnlineList.address("http://"));
    }

    @Test
    public void theNameNeverGivesAwayAPassword() {
        for (String address : new String[]{"http://user:secret@example.com:8080/list.m3u?password=secret", "http://example.com/list.m3u?username=me&password=secret#secret"})
            assertEquals("example.com · list.m3u", OnlineList.name(address));
        assertEquals("example.com", OnlineList.name("https://example.com"));
    }

    @Test
    public void listsSurviveARestart() {
        List<OnlineList> lists = List.of(LIST, new OnlineList("b2", true, "Guide", "http://example.com/g.xml.gz", null), LIST.with(Set.of("News")));
        assertEquals(lists, OnlineList.read(OnlineList.save(lists)));
        assertEquals(List.of(), OnlineList.read("half a li"));
        assertEquals(List.of(), OnlineList.read(null));
    }

    @Test
    public void aNewAddressOfAStationIsTheSameStation() {
        List<Playlist.Station> before = List.of(station("One", "http://a/1?token=1", "News", false), station("One", "http://a/2", "News", false), station("One HD", "http://a/3", "", false));
        List<Playlist.Station> after = List.of(station("One", "http://a/1?token=2", "News", false), station("One", "http://a/2", "News", false), station("One HD", "http://a/3", "", false));
        assertEquals(List.of("iptv:a1:one", "iptv:a1:one-2"), new ArrayList<>(LIST.keyed(before).keySet()).subList(0, 2));
        assertEquals(3, LIST.keyed(before).size());
        assertEquals(LIST.keyed(before).keySet(), LIST.keyed(after).keySet());
        // What is hidden does not change the keys of the rest.
        assertTrue(LIST.keyed(before).keySet().containsAll(LIST.with(Set.of("")).keyed(before).keySet()));
        assertEquals(1, LIST.with(Set.of("")).keyed(before).size());
        assertEquals(Map.of("News", 2, "", 1), OnlineList.groups(before));
    }

    @Test
    public void theyAreChannelsLikeAnyOther() {
        List<Channel> all = OnlineList.channels(LIST.keyed(List.of(station("Any TV", "http://a/1", "", false), station("Any Radio", "http://a/2", "", true))));
        assertEquals(Channel.Kind.TV, all.get(0).kind());
        assertEquals(Channel.Kind.RADIO, all.get(1).kind());
        assertTrue(all.get(0).online());
        assertEquals("iptv:a1:anytv", all.get(0).key());
        assertEquals("IPTV", NetworkCatalogue.muxName(all.get(0)));
        // The station's page belongs to the broadcast.
        assertNull(Hbbtv.address(new Channel(0, "iptv:a1:nova", "", "Nova", "TYPE_OTHER", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0, 0, false), null));
        assertEquals(List.of(), Hbbtv.online(all.get(0)));
    }

    /** The scans of the Czech multiplexes 23 and 24 have two such numbers. */
    @Test
    public void oneServiceNumberOnTwoMultiplexesIsTwoStations() {
        List<Channel> all = Stations.all("Nova", "20D", "F207", "Other", "20D", "404");
        assertEquals(2, all.stream().map(Channel::key).distinct().count());
        // What an older version wrote down leads to the first of them.
        assertEquals(List.of(all.get(0).key(), "8395:9"), NetworkCatalogue.followed(List.of("8395:525", "8395:9"), Map.of(), all));
    }

    @Test
    public void theTunersMultiplexesAreKnownToo() {
        Channel nova = new Channel(5, "tuner", "3", "Nova", "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0x20CB, 513, true, 0xF207);
        assertEquals("MUX 23", NetworkCatalogue.muxName(nova));
        Channel online = OnlineList.channels(LIST.keyed(List.of(station("Any TV", "http://a/1", "", false)))).get(0);
        Channel ct = new Channel(6, "tuner", "9", "ČT2 HD", "TYPE_DVB_T2", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0x20CB, 258, true, 0x2111);
        assertEquals(List.of(ct, nova, online), NetworkCatalogue.ordered(List.of(online, nova, ct), NetworkCatalogue.Order.MULTIPLEX, null));
    }
}
