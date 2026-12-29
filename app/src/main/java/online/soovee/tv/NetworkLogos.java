package online.soovee.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Session-only bounded receiver picons (full service reference) and the logos you add to assets/logos. */
final class NetworkLogos {
    private final Context context;
    private final LruCache<String,Bitmap> images=new LruCache<String,Bitmap>(4*1024*1024){
        @Override protected int sizeOf(String key,Bitmap image){return image.getByteCount();}
    };
    private final Map<String,String> names=new HashMap<>();
    private final Set<String> missing=new HashSet<>();
    NetworkLogos(Context context){this.context=context;}
    static String slug(String name){return Names.region(Names.clean(name))!=null?"ct1":Names.slug(Names.clean(name));}
    void reset(java.util.List<Channel> channels,String receiver){
        images.evictAll();missing.clear();names.clear();
        for(Channel c:channels)names.put(c.key(),slug(c.name()));
    }
    void receiver(String key,Bitmap image){if(image!=null&&names.containsKey(key))images.put(key,image);}
    Bitmap get(String key){
        Bitmap b=images.get(key);if(b!=null)return b;
        String slug=names.get(key);if(slug==null||missing.contains(slug))return null;
        String local="local:"+slug;b=images.get(local);if(b!=null)return b;
        try(InputStream s=context.getAssets().open("logos/"+slug+".png")){b=BitmapFactory.decodeStream(s);if(b!=null)images.put(local,b);else missing.add(slug);return b;}
        catch(Exception e){missing.add(slug);return null;}
    }
    static Bitmap decode(byte[] bytes){
        if(bytes==null||bytes.length<24)return null;
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        if(o.outWidth<=0||o.outHeight<=0||o.outWidth>1024||o.outHeight>1024||!"image/png".equals(o.outMimeType))return null;
        o.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(o.outWidth,o.outHeight)/256));o.inJustDecodeBounds=false;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
    }
}
