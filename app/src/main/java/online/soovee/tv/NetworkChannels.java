package online.soovee.tv;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Translates full Enigma service references into the original Soovee catalogue model. */
final class NetworkChannels {
    private NetworkChannels() { }
    static List<Channel> adapt(List<ReceiverClient.Service> input) {
        Map<String,Channel> result=new LinkedHashMap<>();int n=0,id=0;
        for(ReceiverClient.Service service:input){if(!service.playable()||result.containsKey(service.ref()))continue;
            String name=Names.clean(service.name());String[] ref=service.ref().split(":",-1);boolean radio=service.radio();
            // Preserve full service reference including namespace, transport and original network ID.
            result.put(service.ref(),new Channel(++id,key(service),Integer.toString(++n),name,"NETWORK_DVB",radio?"SERVICE_TYPE_AUDIO":"SERVICE_TYPE_AUDIO_VIDEO",true,true,hex(ref[5]),hex(ref[3]),Tile.high(name)));
        }
        return new ArrayList<>(result.values());
    }
    static String ref(Channel channel){return channel.online()?channel.key():channel.inputId().substring("enigma:".length());}
    static String key(ReceiverClient.Service service){return service.online()?service.ref():"enigma:"+service.ref();}
    /** One of the numbers in a service reference: 3 is the service, 4 the transport stream, 5 the network. */
    static int number(String ref,int part){String[] parts=ref.split(":",-1);return part<parts.length?hex(parts[part]):0;}
    private static int hex(String str){try{return Integer.parseInt(str,16);}catch(NumberFormatException e){return 0;}}
    private static final java.util.regex.Pattern MARKS=java.util.regex.Pattern.compile("\\s*(?:\\*\\([A-Z, ]*\\)|\\(((?:AD|ST|L)(?:, ?(?:AD|ST|L))*)?\\))");
    /** The same said by a sentence, before the text itself. */
    private static final java.util.regex.Pattern SAID=java.util.regex.Pattern.compile("Pořad je opatřen ((?:[^.()]|\\([A-Z]+\\))*)(?:\\.\\s*|$)");
    /** The marks some stations write into the title become labels beside it. */
    static List<Programme> guide(List<ReceiverClient.Programme> input){
        List<Programme> result=new ArrayList<>();
        for(var event:input){
            if(event.start()<=0||event.duration()<=0)continue;
            List<String> facts=new ArrayList<>();
            if(!event.genre().isEmpty())facts.add(event.genre());
            var mark=MARKS.matcher(event.title());String found="";while(mark.find())if(mark.group(1)!=null)found+=mark.group(1);
            var said=SAID.matcher(event.description());while(said.find())found+=said.group(1);
            if(found.contains("AD"))facts.add("Popis pro nevidomé");if(found.contains("ST"))facts.add("Skryté titulky");
            String text=SAID.matcher(event.description()).replaceAll("").trim();
            String title=MARKS.matcher(event.title()).replaceAll("").trim();
            result.add(new Programme(title.isEmpty()?event.title():title,event.start()*1000L,event.end()*1000L,text.equalsIgnoreCase(title)?"":text,List.copyOf(facts)));
        }
        return result;
    }
}
