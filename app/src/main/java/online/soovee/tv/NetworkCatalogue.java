package online.soovee.tv;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Client-side catalogue: stable full service keys, no modification of Enigma bouquets. */
final class NetworkCatalogue {
    enum Order { RECEIVER, ALPHABET, CUSTOM }
    record Mux(String id,String label,List<Channel> stations) {}
    static String mux(String key){
        if(!key.startsWith("enigma:"))return "";
        String ref=key.substring(7);if(!ReceiverClient.isBroadcastReference(ref))return "";
        String[] p=ref.toUpperCase(Locale.ROOT).split(":");
        return p[6]+":"+p[5]+":"+p[4];
    }
    static String muxLabel(String id){
        String[] p=id.split(":");if(p.length!=3)return "Neznámý multiplex";
        String name=p[0].startsWith("EEEE")?"DVB-T/T2":"Multiplex";
        // Exact Czech terrestrial identity confirmed by CTÚ transmitter table; frequencies depend on transmitter.
        if("EEEE0000".equals(p[0])&&"20CB".equals(p[1]))name=switch(p[2]){case "2111"->"MUX 21";case "F206"->"MUX 22";case "F207"->"MUX 23";case "0404","404"->"MUX 24";default->name;};
        return name+" · TSID "+p[2]+" · ONID "+p[1];
    }
    static int muxOrder(String id){String[] p=id.split(":");if(p.length!=3||!"EEEE0000".equals(p[0])||!"20CB".equals(p[1]))return Integer.MAX_VALUE;return switch(p[2]){case "2111"->21;case "F206"->22;case "F207"->23;case "0404","404"->24;default->Integer.MAX_VALUE;};}
    static List<Mux> multiplexes(List<Channel> all){
        Map<String,List<Channel>> groups=new LinkedHashMap<>();
        for(Channel c:all){String id=mux(c.key());if(!id.isEmpty())groups.computeIfAbsent(id,k->new ArrayList<>()).add(c);}
        List<Mux> result=new ArrayList<>();for(var e:groups.entrySet())result.add(new Mux(e.getKey(),muxLabel(e.getKey()),e.getValue()));
        result.sort(java.util.Comparator.comparingInt((Mux m)->muxOrder(m.id())).thenComparing(Mux::id));return result;
    }
    static boolean currentTerrestrial(ReceiverClient.Service group){return Names.slug(group.name()).startsWith("aktualnidvbt2");}
    static ReceiverClient.Service currentGroup(List<ReceiverClient.Service> groups,boolean radio){
        for(var g:groups){String slug=Names.slug(g.name());if(!currentTerrestrial(g))continue;
            if(radio&&(slug.endsWith("radio")||slug.endsWith("radia")||slug.endsWith("radios")||slug.endsWith("radiochannels")))return g;
            if(!radio&&slug.equals("aktualnidvbt2tv"))return g;
        }return null;
    }
    static List<Channel> regions(List<Channel> all){
        List<Channel> list=new ArrayList<>();for(Channel c:all)if(c.kind()==Channel.Kind.TV&&Names.region(Names.clean(c.name()))!=null)list.add(c);return list;
    }
    static Channel selectedRegion(List<Channel> all,String preferred){
        List<Channel> options=regions(all);if(options.isEmpty())return null;
        int index=preferred==null?-1:Channel.find(options,preferred);if(index>=0)return options.get(index);
        for(String region:Names.REGIONS)for(Channel c:options)if(region.equals(Names.region(Names.clean(c.name()))))return c;
        return options.get(0);
    }
    static List<Channel> mainTV(List<Channel> all,String preferred){
        Channel selected=selectedRegion(all,preferred);List<Channel> result=new ArrayList<>();boolean added=false;
        for(Channel c:all){
            if(c.kind()!=Channel.Kind.TV)continue;
            if(Names.region(Names.clean(c.name()))!=null){
                if(!added&&selected!=null){result.add(selected);added=true;}
            }else result.add(c);
        }
        List<Channel> numbered=new ArrayList<>();int n=0;for(Channel c:result)numbered.add(c.as(Integer.toString(++n),c.name()));return numbered;
    }
    /** Assign the numbers of the current primary TV order to all views of each full ref.
     * Alternate CT1 services retain their full ref/name, but have no independent remote number.
     * Other service kinds retain their existing numbers and order. */
    static List<Channel> numberedViews(List<Channel> all,String preferred){
        Map<String,Channel> primary=new LinkedHashMap<>();
        for(Channel c:mainTV(all,preferred))primary.put(c.key(),c);
        List<Channel> result=new ArrayList<>(all.size());
        for(Channel c:all)result.add(c.kind()==Channel.Kind.TV?primary.getOrDefault(c.key(),c.as("",c.name())):c);
        return result;
    }
    static int majorChannel(Channel c){
        // HbbTV triplet is the real identity; 0 means no independently assigned UI number.
        try{return Math.max(0,Integer.parseInt(c.number()));}catch(NumberFormatException e){return 0;}
    }
    static List<Channel> ordered(List<Channel> original,Order mode,List<String> keys){
        List<Channel> result=new ArrayList<>();
        if(mode==Order.CUSTOM&&keys!=null){for(String key:keys){int i=Channel.find(original,key);if(i>=0&&!result.contains(original.get(i)))result.add(original.get(i));}}
        for(Channel c:original)if(!result.contains(c))result.add(c);
        if(mode==Order.ALPHABET){Collator c=Collator.getInstance(Locale.forLanguageTag("cs-CZ"));result.sort((a,b)->c.compare(a.name(),b.name()));}
        return result;
    }
    static List<String> moveMain(List<Channel> all,String preferred,String key,int destination){
        List<Channel> visible=mainTV(all,preferred);int from=Channel.find(visible,key);
        if(from<0)return move(all,key,destination);
        Channel moving=visible.remove(from);visible.add(Math.max(0,Math.min(destination,visible.size())),moving);
        return main(all,visible);
    }
    /** Keys of everything, television in this order; every regional ČT1 goes with the one that is shown. */
    static List<String> main(List<Channel> all,List<Channel> visible){
        List<String> keys=new ArrayList<>();List<Channel> variants=regions(all);
        for(Channel c:visible){keys.add(c.key());if(Names.region(Names.clean(c.name()))!=null)for(Channel region:variants)if(!keys.contains(region.key()))keys.add(region.key());}
        for(Channel c:all)if(!keys.contains(c.key()))keys.add(c.key());
        return keys;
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
