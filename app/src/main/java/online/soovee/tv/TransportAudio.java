package online.soovee.tv;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Passive bounded PMT parser on the same playback bytes. No additional stream or change to transport. */
final class TransportAudio {
    enum Kind { MAIN, DEPENDENT, COMPLETE_AD, AD_UNKNOWN }
    private final int sid;
    private final Consumer<Map<Integer,Kind>> result;
    private final byte[] packet=new byte[188];
    private int count=0,pid=-1,expected=-1,continuity=-1;
    private final ByteArrayOutputStream section=new ByteArrayOutputStream();
    private boolean done;
    private long total;
    TransportAudio(int sid,Consumer<Map<Integer,Kind>> result){this.sid=sid;this.result=result;}
    void accept(byte[] bytes,int off,int len){
        if(done||total>4*1024*1024)return;total+=len;
        for(int i=off;i<off+len&&!done;i++){
            int b=bytes[i]&255;if(count==0&&b!=0x47)continue;
            packet[count++]=bytes[i];if(count==188){count=0;packet();}
        }
    }
    private void reset(){pid=-1;expected=-1;continuity=-1;section.reset();}
    private void packet(){
        if((packet[1]&0x80)!=0)return;int p=(packet[1]&31)*256+(packet[2]&255);int flags=packet[3]&0x30;if((flags&0x10)==0)return;
        int offset=4;if((flags&0x20)!=0)offset+=1+(packet[4]&255);if(offset>=188)return;
        int cc=packet[3]&15;boolean start=(packet[1]&0x40)!=0;
        if(start){
            int pointer=packet[offset++]&255;
            if(offset+pointer>=188)return;offset+=pointer;
            if((packet[offset]&255)!=2)return;
            reset();pid=p;continuity=cc;
        }else if(p!=pid||cc!=((continuity+1)&15)){if(p==pid)reset();return;}else continuity=cc;
        for(int i=offset;i<188;i++){
            section.write(packet[i]);
            if(section.size()==3){byte[] h=section.toByteArray();expected=3+((h[1]&15)<<8)+(h[2]&255);if(expected<16||expected>4096){reset();return;}}
            if(expected>0&&section.size()==expected){
                byte[] data=section.toByteArray();reset();Map<Integer,Kind> parsed=parse(data,sid);if(parsed!=null){done=true;result.accept(parsed);}return;
            }
        }
    }
    static boolean crc(byte[] data){
        int crc=-1;for(byte b:data){crc^=(b&255)<<24;for(int i=0;i<8;i++)crc=(crc&0x80000000)!=0?(crc<<1)^0x04c11db7:crc<<1;}return crc==0;
    }
    static Map<Integer,Kind> parse(byte[] section,int sid){
        if(section.length<16||(section[0]&255)!=2||(((section[3]&255)<<8)|(section[4]&255))!=sid||!crc(section))return null;
        int end=section.length-4,pos=12+((section[10]&15)<<8)+(section[11]&255);if(pos>end)return null;
        Map<Integer,Kind> map=new LinkedHashMap<>();
        while(pos+5<=end){int stream=section[pos]&255,pid=((section[pos+1]&31)<<8)|(section[pos+2]&255),size=((section[pos+3]&15)<<8)|(section[pos+4]&255);pos+=5;if(pos+size>end)return null;
            boolean impaired=false;Boolean dependent=null;int classification=-1;int stop=pos+size;
            for(int d=pos;d+2<=stop;){int tag=section[d]&255,n=section[d+1]&255,begin=d+2;if(begin+n>stop)return null;
                if(tag==0x0a){for(int k=begin;k+3<begin+n;k+=4)if((section[k+3]&255)==3)impaired=true;}
                if(tag==0x7f&&n>=2&&(section[begin]&255)==6){int f=section[begin+1]&255;dependent=(f&0x80)==0;classification=(f>>2)&31;}
                d=begin+n;
            }
            if(dependent!=null&&dependent)map.put(pid,Kind.DEPENDENT);
            else if(dependent!=null&&!dependent&&(impaired||classification==1))map.put(pid,Kind.COMPLETE_AD);
            else if(impaired)map.put(pid,Kind.AD_UNKNOWN);
            pos=stop;
        }
        return map;
    }
    static int trackPid(String id){if(id==null)return -1;try{String tail=id.substring(id.lastIndexOf('/')+1);int p=Integer.parseInt(tail);return p>=0&&p<=8191?p:-1;}catch(Exception e){return -1;}}
}
