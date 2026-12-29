package online.soovee.tv;
import org.junit.Test;
import org.json.JSONObject;
import java.util.List;
import static org.junit.Assert.*;
public class NetworkChannelsTest {
  static final String A="1:0:1F:112:2111:20CB:EEEE0000:0:0:0:",B="1:0:1F:112:2222:20CB:EEEE0000:0:0:0:";
  @Test public void preservesTransportIdAndFullServiceRef(){var a=NetworkChannels.adapt(List.of(new ReceiverClient.Service("CT sport HD T2",A),new ReceiverClient.Service("CT sport HD T2",B)));assertEquals(2,a.size());assertNotEquals(a.get(0).key(),a.get(1).key());assertEquals(A,NetworkChannels.ref(a.get(0)));assertEquals("ČT sport HD",a.get(0).name());}
  @Test public void deduplicatesSameRefNotNamesAndSkipsIptv(){var a=NetworkChannels.adapt(List.of(new ReceiverClient.Service("One",A),new ReceiverClient.Service("Duplicate",A),new ReceiverClient.Service("Other",B),new ReceiverClient.Service("IPTV","4097:0:1:0:0:0:0:0:0:0:http%3a//example.org")));assertEquals(2,a.size());}
  @Test public void batchEpgSplitsByFullReferenceAndUsesSeconds()throws Exception{var data=ReceiverClient.groupedProgrammes(new JSONObject("{\"events\":[{\"sref\":\""+A+"\",\"title\":\"News\",\"begin_timestamp\":1000,\"duration_sec\":300},{\"sref\":\""+B+"\",\"title\":\"Movie\",\"begin_timestamp\":1100,\"duration_sec\":100},{\"title\":\"No ref\"}]}"));assertEquals(2,data.size());assertEquals("News",NetworkChannels.guide(data.get(A)).get(0).title());assertEquals(1000000,NetworkChannels.guide(data.get(A)).get(0).start());}
    @Test public void numbersOfAReference(){String ref="1:0:1F:20D:404:20CB:EEEE0000:0:0:0:";assertEquals(525,NetworkChannels.number(ref,3));assertEquals(8395,NetworkChannels.number(ref,5));assertEquals(0,NetworkChannels.number(ref,40));}
    /** The receiver's names lead to the same pages as the aerial's; the region of ČT1 must not get in the way. */
    @Test public void stationsHaveTheirPages(){
        for(String name:new String[]{"ČT1 JZČ HD","ČT2 HD","ČT sport HD","NOVA HD","Prima HD","OCKO"}){
            Channel channel=NetworkChannels.adapt(List.of(new ReceiverClient.Service(name,"1:0:1F:20D:404:20CB:EEEE0000:0:0:0:"))).get(0);
            assertNotNull(name,Hbbtv.page(channel));}
        Channel nova=NetworkChannels.adapt(List.of(new ReceiverClient.Service("NOVA HD","1:0:1F:20D:404:20CB:EEEE0000:0:0:0:"))).get(0);
        assertEquals(513,Hbbtv.service(nova));assertEquals(8395,nova.network());}

    @org.junit.Test public void marksInTheTitleBecomeLabels(){
        var read=NetworkChannels.guide(java.util.List.of(new ReceiverClient.Programme("Kořeny zla (AD,ST)",100,60,"Text.",1,"Komedie"),new ReceiverClient.Programme("Seriál (8)",200,60,"",2)));
        org.junit.Assert.assertEquals(new Programme("Kořeny zla",100_000,160_000,"Text.",java.util.List.of("Komedie","Popis pro nevidomé","Skryté titulky")),read.get(0));
        org.junit.Assert.assertEquals("Seriál (8)",read.get(1).title());
        org.junit.Assert.assertEquals("Komedie",ReceiverClient.genre("Film/Drama: komedie"));
        org.junit.Assert.assertEquals("Podtitul. Děj.",ReceiverClient.about("Podtitul","Děj. HDTV"));
        org.junit.Assert.assertEquals("Absťák Mladý pacient po autonehodě nepřestává krvácet.",ReceiverClient.about("Absťák Mladý pacient po autonehodě nepř","Mladý pacient po autonehodě nepřestává krvácet."));
        var more=NetworkChannels.guide(java.util.List.of(new ReceiverClient.Programme("Favoritka *(V,X)",100,60,"Pořad je opatřen audiodeskripcí (AD), skrytými titulky (ST). Děj.",1),new ReceiverClient.Programme("Rocky (II)",200,60,"",2)));
        org.junit.Assert.assertEquals(new Programme("Favoritka",100_000,160_000,"Děj.",java.util.List.of("Popis pro nevidomé","Skryté titulky")),more.get(0));
        org.junit.Assert.assertEquals("Rocky (II)",more.get(1).title());
        var same=NetworkChannels.guide(java.util.List.of(new ReceiverClient.Programme("Rádio pro radost",100,60,"Rádio pro radost",1),new ReceiverClient.Programme("Doktor",200,60,"Děj. Pořad je opatřen audiodeskripcí (AD) a skrytými titulky (ST)",2)));
        org.junit.Assert.assertEquals("",same.get(0).text());
        org.junit.Assert.assertEquals("Děj.",same.get(1).text());
        org.junit.Assert.assertEquals("Rádio Čas Rock",Names.clean("Radio Cas Rock"));
        org.junit.Assert.assertEquals("Rádio Proglas",Names.clean("RADIO PROGLAS"));
        org.junit.Assert.assertEquals(java.util.List.of("Radiožurnál","Sport"),Tile.lines("ČRo Radiožurnál Sport"));
        org.junit.Assert.assertEquals("\"Tento způsob\" & dál",ReceiverClient.cleanEpg("&quot;Tento způsob&quot; &amp; dál"));
        org.junit.Assert.assertEquals("Začátek a konec",ReceiverClient.about("Začátek","Začátek a konec"));
    }
}
