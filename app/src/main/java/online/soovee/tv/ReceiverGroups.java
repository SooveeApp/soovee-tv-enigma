package online.soovee.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The bouquets of the receiver: which to offer and how to call those somebody has chosen. */
final class ReceiverGroups {
    private ReceiverGroups() { }

    /** A group named "aktualni DVB-T2" by whoever tuned the receiver again; older groups keep stations that are gone. */
    static boolean currentTerrestrial(ReceiverClient.Service group){return Names.slug(group.name()).contains("aktualnidvbt2");}
    static boolean radio(ReceiverClient.Service group){String slug=Names.slug(group.name());return slug.contains("radio")||slug.contains("radia");}
    /** What to offer first: the group tuned last or the terrestrial one, with the radios that belong to it. */
    static List<ReceiverClient.Service> suggested(List<ReceiverClient.Service> groups){
        List<ReceiverClient.Service> some=new ArrayList<>();ReceiverClient.Service tv=currentGroup(groups,false),radios=currentGroup(groups,true);
        if(tv==null)for(var g:groups)if(tv==null&&!radio(g)&&Names.slug(g.name()).contains("dvbt2tv"))tv=g;
        if(tv==null&&!groups.isEmpty())tv=groups.get(0);
        for(var g:groups)if(g.equals(tv)||(radios!=null?g.equals(radios):radio(g)))some.add(g);
        return some;
    }
    /** Those somebody has chosen and the receiver still has, in its order. */
    static List<ReceiverClient.Service> picked(List<ReceiverClient.Service> groups,java.util.Collection<String> refs){
        List<ReceiverClient.Service> some=new ArrayList<>();for(var g:groups)if(refs.contains(g.ref()))some.add(g);return some;
    }
    /** Without the groups in which nothing can be played here, such as links to the internet; a chosen one stays, so it can be switched off. */
    static List<ReceiverClient.Service> offered(List<ReceiverClient.Service> groups,java.util.Collection<String> silent,java.util.Collection<String> chosen){
        List<ReceiverClient.Service> some=new ArrayList<>();for(var g:groups)if(!silent.contains(g.ref())||chosen.contains(g.ref()))some.add(g);return some;
    }
    static String groupsName(List<ReceiverClient.Service> picked,int all){
        int n=picked.size();return n==1?picked.get(0).name():n==all?"Všechny skupiny":n+(n<5?" skupiny":" skupin");
    }
    static ReceiverClient.Service currentGroup(List<ReceiverClient.Service> groups,boolean radio){
        for(var g:groups){String slug=Names.slug(g.name());if(!currentTerrestrial(g))continue;
            if(radio&&(slug.endsWith("radio")||slug.endsWith("radia")||slug.endsWith("radios")||slug.endsWith("radiochannels")))return g;
            if(!radio&&slug.endsWith("aktualnidvbt2tv"))return g;
        }return null;
    }
}
