package online.soovee.tv;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Tracks;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class PlaybackFacts {
    static String codec(String mime){
        if(mime==null)return Say.it("neznámý kodek", "unknown codec");
        return switch(mime){case "video/hevc"->"HEVC / H.265";case "video/avc"->"H.264 / AVC";case "video/mpeg2"->"MPEG-2";case "audio/mp4a-latm"->"AAC";case "audio/ac3"->"AC-3";case "audio/eac3"->"E-AC-3";case "audio/mpeg"->"MPEG audio";case "audio/mpeg-L2"->"MP2";default->mime;};
    }
    static String describe(String mime,int w,int h,float fps,int channels,String lang,boolean video){
        List<String> parts=new ArrayList<>();parts.add(codec(mime));
        if(video){parts.add(w>0&&h>0?w+"×"+h:Say.it("rozlišení neznámé", "size unknown"));if(fps>0&&Float.isFinite(fps))parts.add(String.format(Locale.ROOT,"%.2f fps",fps).replace(".00 "," ").replace(".00fps","fps"));else parts.add(Say.it("fps neznámé", "fps unknown"));}
        else {if(channels>0)parts.add(channels+" k.");if(lang!=null&&!lang.isEmpty()&&!"und".equals(lang))parts.add(lang);else parts.add(Say.it("jazyk neznámý", "language unknown"));}
        return String.join(" · ",parts);
    }
    static String tracks(Tracks tracks){
        List<String> pieces=new ArrayList<>();
        for(Tracks.Group g:tracks.getGroups())for(int i=0;i<g.length;i++){
            if(!g.isTrackSelected(i))continue;Format f=g.getTrackFormat(i);boolean video=g.getType()==C.TRACK_TYPE_VIDEO;
            if(video||g.getType()==C.TRACK_TYPE_AUDIO)pieces.add(describe(f.sampleMimeType,f.width,f.height,f.frameRate,f.channelCount,f.language,video));
        }
        return String.join("  |  ",pieces);
    }
    static String signal(JSONObject signal){
        List<String> p=new ArrayList<>();
        if(signal.has("snr")&&signal.optDouble("snr",-1)>=0)p.add("SNR "+signal.optString("snr")+" %");
        if(signal.has("snr_db")&&!signal.optString("snr_db").isEmpty()&&signal.optDouble("snr_db",-1)>=0)p.add(signal.optString("snr_db")+" dB");
        if(signal.has("ber")&&signal.optLong("ber",-1)>=0)p.add("BER "+signal.optString("ber"));
        return p.isEmpty()?Say.it("Signál neověřen", "Signal not checked"):String.join(" · ",p);
    }
}
