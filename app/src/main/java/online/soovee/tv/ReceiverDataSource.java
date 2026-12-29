package online.soovee.tv;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.io.SequenceInputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** One connection per attempt. Reject transient non-TS tuning responses before passing data to Media3. */
@UnstableApi final class ReceiverDataSource extends BaseDataSource {
    private final ReceiverClient client;
    private final BooleanSupplier active;
    private final TransportAudio audio;
    private HttpURLConnection connection;
    private InputStream input;
    private Uri uri;
    private boolean opened;
    ReceiverDataSource(ReceiverClient client,BooleanSupplier active,int sid,java.util.function.Consumer<java.util.Map<Integer,TransportAudio.Kind>> audioConsumer){super(true);this.client=client;this.active=active;this.audio=new TransportAudio(sid,audioConsumer);}
    @Override public long open(DataSpec spec) throws IOException {
        transferInitializing(spec);
        if(spec.position!=0) throw new StreamHandoff.Permanent("Živé vysílání nepodporuje posun.");
        uri=spec.uri;
        StreamHandoff.retry(active,()->{
            try{
                connection=client.connect(URI.create(spec.uri.toString()),true);
                connection.setReadTimeout(3000);connection.setRequestProperty("Connection","close");
                int code=connection.getResponseCode();
                if(code==401||code==403||code>=300&&code<400)throw new StreamHandoff.Permanent("Stream HTTP "+code+" · ověřte přihlášení a adresu.");
                if(code!=200)throw new IOException("Stream HTTP "+code);
                input=connection.getInputStream();
                byte[] prefix=new byte[StreamHandoff.PREFIX];int n=0;long deadline=System.nanoTime()+3500000000L;
                while(n<prefix.length&&System.nanoTime()<deadline){StreamHandoff.check(active);int count=input.read(prefix,n,prefix.length-n);if(count<0)break;if(count==0)continue;n+=count;}
                if(!StreamHandoff.transport(prefix,n))throw new IOException("Přijímač ještě neposílá MPEG-TS.");
                StreamHandoff.check(active);
                input=new Packets(new SequenceInputStream(new ByteArrayInputStream(prefix,0,n),input));
                return true;
            }catch(IOException|RuntimeException e){disconnect();if(e instanceof IOException)throw (IOException)e;throw new IOException("Nelze otevřít stream.",e);}
        },Thread::sleep);
        Events.add("stream open");
        opened=true;transferStarted(spec);return C.LENGTH_UNSET;
    }
    @Override public int read(byte[] b,int offset,int length)throws IOException {
        StreamHandoff.check(active);if(length==0)return 0;int n=input.read(b,offset,length);if(n<0)return C.RESULT_END_OF_INPUT;audio.accept(b,offset,n);bytesTransferred(n);return n;
    }
    @Override public Uri getUri(){return uri;}
    @Override public Map<String,List<String>> getResponseHeaders(){return connection==null?java.util.Collections.emptyMap():connection.getHeaderFields();}
    private void disconnect(){if(connection!=null)connection.disconnect();try{if(input!=null)input.close();}catch(IOException ignored){}finally{input=null;connection=null;}}
    @Override public void close(){disconnect();uri=null;if(opened){opened=false;transferEnded();}}
}
