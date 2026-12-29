package online.soovee.tv;
import java.util.*;import org.json.*;import org.junit.Test;import static org.junit.Assert.*;
public class ReceiverReconnectTest {
 private static JSONObject device(String model,String live)throws Exception{return new JSONObject().put("brand","Fixture").put("model",model).put("boxtype","test").put("machinebuild","build").put("chipset","test").put("tuners",new JSONArray().put(new JSONObject().put("name","A").put("type","DVB-T2").put("live",live).put("rec",""))).put("ifaces",new JSONArray().put(new JSONObject().put("mac",JSONObject.NULL)));}
 private static List<ReceiverClient.Service> groups(String name){return List.of(new ReceiverClient.Service(name,"1:7:1:0:0:0:0:0:0:0:FROM BOUQUET \"a.tv\" ORDER BY bouquet"));}
 @Test public void stableAcrossChannelAndDhcpLease()throws Exception{
  String n=ReceiverReconnect.network("wifi","192.168.10.23",24,"192.168.10.1","192.168.10.99");assertFalse(n.isEmpty());assertEquals(n,ReceiverReconnect.network("wifi","192.168.10.44",24,"192.168.10.1","192.168.10.99"));
  var r=new ReceiverReconnect.Saved("http://192.168.10.99:80",n,ReceiverReconnect.device(device("BOX1000","A")),ReceiverReconnect.bouquets(groups("TV")));assertTrue(r.valid());assertTrue(r.sameNetwork(n));assertTrue(r.receiverMatches(device("BOX1000","B")));assertTrue(r.bouquetsMatch(groups("TV")));assertFalse(r.receiverMatches(device("Different","A")));assertFalse(r.bouquetsMatch(groups("Different")));
 }
 @Test public void wrongNetworkAndFirstTimeNeverAuto()throws Exception{
  String n=ReceiverReconnect.network("wifi","192.168.10.23",24,"192.168.10.1","192.168.10.99");assertEquals("",ReceiverReconnect.network("wifi","192.168.11.23",24,"192.168.11.1","192.168.10.99"));assertEquals("",ReceiverReconnect.network("vpn","192.168.10.23",24,"192.168.10.1","192.168.10.99"));assertNotEquals(n,ReceiverReconnect.network("wifi","192.168.10.23",24,"192.168.10.254","192.168.10.99"));assertNotEquals(n,ReceiverReconnect.network("ethernet","192.168.10.23",24,"192.168.10.1","192.168.10.99"));assertFalse(new ReceiverReconnect.Saved("http://192.168.10.99:80","","","").valid());assertEquals("",ReceiverReconnect.device(new JSONObject()));assertEquals("",ReceiverReconnect.bouquets(List.of()));
 }
 @Test public void macChangeAndDynamicFields()throws Exception{
  JSONObject d=device("BOX1000","A");String zero=ReceiverReconnect.device(d);d.put("uptime","12");assertEquals(zero,ReceiverReconnect.device(d));d.getJSONArray("ifaces").getJSONObject(0).put("mac","10:20:30:40:50:60");String unique=ReceiverReconnect.device(d);assertNotEquals(zero,unique);assertFalse(unique.contains("10:20"));d.getJSONArray("ifaces").getJSONObject(0).put("mac","10:20:30:40:50:61");assertNotEquals(unique,ReceiverReconnect.device(d));
 }
}
