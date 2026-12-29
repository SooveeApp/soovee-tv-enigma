package online.soovee.tv;
import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;

public class MuxHandoffTest {
    private static final String A="1:0:1F:112:2111:20CB:EEEE0000:0:0:0:",B="1:0:1F:113:2111:20CB:EEEE0000:0:0:0:",C="1:0:1F:2120:F207:20CB:EEEE0000:0:0:0:";
    private static JSONObject device() throws Exception{return new JSONObject("{\"streams\":[],\"tuners\":[{\"type\":\"Si2169 (DVB-T2)\",\"rec\":\"\",\"live\":\"TV\"},{\"type\":\"DVB-S2\",\"rec\":\"\",\"live\":\"\"}]}");}
    private static JSONObject state() throws Exception{return new JSONObject("{\"isRecording\":\"false\",\"isStreaming\":\"false\"}");}
    private static JSONObject timers() throws Exception{return new JSONObject("{\"timers\":[]}");}
    @Test public void actualCrossMuxOnly() throws Exception{assertFalse(MuxHandoff.different(A,B));assertTrue(MuxHandoff.different(A,C));assertFalse(MuxHandoff.different("",C));assertFalse(MuxHandoff.different(A,C.replace("EEEE0000","1110000"))); }
    @Test public void trueIdleOneTuner() throws Exception{assertTrue(MuxHandoff.idle(device(),state(),timers(),1000));}
    @Test public void streamAndUnknownBlock() throws Exception{assertFalse(MuxHandoff.idle(device().put("streams",new org.json.JSONArray().put(new JSONObject())),state(),timers(),1000));assertFalse(MuxHandoff.idle(device(),new JSONObject(),timers(),1000));assertFalse(MuxHandoff.idle(new JSONObject(),state(),timers(),1000));}
    @Test public void recordingAndTimerBlock() throws Exception{assertFalse(MuxHandoff.idle(device(),state().put("isRecording","true"),timers(),1000));assertFalse(MuxHandoff.idle(device(),state(),new JSONObject("{\"timers\":[{\"begin\":1005,\"end\":1700,\"state\":0}]}"),1000));}
    @Test public void multipleTunersBlock() throws Exception{JSONObject d=device();d.getJSONArray("tuners").put(new JSONObject("{\"type\":\"DVB-T2\",\"rec\":\"\",\"live\":\"\"}"));assertFalse(MuxHandoff.idle(d,state(),timers(),1000));}
    @Test public void lockMustBeReported() throws Exception{assertTrue(MuxHandoff.locked(new JSONObject("{\"snr\":60,\"tunertype\":\"DVB-T\",\"inStandby\":\"false\"}")));assertFalse(MuxHandoff.locked(new JSONObject("{\"snr\":60}")));assertFalse(MuxHandoff.locked(new JSONObject("{\"snr\":0,\"tunertype\":\"DVB-T\",\"inStandby\":\"false\"}")));}
    @Test public void embeddedHttpErrorIsNotTransport() throws Exception{byte[] b="HTTP/1.0 400 Bad Request\r\n\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);assertFalse(StreamHandoff.transport(b,b.length));}
    /** Without asking the receiver only where both stations are known to share the multiplex. */
    @Test public void sameMultiplexNeedsNoQuestion(){
        String one="1:0:1F:11E:2111:20CB:EEEE0000:0:0:0:",two="1:0:1F:10E:2111:20CB:EEEE0000:0:0:0:",other="1:0:1F:20D:404:20CB:EEEE0000:0:0:0:",satellite="1:0:19:1:2111:20CB:C00000:0:0:0:";
        org.junit.Assert.assertTrue(MuxHandoff.same(one,two));org.junit.Assert.assertFalse(MuxHandoff.same(one,other));
        org.junit.Assert.assertFalse(MuxHandoff.same(satellite,satellite));org.junit.Assert.assertFalse(MuxHandoff.same("",one));
    }
}
