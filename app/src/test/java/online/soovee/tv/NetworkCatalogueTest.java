package online.soovee.tv;

import static org.junit.Assert.*;
import org.junit.Test;
import org.json.JSONObject;
import java.util.List;
import java.time.ZoneOffset;

public class NetworkCatalogueTest {
    private static Channel c(String name,String sid,String tsid,String onid){return Stations.one(1,name,sid,tsid,onid,false);}
    @Test public void stableMuxGroupingAndRegion(){
        Channel a=c("ČT1 JZC HD","112","2111","20CB"),b=c("ČT1 JM HD","113","2111","20CB"),d=c("Nova","114","F207","20CB"),e=c("Other","114","F207","20CA");
        var mux=NetworkCatalogue.multiplexes(List.of(d,e,a,b));assertEquals(3,mux.size());assertEquals(2,mux.get(0).stations().size());assertNotEquals(a.key(),b.key());assertTrue(mux.get(0).label().startsWith("MUX 21"));assertTrue(mux.get(1).label().startsWith("MUX 23"));assertFalse(mux.get(2).label().contains("MUX 23"));
    }
    @Test public void customOrderKeepsNewStationsAndFullRefs(){
        Channel a=c("A","112","2111","20CB"),b=c("A","113","2111","20CB"),d=c("D","114","F207","20CB");
        var order=NetworkCatalogue.move(List.of(a,b,d),b.key(),0);assertEquals(List.of(b,a,d),NetworkCatalogue.ordered(List.of(a,b,d),NetworkCatalogue.Order.CUSTOM,order));
        assertEquals(List.of(b,a,d),NetworkCatalogue.ordered(List.of(a,b,d),NetworkCatalogue.Order.CUSTOM,List.of(b.key(),"missing",b.key())));
    }
    @Test public void muxSelectionAndFilterNeverLosesIdentity(){
        Channel a=c("A","112","2111","20CB"),b=c("B","113","2111","20CB"),d=c("D","114","F207","20CB");
        NetworkStage stage=new NetworkStage(new Words("Channels","Guide","Radios","Fav","All","Next %s","Unknown","on %d","Tracks","Loading","all","fav"),ZoneOffset.UTC);
        stage.channels(List.of(a,b,d),List.of());stage.key(Keys.Key.UP,1);stage.key(Keys.Key.RIGHT,1);stage.key(Keys.Key.RIGHT,1);stage.key(Keys.Key.OK,1);
        assertEquals(NetworkStage.View.MULTIPLEXES,stage.view());assertEquals("",stage.muxId());
        stage.key(Keys.Key.DOWN,1);stage.key(Keys.Key.OK,1);assertEquals(NetworkCatalogue.mux(d),stage.muxId());
        assertEquals(d.key(),stage.key(Keys.Key.OK,1).channel().key());stage.key(Keys.Key.BACK,1);assertEquals("",stage.muxId());
    }
    @Test public void regionDefaultReplacementAndOriginalRefsRetained(){
        Channel a=c("ČT1 JM HD","112","2111","20CB"),b=c("ČT1 JZČ HD","113","2111","20CB"),d=c("Nova","114","F207","20CB");
        var all=List.of(a,b,d);var main=NetworkCatalogue.mainTV(all,Regions.NONE);assertEquals(2,main.size());assertEquals(b.key(),main.get(0).key());
        assertEquals(a.key(),NetworkCatalogue.mainTV(all,Regions.of(List.of(a.key()),List.of(),List.of())).get(0).key());assertEquals(2,Regions.NONE.groups(all).get(0).variants().size());assertEquals(2,NetworkCatalogue.multiplexes(all).get(0).stations().size());
        var changed=NetworkCatalogue.ordered(all,NetworkCatalogue.Order.CUSTOM,NetworkCatalogue.moveMain(all,Regions.NONE,b.key(),1));
        assertEquals(d.key(),NetworkCatalogue.mainTV(changed,Regions.NONE).get(0).key());assertEquals(3,changed.size());
    }
    @Test public void actualMediaFactsOnly()throws Exception{
        assertTrue(PlaybackFacts.describe("video/hevc",1920,1080,50,0,null,true).contains("1920×1080"));assertTrue(PlaybackFacts.describe("video/hevc",1920,1080,-1,0,null,true).contains("fps neznámé"));assertFalse(PlaybackFacts.describe("video/avc",-1,-1,-1,0,null,true).contains("4K"));
        assertEquals("AAC · 2 k. · ces",PlaybackFacts.describe("audio/mp4a-latm",0,0,-1,2,"ces",false));
        assertEquals("SNR 73 % · 36.0 dB · BER 0",PlaybackFacts.signal(new JSONObject("{\"snr\":73,\"snr_db\":\"36.0\",\"ber\":0}")));assertEquals("Signál neověřen",PlaybackFacts.signal(new JSONObject()));
    }
    @Test public void canonicalNumbersAcrossAllViewsAndRegionalSwap(){
        Channel a=c("ČT1 JM HD","112","2111","20CB").as("8","ČT1 JM HD"),
            b=c("ČT1 JZČ HD","113","2111","20CB").as("9","ČT1 JZČ HD"),
            d=c("ČT2 HD","114","2111","20CB").as("11","ČT2 HD"),
            e=c("Prima sport","115","0404","20CB").as("45","Prima sport"),
            radio=new Channel(100,"enigma:1:0:2:120:2111:20CB:EEEE0000:0:0:0:","57","Radio","NETWORK_DVB","SERVICE_TYPE_AUDIO",true,true,8395,288,false);
        var all=List.of(a,b,d,e,radio);var views=NetworkCatalogue.numberedViews(all,Regions.NONE);
        assertEquals(List.of("","1","2","3","57"),views.stream().map(Channel::number).toList());
        assertEquals(all.stream().map(Channel::key).toList(),views.stream().map(Channel::key).toList());
        assertEquals(List.of("","1","2","57"),NetworkCatalogue.multiplexes(views).get(0).stations().stream().map(Channel::number).toList());
        assertEquals(List.of("3","1",""),Favourites.of(views,List.of(e.key(),b.key(),a.key())).stream().map(Channel::number).toList());
        assertEquals(0,NetworkCatalogue.majorChannel(views.get(0)));assertEquals(1,NetworkCatalogue.majorChannel(views.get(1)));assertEquals(57,NetworkCatalogue.majorChannel(views.get(4)));
        var swapped=NetworkCatalogue.numberedViews(all,Regions.of(List.of(a.key()),List.of(),List.of()));
        assertEquals(List.of("1","","2","3","57"),swapped.stream().map(Channel::number).toList());
        var changed=NetworkCatalogue.ordered(all,NetworkCatalogue.Order.CUSTOM,NetworkCatalogue.moveMain(all,Regions.NONE,e.key(),0));
        var numbered=NetworkCatalogue.numberedViews(changed,Regions.NONE);assertEquals("1",numbered.get(Channel.find(numbered,e.key())).number());
        assertEquals("2",numbered.get(Channel.find(numbered,b.key())).number());assertEquals("3",numbered.get(Channel.find(numbered,d.key())).number());
        assertEquals("",numbered.get(Channel.find(numbered,a.key())).number());assertEquals("57",numbered.get(Channel.find(numbered,radio.key())).number());
    }
    @Test public void onlyOneListChangesPlaces(){
        List<Channel> all=new java.util.ArrayList<>();
        for(String n:new String[]{"A","r1","B","r2","C"})all.add(new Channel(1,"enigma:"+n,"",n,"NETWORK_DVB",n.startsWith("r")?"SERVICE_TYPE_AUDIO":"SERVICE_TYPE_AUDIO_VIDEO",true,true,1,1,false));
        assertEquals(List.of("enigma:A","enigma:r2","enigma:B","enigma:r1","enigma:C"),NetworkCatalogue.within(all,List.of(all.get(3),all.get(1))));
        assertEquals(List.of("enigma:C","enigma:A","enigma:B","enigma:r1","enigma:r2"),NetworkCatalogue.main(all,List.of(all.get(4),all.get(0),all.get(2)),Regions.NONE));
        assertEquals(List.of("b","a","x"),NetworkCatalogue.keeping(List.of("b","a"),List.of("a","x","b")));
        assertEquals(3,NetworkCatalogue.numbered(all,List.of("enigma:A","enigma:B","gone")));assertEquals(0,NetworkCatalogue.numbered(all,List.of()));
    }

    @org.junit.Test public void aRetunedStationKeepsItsPlaceByName(){
        String old="enigma:1:0:1F:101:2111:20CB:EEEE0000:0:0:0:",moved="enigma:1:0:1F:101:F206:20CB:EEEE0000:0:0:0:",dish="enigma:1:0:1F:101:C94:3:EB0000:0:0:0:",other="enigma:1:0:1F:102:2111:20CB:EEEE0000:0:0:0:";
        java.util.function.BiFunction<String,String,Channel> one=(key,name)->new Channel(1,key,"1",name,"NETWORK_DVB","SERVICE_TYPE_AUDIO_VIDEO",true,true,1,1,false);
        java.util.Map<String,String> names=java.util.Map.of(old,"Nova",other,"Prima");
        org.junit.Assert.assertEquals(java.util.List.of(other,moved),NetworkCatalogue.followed(java.util.List.of(other,old),names,java.util.List.of(one.apply(dish,"Nova"),one.apply(moved,"Nova"),one.apply(other,"Prima"))));
        // Still there, only on a satellite, or having a place already: nothing changes.
        for(var now:java.util.List.of(java.util.List.of(one.apply(old,"Nova"),one.apply(moved,"Nova")),java.util.List.of(one.apply(dish,"Nova"))))
            org.junit.Assert.assertEquals(java.util.List.of(old),NetworkCatalogue.followed(java.util.List.of(old),names,now));
        org.junit.Assert.assertEquals(java.util.List.of(moved,old),NetworkCatalogue.followed(java.util.List.of(moved,old),names,java.util.List.of(one.apply(moved,"Nova"))));
    }

    @Test public void aChannelSentTwiceIsToldApartByItsMultiplex(){
        java.util.function.BiFunction<String,String,Channel> c=(name,mux)->Stations.one(1,name,name.length()+"",mux,"20CB",false);
        Channel nova23=c.apply("Nova","F207"),prima=c.apply("Prima","F206"),nova24=c.apply("Nova","404"),ct2=c.apply("ČT2 HD","2111"),jtv=c.apply("JTV","ABCD"),joj=c.apply("JOJ Family","F207");
        assertEquals(List.of(ct2,prima,nova23,joj,nova24,jtv),NetworkCatalogue.ordered(List.of(jtv,nova24,nova23,joj,prima,ct2),NetworkCatalogue.Order.MULTIPLEX,null));
        assertEquals("MUX 23",NetworkCatalogue.muxName(nova23));assertEquals("MUX 24",NetworkCatalogue.muxName(nova24));assertEquals("",NetworkCatalogue.muxName(new Channel(1,"tuner","1","A","","",true,true,0,0,false)));assertEquals("",NetworkCatalogue.muxName(jtv));
    }
}
