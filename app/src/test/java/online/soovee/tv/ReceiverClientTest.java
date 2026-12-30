package online.soovee.tv;

import org.junit.Test;
import org.json.JSONObject;
import java.net.URI;
import static org.junit.Assert.*;

public class ReceiverClientTest {
    private static final String REF="1:0:1F:112:2111:20CB:EEEE0000:0:0:0:";
    private static final ReceiverClient.Service CHANNEL=new ReceiverClient.Service("Example DVB",REF);
    private static final ReceiverClient.Address BOX=ReceiverClient.Address.parse("192.168.10.50:80");
    @Test public void acceptsOnlyPrivateNumericAddresses(){
        assertEquals("http://192.168.10.50:80",BOX.base());
        assertEquals(443,ReceiverClient.Address.parse("https://10.2.3.4").port());
        assertTrue(ReceiverClient.Address.privateIp("172.16.0.1"));
        for(String invalid:new String[]{"https://example.com","127.0.0.1","8.8.8.8","172.32.0.1","192.168.01.4","192.168.1.256","192.168.1.255","http://192.168.1.1@8.8.8.8","http://192.168.1.1/path","http://192.168.1.1?x=y","file:///tmp/x","http://192.168.1.1:99999","http://user:pass@192.168.1.1"}){
            try{ReceiverClient.Address.parse(invalid);fail(invalid);}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void serviceReferenceAndIdentity(){assertTrue(CHANNEL.playable());assertEquals("SID 274 · TSID 8465 · ONID 8395",CHANNEL.identity());assertFalse(new ReceiverClient.Service("marker","1:64:1:0:0:0:0:0:0:0:").playable());assertFalse(new ReceiverClient.Service("IPL","4097:0:1:0:0:0:0:0:0:0:http%3a//example.com").playable());assertFalse(new ReceiverClient.Service("bouquet","1:7:1:0:0:0:0:0:0:0:FROM BOUQUET test").playable());}
    @Test public void correctPlaylistPortAndService() throws Exception{URI stream=ReceiverClient.playlist(BOX,"#EXTM3U\n#EXTVLCOPT:http-reconnect=true\nhttp://192.168.10.50:8001/"+REF+"\n",CHANNEL);assertEquals(8001,stream.getPort());assertEquals("/"+REF,stream.getPath());}
    @Test public void playlistRejectedIfEscapedReceiver() throws Exception{for(String url:new String[]{"http://192.168.10.51:8001/"+REF,"https://example.com/"+REF,"http://192.168.10.50:8001/other.ts","http://u:p@192.168.10.50:8001/"+REF,"http://192.168.10.50:8001/"+REF+"?redirect=1"})try{ReceiverClient.playlist(BOX,"#EXTM3U\n"+url,CHANNEL);fail(url);}catch(java.io.IOException expected){}}
    @Test public void noHardCoded4001ForRadio(){assertTrue(new ReceiverClient.Service("Radio","1:0:2:112:2111:20CB:EEEE0000:0:0:0:").radio());assertFalse(CHANNEL.radio());}
    @Test public void parsesServicesAndSkipsMissingFields() throws Exception{String json="{\"services\":[{\"servicename\":\"Česká TV\",\"servicereference\":\""+REF+"\"},{\"servicename\":\"missing\"},null]}";assertEquals(1,ReceiverClient.services(new JSONObject(json)).size());assertEquals("Česká TV",ReceiverClient.services(new JSONObject(json)).get(0).name());}
    @Test public void epgUsesSecondsAndSorts()throws Exception{String text="{\"events\":[{\"title\":\"Later\",\"begin_timestamp\":2000,\"duration_sec\":900},{\"title\":\"Early\",\"begin_timestamp\":1000,\"duration_sec\":300,\"shortdesc\":\"Description\"},{\"title\":\"missing\"}]}";var data=ReceiverClient.programmes(new JSONObject(text));assertEquals(2,data.size());assertEquals("Early",data.get(0).title());assertEquals(1300,data.get(0).end());assertEquals("Description",data.get(0).description());}
    /** Radiožurnál has a week of 800 programmes and the receiver needs 3.6 s to tell them. */
    @Test public void aLongGuideIsWaitedFor()throws Exception{
        java.util.Map<String,Integer> waits=new java.util.LinkedHashMap<>();
        ReceiverClient client=new ReceiverClient(BOX,null,null){
            @Override java.net.HttpURLConnection connect(URI uri,boolean stream){
                return new java.net.HttpURLConnection(null){
                    @Override public void connect(){}
                    @Override public void disconnect(){waits.put(uri.getPath(),getReadTimeout());}
                    @Override public boolean usingProxy(){return false;}
                    @Override public int getResponseCode(){return 200;}
                    @Override public long getContentLengthLong(){return -1;}
                    @Override public java.io.InputStream getInputStream(){
                        String next=uri.getPath().endsWith("next")?"2000":"1000";
                        return new java.io.ByteArrayInputStream(("{\"events\":[{\"title\":\"P"+next+"\",\"begin_timestamp\":"+next+",\"duration_sec\":1000}]}").getBytes());
                    }
                };
            }
        };
        var both=client.nowAndNext(CHANNEL);
        assertEquals("P1000",both.get(0).title());assertEquals("P2000",both.get(1).title());
        client.epg(CHANNEL);client.batchGuide(CHANNEL);
        for(int wait:waits.values())assertTrue(wait>=10_000);assertEquals(4,waits.size());
    }
    @Test public void remoteControlKnownKeyCodes(){assertEquals(352,ReceiverClient.Key.OK.code);assertEquals(139,ReceiverClient.Key.MENU.code);assertEquals(103,ReceiverClient.Key.UP.code);assertEquals(174,ReceiverClient.Key.EXIT.code);}
    @Test public void radioGroupsComeFromTheirOwnRoot()throws Exception{
        String tv="1:7:1:0:0:0:0:0:0:0:FROM BOUQUET \"a.tv\" ORDER BY bouquet",radio="1:7:2:0:0:0:0:0:0:0:FROM BOUQUET \"a.radio\" ORDER BY bouquet";
        JSONObject first=list("TV",tv),second=list("Radio",radio);
        assertEquals(2,ReceiverClient.groups(first,second).size());
        // The receiver that answers with television again, and one without radios.
        assertEquals(1,ReceiverClient.groups(first,first).size());assertEquals(1,ReceiverClient.groups(first,new JSONObject()).size());
        assertTrue(ReceiverClient.radioGroup(ReceiverClient.RADIOS));
        // A receiver remembered before radios were read is still the same one.
        assertEquals(ReceiverReconnect.bouquets(ReceiverClient.groups(first,first)),ReceiverReconnect.bouquets(ReceiverClient.groups(first,second)));
        assertFalse(ReceiverReconnect.bouquets(ReceiverClient.groups(first,second)).isEmpty());
    }
    private static JSONObject list(String name,String ref)throws Exception{return new JSONObject().put("services",new org.json.JSONArray().put(new JSONObject().put("servicename",name).put("servicereference",ref)));}
}
