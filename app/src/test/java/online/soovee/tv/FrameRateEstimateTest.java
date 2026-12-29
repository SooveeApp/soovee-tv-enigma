package online.soovee.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class FrameRateEstimateTest {
 @Test public void stableSourceTimeOnlyAfter5Seconds(){FrameRateEstimate f=new FrameRateEstimate();for(int i=0;i<125;i++)assertEquals(0,f.add(i*40000L),0.001);assertEquals(25,f.add(125*40000L),0.001);}
 @Test public void resetsDiscontinuityAndRejectsJitter(){FrameRateEstimate f=new FrameRateEstimate();long pts=0;for(int i=0;i<300;i++){pts+=(i%2==0?20000:40000);assertEquals(0,f.add(pts),0.001);}assertEquals(0,f.add(1),0.001);}
}
