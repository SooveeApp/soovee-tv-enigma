package online.soovee.tv;

import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class StreamHandoffTest {
    @Test public void tsWithLeadingBytesAndFragmentPreserved(){byte[] b=new byte[940];for(int i=17;i<b.length;i+=188)b[i]=0x47;assertTrue(StreamHandoff.transport(b,b.length));assertFalse(StreamHandoff.transport(b,500));}
    @Test public void htmlAndEmptyAreNotMpegTs(){assertFalse(StreamHandoff.transport("<html>tuner busy</html>".getBytes(),23));assertFalse(StreamHandoff.transport(new byte[940],940));}
    @Test public void muxHandoffAndTransientTuneError()throws Exception{
        List<Long> waits=new ArrayList<>();AtomicInteger attempts=new AtomicInteger();
        String selected=StreamHandoff.retry(()->true,()->{int n=attempts.incrementAndGet();if(n<=2)throw new IOException(n==1?"old stream busy":"200 not TS");return "mux-F207";},waits::add);
        assertEquals("mux-F207",selected);assertEquals(3,attempts.get());assertEquals(List.of(350L,850L),waits);
    }
    @Test public void noRetriesForSameMuxValidStream()throws Exception{
        assertEquals("same",StreamHandoff.retry(()->true,()->"same",n->fail("unexpected delay")));
    }
    @Test public void permanentFailureBounded()throws Exception{
        AtomicInteger n=new AtomicInteger();try{StreamHandoff.retry(()->true,()->{n.incrementAndGet();throw new IOException("signal lost");},d->{});fail();}catch(IOException expected){assertEquals(4,n.get());assertTrue(expected.getMessage().contains("DVB stream"));}
    }
    @Test public void newerSelectionCancelsOldRetry()throws Exception{
        AtomicInteger n=new AtomicInteger();try{StreamHandoff.retry(()->n.get()==0,()->{n.incrementAndGet();throw new IOException("busy");},d->fail());fail();}catch(java.io.InterruptedIOException expected){assertEquals(1,n.get());}
    }
    @Test public void unauthorizedNotRetried()throws Exception{
        try{StreamHandoff.retry(()->true,()->{throw new StreamHandoff.Permanent("HTTP 403");},d->fail());fail();}catch(StreamHandoff.Permanent expected){}
    }
    @Test public void receiverPiconIsRestricted(){
        String ref="1:0:1F:112:2111:20CB:EEEE0000:0:0:0:";
        assertEquals("/picon/1_0_1F_112_2111.png",ReceiverClient.piconPath(new ReceiverClient.Service("DEMO",ref,"/picon/1_0_1F_112_2111.png")));
        for(String invalid:List.of("http://x/picon/foo.png","/api/zap","/picon/../foo.png","/picon/foo.png?x=1","/picon/%2e%2e.png","/picon/fo/o.png"))assertEquals("",ReceiverClient.piconPath(new ReceiverClient.Service("DEMO",ref,invalid)));
    }
    @Test public void localLogoSlugKeepsRegionalIdentity(){assertEquals("ct1",NetworkLogos.slug("CT1 JZC HD T2"));assertEquals("ctdart",NetworkLogos.slug("CT :D/art HD"));assertEquals("novacinema",NetworkLogos.slug("Nova Cinema HD"));}
}
