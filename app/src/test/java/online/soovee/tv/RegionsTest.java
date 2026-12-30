package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Stations with regional variants, whatever the country. */
public class RegionsTest {
    private static List<Channel> list(String... names) {
        List<Channel> all = new ArrayList<>();
        for (String name : names) all.add(Stations.one(all.size() + 1, name, Integer.toHexString(100 + all.size()), "3F3", "1", false));
        return all;
    }

    private static List<String> names(List<Channel> all, Regions regions) {
        return NetworkCatalogue.mainTV(all, regions).stream().map(Channel::name).toList();
    }

    @Test
    public void stationsOfOtherCountriesAreFoundByName() {
        String[][] known = {{"CT 1 JZC HD T2", "ČT1"}, {"CT 1 HD T2", "ČT1"}, {"WDR HD Köln", "WDR"}, {"WDR Aachen", "WDR"}, {"NDR FS HH HD", "NDR"},
                {"MDR S-Anhalt HD", "MDR"}, {"SWR BW HD", "SWR"}, {"rbb Brandenburg HD", "rbb"}, {"BR Fernsehen Süd HD", "BR Fernsehen"}, {"BR Nord HD", "BR Fernsehen"},
                {"ORF2 N HD", "ORF 2"}, {"BBC One Lon HD", "BBC One"}, {"BBC One N West", "BBC One"}, {"ITV1 London", "ITV1"}, {"TVP3 Kraków", "TVP3"}, {"FRANCE 3 Alsace", "France 3"}};
        for (String[] one : known) assertEquals(one[0], one[1], Names.station(Names.clean(one[0])));
        for (String other : new String[]{"ZDF HD", "ZDFneo HD", "ZDFinfo", "ČT2 HD", "ČT24", "Nova Cinema", "Prima +1", "ARD-alpha", "ITV2", "ITV1 +1", "BBC One +1", "TVP2 HD", "France 2", "Jednotka HD", "Dvojka", "SWRX"})
            assertNull(other, Names.station(Names.clean(other)));
    }

    @Test
    public void everyStationIsListedOnceAndEachHasItsOwnChoice() {
        List<Channel> all = list("ZDF HD", "WDR HD Köln", "NDR FS HH HD", "WDR HD Aachen", "ZDFneo HD", "NDR FS MV HD", "SWR BW HD");
        assertEquals(List.of("ZDF HD", "WDR HD Köln", "NDR FS HH HD", "ZDFneo HD", "SWR BW HD"), names(all, Regions.NONE));
        Regions regions = Regions.NONE;
        regions = regions.pick(regions.group(all, all.get(1).key()), all.get(3).key());
        regions = regions.pick(regions.group(all, all.get(2).key()), all.get(5).key());
        assertEquals(List.of("ZDF HD", "WDR HD Aachen", "NDR FS MV HD", "ZDFneo HD", "SWR BW HD"), names(all, regions));
        regions = regions.pick(regions.group(all, all.get(1).key()), null);
        assertEquals(List.of("ZDF HD", "WDR HD Köln", "NDR FS MV HD", "ZDFneo HD", "SWR BW HD"), names(all, regions));
        // The hidden ones have no number, and move with the one that is shown.
        assertEquals(List.of("1", "2", "", "", "4", "3", "5"), NetworkCatalogue.numberedViews(all, regions).stream().map(Channel::number).toList());
        List<Channel> moved = NetworkCatalogue.ordered(all, NetworkCatalogue.Order.CUSTOM, NetworkCatalogue.moveMain(all, regions, all.get(1).key(), 0));
        assertEquals(List.of("WDR HD Köln", "ZDF HD", "NDR FS MV HD", "ZDFneo HD", "SWR BW HD"), names(moved, regions));
        assertEquals("WDR HD Aachen", moved.get(1).name());
    }

    @Test
    public void allVariantsCanBeListedApart() {
        List<Channel> all = list("WDR HD Köln", "WDR HD Aachen");
        Regions regions = Regions.NONE.apart(Regions.NONE.groups(all).get(0), true);
        assertEquals(2, names(all, regions).size());
        assertEquals(1, names(all, regions.apart(regions.groups(all).get(0), false)).size());
    }

    @Test
    public void unknownStationsAreJoinedByHand() {
        List<Channel> all = list("Kanal West", "Film", "Kanal Ost", "WDR HD Köln", "WDR HD Aachen", "West drei Bonn");
        assertEquals(5, names(all, Regions.NONE).size());
        Regions regions = Regions.NONE.join(all, all.get(2), all.get(0)).join(all, all.get(5), all.get(3));
        assertEquals(List.of("Kanal West", "Film", "WDR HD Köln"), names(all, regions));
        assertEquals(3, regions.group(all, all.get(5).key()).variants().size());
        assertTrue(regions.group(all, all.get(0).key()).byHand());
        // Written down and read again it is the same.
        assertEquals(regions, Regions.of(regions.chosen(), regions.lines(), regions.apart()));
        regions = regions.split(regions.group(all, all.get(0).key())).split(regions.group(all, all.get(3).key()));
        assertEquals(names(all, Regions.NONE), names(all, regions));
    }

    @Test
    public void radiosAndSingleStationsHaveNoVariants() {
        assertEquals(List.of(), Regions.NONE.groups(list("WDR HD Köln", "ZDF HD")));
        assertEquals(List.of(), Regions.NONE.groups(List.of(Stations.one(1, "NDR 1", "1", "3F3", "1", true), Stations.one(2, "NDR 2", "2", "3F3", "1", true))));
    }
}
