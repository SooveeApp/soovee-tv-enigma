package online.soovee.tv;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.function.BooleanSupplier;

final class StreamHandoff {
    static final int PREFIX=188*5;
    static final long[] DELAYS={0,350,850,1700};
    interface Attempt<T>{T open()throws IOException;}
    interface Wait{void sleep(long delay)throws InterruptedException;}
    static final class Permanent extends IOException {Permanent(String description){super(description);}}
    static boolean transport(byte[] b,int length){
        for(int start=0;start<188&&start+188*3<length;start++)
            if((b[start]&255)==0x47&&(b[start+188]&255)==0x47&&(b[start+376]&255)==0x47&&(b[start+564]&255)==0x47)return true;
        return false;
    }
    static void check(BooleanSupplier active)throws InterruptedIOException{
        if(!active.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Přepínání zrušeno.");
    }
    static <T>T retry(BooleanSupplier active,Attempt<T> attempt,Wait wait)throws IOException{
        IOException failure=null;
        for(long delay:DELAYS){
            check(active);
            if(delay>0)try{wait.sleep(delay);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("Přepínání zrušeno.");}
            check(active);
            try{return attempt.open();}catch(Permanent e){throw e;}catch(IOException e){failure=e;}
        }
        check(active);
        throw new IOException("Tuner ani po opakování neposlal platný DVB stream.",failure);
    }
}
