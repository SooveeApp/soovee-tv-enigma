package online.soovee.tv;

import static org.junit.Assert.*;
import org.junit.Test;
import org.json.JSONObject;
import java.util.List;
import java.util.Map;

/** What only the receiver has: its groups of channels and its guide, and the stations it knows nothing about. */
public class ReceiverGroupsTest {
    @Test public void epgTextKeepsCzechLettersAndSpaces()throws Exception{
        assertEquals("Čarovný kamínek",ReceiverClient.cleanEpg("  \u0086Čarovný\u0087\u008akamínek  "));
        assertEquals("Příběh z Čech",ReceiverClient.cleanEpg("Příběh\u00a0z\nČech"));
        var epg=ReceiverClient.programmes(new JSONObject().put("events",new org.json.JSONArray().put(new JSONObject().put("title","Čarovný kamínek").put("begin_timestamp",1000).put("duration_sec",5))));
        assertEquals("Čarovný kamínek",epg.get(0).title());
    }
    @Test public void currentScanBouquetPreferredWithoutRemovingOthers(){
        var old=new ReceiverClient.Service("DVB-T2 (TV)","old");var current=new ReceiverClient.Service("Aktualni DVB-T2 (TV)","new");var radios=new ReceiverClient.Service("Aktualni DVB-T2 (Radia)","radio");var groups=List.of(old,current,radios);
        assertEquals(current,ReceiverGroups.currentGroup(groups,false));assertEquals(radios,ReceiverGroups.currentGroup(groups,true));assertNull(ReceiverGroups.currentGroup(List.of(old),false));
        for(String name:new String[]{"Aktuální DVB-T2 (TV)","Doma aktualni DVB-T2 (TV)"}){var own=new ReceiverClient.Service(name,"own");assertEquals(own,ReceiverGroups.currentGroup(List.of(old,own),false));}
       assertEquals(3,groups.size());
    }
    @Test public void oneGroupOrMoreCanBeChosen(){
        java.util.function.Function<String,ReceiverClient.Service> g=name->new ReceiverClient.Service(name,"ref "+name);
        var iptv=g.apply("IPTV");var old=g.apply("TV DVB-T2 (TV)");var radios=g.apply("RADIA DVB-T2 (TV)");var now=g.apply("Aktuální DVB-T2 (TV)");
        var all=List.of(iptv,old,radios,now);
        assertEquals(List.of(radios,now),ReceiverGroups.suggested(all));assertEquals(List.of(old,radios),ReceiverGroups.suggested(List.of(iptv,old,radios)));
        assertEquals(List.of(iptv),ReceiverGroups.suggested(List.of(iptv)));assertEquals(List.of(),ReceiverGroups.suggested(List.of()));
        // In the order of the receiver, without a group that is gone.
        assertEquals(List.of(old,now),ReceiverGroups.picked(all,List.of(now.ref(),"gone",old.ref())));
        // What cannot be played is not offered, unless it is on already.
        assertEquals(List.of(old,radios,now),ReceiverGroups.offered(all,List.of(iptv.ref()),List.of(now.ref())));
        assertEquals(all,ReceiverGroups.offered(all,List.of(iptv.ref()),List.of(iptv.ref())));
        assertEquals("IPTV",ReceiverGroups.groupsName(List.of(iptv),4));assertEquals("2 skupiny",ReceiverGroups.groupsName(List.of(old,now),4));
        assertEquals("Všechny skupiny",ReceiverGroups.groupsName(all,4));assertEquals("5 skupin",ReceiverGroups.groupsName(List.of(iptv,iptv,iptv,iptv,iptv),9));
    }

    @Test
    public void theReceiverIsNeverAskedAboutThem() {
        Channel channel = OnlineList.channels(new OnlineList("a1", false, "Mine", "http://example.com/tv.m3u", null).keyed(List.of(new Playlist.Station("Any Radio", "http://a/2", "", "", "", true, Map.of())))).get(0);
        ReceiverClient.Service service = ReceiverClient.Service.online(channel);
        assertTrue(service.online() && service.radio());
        assertEquals(channel.key(), NetworkChannels.key(service));
        assertEquals(channel.key(), NetworkChannels.ref(channel));
        ReceiverClient.Service own = new ReceiverClient.Service("Nova", "1:0:1F:1:F207:20CB:EEEE0000:0:0:0:");
        assertFalse(own.online());
        assertEquals("enigma:" + own.ref(), NetworkChannels.key(own));
    }
}
