package online.soovee.tv;

import org.json.JSONArray;
import org.json.JSONObject;

/** Fail closed. Only DVB-T/T2 with known single terrestrial tuner and explicit consent. */
final class MuxHandoff {
    static boolean terrestrial(String ref){
        return ReceiverClient.isBroadcastReference(ref)&&ref.split(":")[6].equalsIgnoreCase("EEEE0000");
    }
    static boolean different(String from,String to){
        if(!terrestrial(from)||!terrestrial(to))return false;
        String[] a=from.split(":"),b=to.split(":");
        return !a[4].equalsIgnoreCase(b[4])||!a[5].equalsIgnoreCase(b[5])||!a[6].equalsIgnoreCase(b[6]);
    }
    /** Surely on the same multiplex; what is not known for terrestrial is not the same. */
    static boolean same(String from,String to){return terrestrial(from)&&terrestrial(to)&&!different(from,to);}
    static String current(JSONObject current){
        JSONObject info=current.optJSONObject("info");return info==null?"":info.optString("ref");
    }
    static boolean explicitFalse(JSONObject o,String key){
        return o.has(key)&&"false".equals(o.optString(key));
    }
    static boolean idle(JSONObject device,JSONObject status,JSONObject timers,long now){
        if(!explicitFalse(status,"isRecording")||!explicitFalse(status,"isStreaming"))return false;
        JSONArray streams=device.optJSONArray("streams"),tuners=device.optJSONArray("tuners"),list=timers.optJSONArray("timers");
        if(streams==null||streams.length()!=0||tuners==null||tuners.length()==0||list==null)return false;
        int terrestrial=0;
        for(int i=0;i<tuners.length();i++){
            JSONObject t=tuners.optJSONObject(i);if(t==null||!t.has("type")||!t.has("rec")||!t.has("live"))return false;
            String type=t.optString("type").toUpperCase(java.util.Locale.ROOT);
            if(type.contains("DVB-T"))terrestrial++;
            if(!t.optString("rec").isEmpty())return false;
        }
        if(terrestrial!=1)return false;
        for(int i=0;i<list.length();i++){
            JSONObject t=list.optJSONObject(i);if(t==null||!t.has("begin")||!t.has("end")||!t.has("state"))return false;
            long begin=t.optLong("begin",-1),end=t.optLong("end",-1);int state=t.optInt("state",-1);
            if(begin<0||end<begin||state<0||state==1||state==2)return false;
            if(state!=3&&begin<=now+120&&end>=now)return false;
        }
        return true;
    }
    static boolean locked(JSONObject signal){
        return signal.optString("tunertype").toUpperCase(java.util.Locale.ROOT).startsWith("DVB-T")&&signal.optDouble("snr",0)>0&&explicitFalse(signal,"inStandby");
    }
}
