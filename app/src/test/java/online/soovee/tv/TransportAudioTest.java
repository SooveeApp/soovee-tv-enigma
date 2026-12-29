package online.soovee.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Map;
import java.io.ByteArrayOutputStream;

public class TransportAudioTest {
 static byte[] pmt(int sid,int mix,boolean impaired){
  ByteArrayOutputStream x=new ByteArrayOutputStream();
  byte[] head={(byte)2,(byte)0xb0,0,(byte)(sid>>8),(byte)sid,(byte)0xc1,0,0,(byte)0xe1,0,(byte)0xf0,0};
  x.writeBytes(head);byte[] video={0x1b,(byte)0xe1,0,(byte)0xf0,0};x.writeBytes(video);
  byte[] main={0xf,(byte)0xe1,1,(byte)0xf0,6,0xa,4,'c','e','s',0};x.writeBytes(main);
  byte[] desc={0xf,(byte)0xe1,2,(byte)0xf0,10,0xa,4,'c','e','s',(byte)(impaired?3:0),0x7f,2,6,(byte)(mix==1?0x84:0x04)};x.writeBytes(desc);
  byte[] b=x.toByteArray();int n=b.length-3+4;b[1]=(byte)(0xb0|(n>>8));b[2]=(byte)n;
  int crc=-1;for(byte v:b){crc^=(v&255)<<24;for(int i=0;i<8;i++)crc=(crc&0x80000000)!=0?(crc<<1)^0x04c11db7:crc<<1;}
  x.reset();x.writeBytes(b);x.write(crc>>24);x.write(crc>>16);x.write(crc>>8);x.write(crc);return x.toByteArray();
 }
 @Test public void actualMixTypeDependentNotMain(){var m=TransportAudio.parse(pmt(274,0,true),274);assertEquals(TransportAudio.Kind.DEPENDENT,m.get(258));assertNull(m.get(257));}
 @Test public void completeBroadcastADNotDependent(){assertEquals(TransportAudio.Kind.COMPLETE_AD,TransportAudio.parse(pmt(274,1,true),274).get(258));}
 @Test public void badCrcAndWrongSidNeverAttributed(){byte[] p=pmt(274,0,true);assertNull(TransportAudio.parse(p,275));p[10]^=1;assertNull(TransportAudio.parse(p,274));}
 @Test public void acceptsFragmentedTsAndMapsActualPid(){byte[] p=pmt(274,0,true),ts=new byte[188];java.util.Arrays.fill(ts,(byte)0xff);ts[0]=0x47;ts[1]=0x50;ts[2]=0;ts[3]=0x10;ts[4]=0;System.arraycopy(p,0,ts,5,p.length);java.util.concurrent.atomic.AtomicReference<Map<Integer,TransportAudio.Kind>> out=new java.util.concurrent.atomic.AtomicReference<>();TransportAudio parser=new TransportAudio(274,out::set);parser.accept(ts,0,50);parser.accept(ts,50,138);assertEquals(TransportAudio.Kind.DEPENDENT,out.get().get(258));assertEquals(258,TransportAudio.trackPid("274/258"));assertEquals(-1,TransportAudio.trackPid("unknown"));}
}
