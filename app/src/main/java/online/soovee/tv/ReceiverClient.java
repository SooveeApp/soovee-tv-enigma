package online.soovee.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** A bounded OpenWebif client. All network access is limited to one user-selected private IPv4 address. */
class ReceiverClient {
    static final int CAP = 4 * 1024 * 1024;
    record Address(String scheme, String host, int port) {
        static Address parse(String entered) {
            String raw = entered == null ? "" : entered.trim();
            URI u;
            try { u = URI.create(raw.contains("://") ? raw : "http://" + raw); }
            catch (RuntimeException ex) { throw new IllegalArgumentException("Zadejte adresu IP v domácí síti."); }
            String proto = u.getScheme(), host = u.getHost();
            if (!("http".equals(proto) || "https".equals(proto)) || !privateIp(host) || u.getUserInfo() != null || u.getQuery() != null || u.getFragment() != null || !(u.getPath().isEmpty() || "/".equals(u.getPath()))) {
                throw new IllegalArgumentException("Povolena je pouze místní IP adresa, případně port (např. 192.168.x.x:80).");
            }
            int port = u.getPort() < 0 ? ("https".equals(proto) ? 443 : 80) : u.getPort();
            if (port < 1 || port > 65535) throw new IllegalArgumentException("Neplatný port.");
            return new Address(proto, host, port);
        }
        static boolean privateIp(String h) {
            if (h == null || !h.matches("(?:0|[1-9][0-9]{0,2})(?:\\.(?:0|[1-9][0-9]{0,2})){3}")) return false;
            String[] parts = h.split("\\."); int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[1]);
            for (String p : parts) if (Integer.parseInt(p)>255) return false;
            int d = Integer.parseInt(parts[3]);
            return d>0 && d<255 && (a==10 || a==172 && b>=16 && b<=31 || a==192 && b==168);
        }
        String base() { return scheme + "://" + host + ":" + port; }
        boolean allows(URI uri) {
            return uri != null && privateIp(uri.getHost()) && host.equals(uri.getHost()) && ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getUserInfo()==null && uri.getFragment()==null && (uri.getPort()==-1 || uri.getPort()>0 && uri.getPort()<=65535);
        }
    }
    record Service(String name, String ref, String picon) {
        Service(String name,String ref){this(name,ref,"");}
        /** A station of a playlist among those of the receiver, which knows nothing of it; a radio says so in place of its logo. */
        static Service online(Channel c){return new Service(c.name(),c.key(),c.kind()==Channel.Kind.RADIO?"radio":"");}
        boolean online(){return ref.startsWith(Channel.ONLINE);}
        boolean playable() {
            // Enigma2 flag bit 6 = marker, bit 7 = group; bouquets flag bit 0 = directory.
            if (online()) return true;
            String[] x = ref.split(":",-1);
            if (x.length < 10 || !isBroadcastReference(ref)) return false;
            try { return (Integer.parseInt(x[1]) & (1|64|128)) == 0; }
            catch (NumberFormatException e) { return false; }
        }
        boolean radio() { if(online())return "radio".equals(picon);String[] x=ref.split(":",-1); return x.length>2 && ("2".equalsIgnoreCase(x[2]) || "A".equalsIgnoreCase(x[2])); }
        String identity() {
            if(online())return "IPTV";
            String[] x=ref.split(":",-1);
            return x.length>=7 ? "SID " + dec(x[3]) + " · TSID " + dec(x[4]) + " · ONID " + dec(x[5]) : ref;
        }
        private static String dec(String x) { try{return Integer.toString(Integer.parseInt(x,16));}catch(Exception e){return x;} }
        @Override public String toString(){return name;}
    }
    record Programme(String title, long start, long duration, String description, long id, String genre) {
        Programme(String title, long start, long duration, String description, long id) { this(title, start, duration, description, id, ""); }
        long end(){return start+duration;}
    }
    record Snapshot(JSONObject device, JSONObject current, JSONObject signal, JSONObject state,
                    JSONObject audio, JSONObject subtitles, JSONObject timers) {}
    enum Key { UP(103), DOWN(108), LEFT(105), RIGHT(106), OK(352), MENU(139), EXIT(174), INFO(358), RED(398), GREEN(399), YELLOW(400), BLUE(401),
        ZERO(11), ONE(2), TWO(3), THREE(4), FOUR(5), FIVE(6), SIX(7), SEVEN(8), EIGHT(9), NINE(10), CHANNEL_UP(402), CHANNEL_DOWN(403);
        final int code; Key(int n){code=n;} }
    final Address address; private final String authorization; private final int timeout;
    ReceiverClient(Address addr, String name, String password){ this(addr,name,password,3500); }
    ReceiverClient(Address addr, String name, String password,int timeout){
        this.address=addr;this.timeout=timeout;
        authorization = name == null || name.isEmpty() ? null : "Basic " + Base64.getEncoder().encodeToString((name+":"+(password==null?"":password)).getBytes(StandardCharsets.UTF_8));
    }
    private static String q(String value){try{return URLEncoder.encode(value,"UTF-8");}catch(java.io.UnsupportedEncodingException e){throw new AssertionError(e);}}
    HttpURLConnection connect(URI uri, boolean stream) throws IOException {
        if(!address.allows(uri)) throw new IOException("Adresa opustila vybraný přijímač.");
        // Never leak credentials over a downgraded or untrusted connection.
        HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(timeout);c.setReadTimeout(stream?12000:timeout);c.setUseCaches(false);
        c.setRequestProperty("Accept",stream?"video/mp2t,*/*":"application/json,text/plain,image/png,*/*");
        c.setRequestProperty("User-Agent","Soovee-TV-Enigma/0.1");
        if(authorization!=null && address.scheme().equals(uri.getScheme())) c.setRequestProperty("Authorization",authorization);
        return c;
    }
    private URI url(String path){return URI.create(address.base()+path);}
    byte[] read(String path,int max) throws IOException {return read(path,max,timeout);}
    private byte[] read(String path,int max,int wait) throws IOException {
        HttpURLConnection c=connect(url(path),false);c.setReadTimeout(wait);
        try {
            int code=c.getResponseCode();
            if(code==401||code==403)throw new IOException("OpenWebif požaduje přihlášení ("+code+").");
            if(code!=200)throw new IOException("OpenWebif HTTP "+code);
            long len=c.getContentLengthLong();if(len>max)throw new IOException("Příliš velká odpověď.");
            try(InputStream s=c.getInputStream(); ByteArrayOutputStream b=new ByteArrayOutputStream()) {
                byte[] buf=new byte[8192];int n;while((n=s.read(buf))!=-1){if(b.size()+n>max)throw new IOException("Příliš velká odpověď.");b.write(buf,0,n);}return b.toByteArray();
            }
        } finally {c.disconnect();}
    }
    JSONObject json(String path) throws IOException {return json(path,timeout);}
    private JSONObject json(String path,int wait) throws IOException {
        try {JSONObject j=new JSONObject(new String(read(path,CAP,wait),StandardCharsets.UTF_8)); if(j.has("result") && !j.optBoolean("result",true))throw new IOException("Přijímač odmítl požadavek."); return j;}
        catch(JSONException e){throw new IOException("Přijímač nevrátil platná data OpenWebif.");}
    }
    JSONObject optional(String path){try{return json(path);}catch(IOException e){return new JSONObject();}}
    JSONObject device() throws IOException {
        JSONObject d=json("/api/deviceinfo"); if(d.optString("model").isEmpty()||d.optString("webifver").isEmpty())throw new IOException("Nejde o kompatibilní OpenWebif.");return d;
    }
    Snapshot snapshot() throws IOException {
        return new Snapshot(device(),optional("/api/getcurrent"),optional("/api/tunersignal"),optional("/api/statusinfo"),optional("/api/getaudiotracks"),optional("/api/getsubtitles"),optional("/api/timerlist"));
    }
    static List<Service> services(JSONObject j){
        List<Service> a=new ArrayList<>(); JSONArray ar=j.optJSONArray("services");
        if(ar!=null)for(int i=0;i<ar.length()&&i<4000;i++){JSONObject s=ar.optJSONObject(i);if(s==null)continue;String n=s.optString("servicename"),r=s.optString("servicereference");if(!n.isEmpty()&&!r.isEmpty()&&r.length()<4096)a.add(new Service(n,r,s.optString("picon")));} return a;
    }
    /** Without a reference OpenWebif lists television whatever type is asked for; radios have a root of their own. */
    static final String RADIOS="1:7:2:0:0:0:0:0:0:0:FROM BOUQUET \"bouquets.radio\" ORDER BY bouquet";
    static boolean radioGroup(String ref){return ref.startsWith("1:7:2:");}
    static List<Service> groups(JSONObject television,JSONObject radio){
        Map<String,Service> x=new LinkedHashMap<>();for(Service s:services(television))x.put(s.ref(),s);
        for(Service s:services(radio))if(radioGroup(s.ref()))x.putIfAbsent(s.ref(),s);
        return new ArrayList<>(x.values());
    }
    List<Service> bouquets() throws IOException {
        return groups(json("/api/getservices"),optional("/api/getservices?sRef="+q(RADIOS)));
    }
    List<Service> channels(Service group) throws IOException { return services(json("/api/getservices?sRef="+q(group.ref()))); }
    static String cleanEpg(String input){
        if(input==null)return "";
        // DVB emphasis markers and embedded control characters, preserve letters/diacritics and meaningful word gaps.
        String out=input.replace("&quot;","\"").replace("&apos;","'").replace("&#039;","'").replace("&lt;","<").replace("&gt;",">").replace("&amp;","&").replace("\u008a"," ").replace("\u0086","").replace("\u0087","").replace("\u00a0"," ");
        out=out.replaceAll("[\\p{Cc}\\p{Cf}]"," ").replaceAll("\\s+"," ").trim();
        return java.text.Normalizer.normalize(out,java.text.Normalizer.Form.NFC);
    }
    /** The short text is a subtitle of its own, or only the beginning of the long one. */
    static String about(String brief,String whole){
        whole=whole.replaceFirst("\\s*\\bHDTV$","");
        if(brief.isEmpty()||whole.startsWith(brief))return whole;
        if(whole.isEmpty())return brief;
        // Some send the beginning of the long text at the end of the short one.
        int again=brief.indexOf(whole.substring(0,Math.min(30,whole.length())));
        if(again>0)return brief.substring(0,again).trim()+" "+whole;
        return brief+(brief.matches(".*[.!?…]$")?" ":". ")+whole;
    }
    /** "Film/Drama: komedie" is a comedy; without the second part the first one has to do. */
    static String genre(String sent){
        String[] parts=cleanEpg(sent).split(": ",2);String one=parts[parts.length-1].replaceFirst("\\s*\\(obecně\\)$","").trim();
        if(one.isEmpty()||one.length()>26||one.equalsIgnoreCase("n/a"))return "";
        return one.substring(0,1).toUpperCase(java.util.Locale.ROOT)+one.substring(1);
    }
    static List<Programme> programmes(JSONObject j){
        List<Programme> a=new ArrayList<>();JSONArray ar=j.optJSONArray("events");if(ar!=null)for(int i=0;i<ar.length()&&i<2000;i++){JSONObject e=ar.optJSONObject(i);if(e==null)continue;long start=e.optLong("begin_timestamp"),duration=e.optLong("duration_sec");if(start>0&&duration>0)a.add(new Programme(cleanEpg(e.optString("title","Bez názvu")),start,duration,about(cleanEpg(e.optString("shortdesc")),cleanEpg(e.optString("longdesc"))),e.optLong("id"),genre(e.optString("genre"))));}a.sort(java.util.Comparator.comparingLong(Programme::start));return a;
    }
    /** The receiver thinks for seconds over a station with hundreds of programmes. */
    static final int GUIDE_WAIT=15_000;
    List<Programme> epg(Service service) throws IOException {return programmes(json("/api/epgservice?sRef="+q(service.ref()),GUIDE_WAIT));}
    /** What is on and what follows, told at once. */
    List<Programme> nowAndNext(Service service) throws IOException {
        List<Programme> both=new ArrayList<>(programmes(json("/api/epgservicenow?sRef="+q(service.ref()),GUIDE_WAIT)));both.addAll(programmes(json("/api/epgservicenext?sRef="+q(service.ref()),GUIDE_WAIT)));return both;
    }
    static boolean isBroadcastReference(String ref){return ref!=null&&ref.matches("1:(?:[0-9A-Fa-f]+:){9}");}
    static URI playlist(Address address,String data,Service service) throws IOException {
        // Do not play arbitrary Internet/third-party URLs from bouquets. Only native DVB stream for selected receiver.
        if(!service.playable())throw new IOException("Tento typ služby nepodporuje místní DVB streaming.");
        for(String row:data.split("\\r?\\n")){row=row.trim();if(row.isEmpty()||row.startsWith("#"))continue;
            try{URI u=URI.create(row);if(address.allows(u)&&u.getQuery()==null&&u.getPath().equals("/"+service.ref()))return u;}catch(IllegalArgumentException ignored){}
            throw new IOException("Playlist neukazuje na vybraný místní DVB stream.");
        }throw new IOException("Přijímač nenabídl žádný stream.");
    }
    /** Batch EPG from the documented OpenWebif epgmulti endpoint; no tuner allocation. */
    Map<String,List<Programme>> batchGuide(Service bouquet) throws IOException {
        return groupedProgrammes(json("/api/epgmulti?bRef="+q(bouquet.ref())+"&endTime=720",GUIDE_WAIT));
    }
    static Map<String,List<Programme>> groupedProgrammes(JSONObject j) {
        Map<String,JSONArray> groups=new LinkedHashMap<>();JSONArray ar=j.optJSONArray("events");if(ar!=null)for(int i=0;i<ar.length()&&i<12000;i++){JSONObject e=ar.optJSONObject(i);if(e==null)continue;String ref=e.optString("sref",e.optString("servicereference"));if(!isBroadcastReference(ref))continue;groups.computeIfAbsent(ref,k->new JSONArray()).put(e);}
        Map<String,List<Programme>> result=new LinkedHashMap<>();for(var group:groups.entrySet())try{result.put(group.getKey(),programmes(new JSONObject().put("events",group.getValue())));}catch(JSONException ignored){}return result;
    }
    private volatile URI streams;
    /** The receiver is asked once where it streams; the station is only the path. */
    URI stream(Service service) throws IOException {
        URI known=streams;if(known!=null&&service.playable())return known.resolve("/"+service.ref());
        URI told=ask(service);streams=told;return told;
    }
    private URI ask(Service service) throws IOException {return playlist(address,new String(read("/web/streamm3u?ref="+q(service.ref()),65536),StandardCharsets.UTF_8),service);}
    static String piconPath(Service service) {
        String path=service.picon();
        // OpenWebif supplies relative /picon/<file>.png. Reject arbitrary endpoints, paths and placeholders.
        if(path!=null&&path.matches("/picon/[A-Za-z0-9_ .-]{1,180}\\.png")&&!path.contains("..")&&!path.contains(" "))return path;
        return "";
    }
    byte[] picon(Service service)throws IOException {
        String path=piconPath(service);if(path.isEmpty())return null;
        return read(path,256*1024);
    }
    byte[] screen() throws IOException {return read("/grab?format=png&mode=osd",8*1024*1024);}
    void command(Key key) throws IOException {json("/api/remotecontrol?command="+key.code);}
    void zap(Service s) throws IOException {if(!s.playable()) throw new IOException("Tato služba není DVB kanál.");json("/api/zap?sRef="+q(s.ref()));}
}
