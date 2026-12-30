package online.soovee.tv;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The list of channels as somebody wants it, by stable keys; whoever provides the channels is never changed. */
final class NetworkCatalogue {
    enum Order { RECEIVER, MULTIPLEX, ALPHABET, CUSTOM }
    record Mux(String id,String label,List<Channel> stations) {}
    static String mux(String key){
        if(!key.startsWith("enigma:"))return "";
        String ref=key.substring(7);if(!ref.matches("1:(?:[0-9A-Fa-f]+:){9}"))return "";
        String[] p=ref.toUpperCase(Locale.ROOT).split(":");
        return p[6]+":"+p[5]+":"+p[4];
    }
    /** A tuner tells the numbers one by one; written the same way as the receiver does. */
    static String mux(Channel c){
        if(c.online())return "";
        if(c.transport()<=0||c.network()<=0)return mux(c.key());
        boolean aerial=c.type().startsWith("TYPE_DVB_T");
        return (aerial?"EEEE0000":"0")+":"+Integer.toHexString(c.network()).toUpperCase(Locale.ROOT)+":"+Integer.toHexString(c.transport()).toUpperCase(Locale.ROOT);
    }
    static String muxLabel(String id){
        String[] p=id.split(":");if(p.length!=3)return Say.it("Neznámý multiplex","Unknown multiplex");
        String name=p[0].startsWith("EEEE")?"DVB-T/T2":"Multiplex";
        // Exact Czech terrestrial identity confirmed by CTÚ transmitter table; frequencies depend on transmitter.
        if("EEEE0000".equals(p[0])&&"20CB".equals(p[1]))name=switch(p[2]){case "2111"->"MUX 21";case "F206"->"MUX 22";case "F207"->"MUX 23";case "0404","404"->"MUX 24";default->name;};
        return name+" · TSID "+p[2]+" · ONID "+p[1];
    }
    /** Beside the name of a channel, as some are on the air twice; empty when its number is not known. */
    static String muxName(Channel c){if(c.online())return "IPTV";int n=muxOrder(mux(c));return n==Integer.MAX_VALUE?"":"MUX "+n;}
    static int muxOrder(String id){String[] p=id.split(":");if(p.length!=3||!"EEEE0000".equals(p[0])||!"20CB".equals(p[1]))return Integer.MAX_VALUE;return switch(p[2]){case "2111"->21;case "F206"->22;case "F207"->23;case "0404","404"->24;default->Integer.MAX_VALUE;};}
    static List<Mux> multiplexes(List<Channel> all){
        Map<String,List<Channel>> groups=new LinkedHashMap<>();
        for(Channel c:all){String id=mux(c);if(!id.isEmpty())groups.computeIfAbsent(id,k->new ArrayList<>()).add(c);}
        List<Mux> result=new ArrayList<>();for(var e:groups.entrySet())result.add(new Mux(e.getKey(),muxLabel(e.getKey()),e.getValue()));
        result.sort(java.util.Comparator.comparingInt((Mux m)->muxOrder(m.id())).thenComparing(Mux::id));return result;
    }
    /** Television as it is listed: a station with regional variants once, where the first of them is. */
    static List<Channel> mainTV(List<Channel> all,Regions regions){
        Map<String,Channel> stand=regions.stand(all);List<Channel> result=new ArrayList<>();java.util.Set<String> there=new java.util.HashSet<>();
        for(Channel c:all){
            if(c.kind()!=Channel.Kind.TV)continue;
            Channel shown=stand.getOrDefault(c.key(),c);if(there.add(shown.key()))result.add(shown);
        }
        List<Channel> numbered=new ArrayList<>();int n=0;for(Channel c:result)numbered.add(c.as(Integer.toString(++n),c.name()));return numbered;
    }
    /** Assign the numbers of the current primary TV order to all views of each full ref.
     * Regional variants that are not shown retain their full ref/name, but have no independent remote number.
     * Other service kinds retain their existing numbers and order. */
    static List<Channel> numberedViews(List<Channel> all,Regions regions){
        Map<String,Channel> primary=new LinkedHashMap<>();
        for(Channel c:mainTV(all,regions))primary.put(c.key(),c);
        List<Channel> result=new ArrayList<>(all.size());
        for(Channel c:all)result.add(c.kind()==Channel.Kind.TV?primary.getOrDefault(c.key(),c.as("",c.name())):c);
        return result;
    }
    static int majorChannel(Channel c){
        // HbbTV triplet is the real identity; 0 means no independently assigned UI number.
        try{return Math.max(0,Integer.parseInt(c.number()));}catch(NumberFormatException e){return 0;}
    }
    static List<Channel> ordered(List<Channel> original,Order mode,List<String> keys){
        Map<String,Channel> known=new LinkedHashMap<>();for(Channel c:original)known.putIfAbsent(c.key(),c);
        List<Channel> result=new ArrayList<>();
        if(mode==Order.CUSTOM&&keys!=null)for(String key:keys){Channel c=known.remove(key);if(c!=null)result.add(c);}
        result.addAll(known.values());
        // Within one multiplex as the receiver has them; what has none comes last.
        if(mode==Order.MULTIPLEX)result.sort(java.util.Comparator.comparingInt((Channel c)->muxOrder(mux(c))).thenComparing(c->mux(c).isEmpty()?1:0).thenComparing(NetworkCatalogue::mux));
        if(mode==Order.ALPHABET){Collator c=Collator.getInstance(Locale.forLanguageTag("cs-CZ"));result.sort((a,b)->c.compare(a.name(),b.name()));}
        return result;
    }
    static List<String> moveMain(List<Channel> all,Regions regions,String key,int destination){
        List<Channel> visible=mainTV(all,regions);int from=Channel.find(visible,key);
        if(from<0)return move(all,key,destination);
        Channel moving=visible.remove(from);visible.add(Math.max(0,Math.min(destination,visible.size())),moving);
        return main(all,visible,regions);
    }
    /** Keys of everything, television in this order; every regional variant goes with the one that is shown. */
    static List<String> main(List<Channel> all,List<Channel> visible,Regions regions){
        java.util.Set<String> keys=new java.util.LinkedHashSet<>();Map<String,List<String>> behind=new LinkedHashMap<>();
        for(var one:regions.stand(all).entrySet())behind.computeIfAbsent(one.getValue().key(),k->new ArrayList<>()).add(one.getKey());
        for(Channel c:visible){keys.add(c.key());keys.addAll(behind.getOrDefault(c.key(),List.of()));}
        for(Channel c:all)keys.add(c.key());
        return new ArrayList<>(keys);
    }
    /** Keys of everything; only the channels of one list change places among themselves. */
    static List<String> within(List<Channel> all,List<Channel> wanted){
        java.util.Set<String> own=new java.util.HashSet<>();for(Channel c:wanted)own.add(c.key());
        List<String> keys=new ArrayList<>();int next=0;
        for(Channel c:all)keys.add(own.contains(c.key())&&next<wanted.size()?wanted.get(next++).key():c.key());
        return keys;
    }
    /** What the receiver does not offer just now, another group for example, keeps its place at the end. */
    static List<String> keeping(List<String> keys,List<String> old){
        java.util.Set<String> all=new java.util.LinkedHashSet<>(keys);if(old!=null)all.addAll(old);return new ArrayList<>(all);
    }
    /**
     * After the transmitters were retuned: a key nobody offers any more gives its place to the station of the same name
     * from the same kind of reception, unless that one has a place already.
     */
    static List<String> followed(List<String> keys,Map<String,String> names,List<Channel> now){
        java.util.Set<String> offered=new java.util.HashSet<>(),used=new java.util.HashSet<>(keys);for(Channel c:now)offered.add(c.key());
        List<String> result=new ArrayList<>();
        for(String key:keys){
            String name=names.get(key),found=key;
            if(name!=null&&!offered.contains(key))for(Channel c:now)if(c.name().equals(name)&&!used.contains(c.key())&&band(c.key()).equals(band(key))){found=c.key();used.add(found);break;}
            // Written down before the multiplex belonged to it.
            if(!offered.contains(found)&&key.matches("\\d+:\\d+"))for(Channel c:now)if(c.key().startsWith(key+":")){found=c.key();break;}
            result.add(found);
        }
        return result;
    }
    private static String band(String key){String mux=mux(key);return mux.isEmpty()?"":mux.substring(0,Math.min(4,mux.length()));}
    /** How many of the first have a number of somebody's choice: up to the last such one. */
    static int numbered(List<Channel> list,List<String> chosen){
        int count=0;if(chosen!=null)for(int i=0;i<list.size();i++)if(chosen.contains(list.get(i).key()))count=i+1;return count;
    }
    static List<String> move(List<Channel> ordered,String key,int destination){
        List<String> ids=new ArrayList<>();for(Channel c:ordered)ids.add(c.key());
        if(ids.remove(key))ids.add(Math.max(0,Math.min(destination,ids.size())),key);
        return ids;
    }
}
