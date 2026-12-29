package online.soovee.tv;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** A local, non-credential fingerprint for a previously manually connected receiver.
 * Device metadata is not unique if no stable serial/MAC is exposed; same-model clones cannot be proven distinct.
 * No network I/O, no scans, no tuner commands. */
final class ReceiverReconnect {
    record Saved(String address,String network,String receiver,String bouquets) {
        boolean valid(){return address!=null&&!address.isEmpty()&&hash(network)&&hash(receiver)&&hash(bouquets);}
        boolean sameNetwork(String key){return valid()&&network.equals(key);}
        boolean receiverMatches(JSONObject d){return valid()&&receiver.equals(ReceiverReconnect.device(d));}
        boolean bouquetsMatch(List<ReceiverClient.Service> groups){return valid()&&bouquets.equals(ReceiverReconnect.bouquets(groups));}
    }
    private static boolean hash(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    private static String digest(String s){try{byte[] b=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));StringBuilder hex=new StringBuilder();for(byte x:b)hex.append(String.format(Locale.ROOT,"%02x",x&255));return hex.toString();}catch(Exception e){return "";}}
    private static String clean(String v){return v==null?"":v.trim().toLowerCase(Locale.ROOT);}
    static String device(JSONObject d){
        if(d==null||clean(d.optString("model")).isEmpty()||clean(d.optString("brand")).isEmpty())return "";
        StringBuilder s=new StringBuilder();for(String k:List.of("brand","model","boxtype","machinebuild","chipset"))s.append(k).append(':').append(clean(d.optString(k))).append('\n');
        JSONArray ar=d.optJSONArray("tuners");if(ar==null||ar.length()==0||ar.length()>32)return "";
        Set<String> tuners=new TreeSet<>();for(int i=0;i<ar.length();i++){JSONObject t=ar.optJSONObject(i);if(t==null||t.optString("name").isEmpty()||t.optString("type").isEmpty())return "";tuners.add(clean(t.optString("name"))+":"+clean(t.optString("type")));}
        if(tuners.size()!=ar.length())return "";s.append(String.join("\n",tuners));
        // Some images publish a real interface MAC. Store only digest; null/zero/random local placeholder ignored.
        JSONArray ifaces=d.optJSONArray("ifaces");Set<String> macs=new TreeSet<>();if(ifaces!=null&&ifaces.length()<=32)for(int i=0;i<ifaces.length();i++){JSONObject a=ifaces.optJSONObject(i);if(a==null)continue;String m=clean(a.optString("mac"));if(m.matches("[0-9a-f]{2}(:[0-9a-f]{2}){5}")&&!m.equals("00:00:00:00:00:00")&&!m.equals("02:00:00:00:00:00"))macs.add(m);}
        return digest(s.append('\n').append(String.join("\n",macs)).toString());
    }
    static String bouquets(List<ReceiverClient.Service> groups){if(groups==null||groups.isEmpty()||groups.size()>4000)return "";TreeSet<String> names=new TreeSet<>();for(var item:groups)if(item!=null&&item.ref()!=null&&!item.ref().isBlank()&&!ReceiverClient.radioGroup(item.ref()))names.add(item.ref()+"\n"+item.name());return names.isEmpty()?"":digest(String.join("\n",names));}
    static String network(String transport,String localIp,int prefix,String gateway,String host){
        // The active network must actually be on-link with the saved RFC1918 IPv4 receiver. No VPN or WAN.
        if(!Set.of("wifi","ethernet").contains(transport)||!ReceiverClient.Address.privateIp(localIp)||!ReceiverClient.Address.privateIp(host)||!ReceiverClient.Address.privateIp(gateway)||prefix<8||prefix>30)return "";
        long mask=(0xffffffffL<<(32-prefix))&0xffffffffL,local=ipv4(localIp)&mask;if((ipv4(host)&mask)!=local||(ipv4(gateway)&mask)!=local)return "";
        return digest(transport+"|"+local+"/"+prefix+"|"+gateway);
    }
    private static long ipv4(String s){long n=0;for(String a:s.split("\\."))n=(n<<8)|Integer.parseInt(a);return n;}
}
