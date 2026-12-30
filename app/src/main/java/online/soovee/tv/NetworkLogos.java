package online.soovee.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.LruCache;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Logos from the source itself, for this session only, those you add to assets/logos, or the set of one look that was asked for. */
final class NetworkLogos {
    private final Context context;
    private final LruCache<String,Bitmap> images=new LruCache<String,Bitmap>(24*1024*1024){
        @Override protected int sizeOf(String key,Bitmap image){return image.getByteCount();}
        @Override protected void entryRemoved(boolean full,String key,Bitmap old,Bitmap next){if(next==null)asked.remove(key);}
    };
    private final Map<String,String> names=new HashMap<>();
    private final Set<String> missing=new HashSet<>();
    private final Set<String> asked=new HashSet<>();
    private final File folder;
    private LogoPack.Use use=LogoPack.Use.RECEIVER;
    NetworkLogos(Context context){this.context=context;folder=new File(context.getFilesDir(),"logo-pack-white");
        // The set before this one had other files under the same names.
        File old=new File(context.getFilesDir(),"logo-pack");File[] files=old.listFiles();if(files!=null)for(File one:files)one.delete();old.delete();
    }
    File folder(){return folder;}
    void use(LogoPack.Use chosen){use=chosen;missing.clear();}
    /** Of the channels there are, those whose logo is in the set. */
    List<String> inPack(){
        List<String> slugs=new ArrayList<>();
        for(String slug:new TreeSet<>(names.values()))if(LogoPack.known().containsKey(slug))slugs.add(slug);
        return slugs;
    }
    List<String> wanted(long now){
        List<String> wanted=inPack();wanted.removeIf(slug->!LogoPack.due(LogoPack.file(folder,slug),now));return wanted;
    }
    void arrived(String slug){missing.remove("pack:"+slug);images.remove("pack:"+slug);}
    int ground(String key){
        String slug=names.get(key);return packed(slug)==null?LogoPack.WHITE:LogoPack.known().get(slug).ground();
    }
    static String slug(String name){String clean=Names.clean(name),station=Names.station(clean);return Names.slug(station!=null?station:clean);}
    /** Another source: nothing of the last one stays. */
    void clear(){images.evictAll();missing.clear();names.clear();asked.clear();}
    void name(List<Channel> channels){missing.clear();names.clear();for(Channel c:channels)names.put(c.key(),slug(c.name()));}
    /** Logos named by a playlist are fetched one by one, as somebody comes to them. */
    interface Fetch{void logo(String key);}
    private Fetch fetch=key->{};
    void fetch(Fetch by){fetch=by;}
    void own(String key,Bitmap image){if(image!=null&&names.containsKey(key))images.put(key,image);}
    Bitmap get(String key){
        if(use==LogoPack.Use.NONE)return null;
        String slug=names.get(key);Bitmap b=packed(slug);if(b!=null)return b;
        b=images.get(key);if(b!=null)return b;
        if(key.startsWith(Channel.ONLINE)&&asked.add(key))fetch.logo(key);
        if(slug==null||missing.contains(slug))return null;
        String local="local:"+slug;b=images.get(local);if(b!=null)return b;
        try(InputStream s=context.getAssets().open("logos/"+slug+".png")){b=BitmapFactory.decodeStream(s);if(b!=null)images.put(local,b);else missing.add(slug);return b;}
        catch(Exception e){missing.add(slug);return null;}
    }
    private Bitmap packed(String slug){
        LogoPack.Logo logo=use!=LogoPack.Use.PACK||slug==null?null:LogoPack.known().get(slug);if(logo==null)return null;
        String name="pack:"+slug;Bitmap b=images.get(name);if(b!=null||missing.contains(name))return b;
        try{b=picture(logo,Files.readAllBytes(LogoPack.file(folder,slug).toPath()));}catch(IOException none){b=null;}
        if(b!=null)images.put(name,b);else missing.add(name);
        return b;
    }
    /** Null for what is no logo we can show. */
    static Bitmap picture(LogoPack.Logo logo,byte[] bytes){
        if(!logo.drawn())return decode(bytes,512);
        try{
            DrawnLogo drawn=DrawnLogo.read(bytes);float scale=Math.min(480/drawn.width,300/drawn.height);
            Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(drawn.width*scale)),Math.max(1,Math.round(drawn.height*scale)),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(b);canvas.scale(scale,scale);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            for(DrawnLogo.Shape shape:drawn.shapes){
                canvas.save();for(DrawnLogo.Shape cut:shape.within())canvas.clipPath(path(cut));
                paint.setColor(shape.color());paint.setShader(shader(shape.gradient()));canvas.drawPath(path(shape),paint);canvas.restore();
            }
            return b;
        }catch(IOException unknown){return null;}
    }
    private static Path path(DrawnLogo.Shape shape){
        Path path=new Path();path.setFillType(shape.evenOdd()?Path.FillType.EVEN_ODD:Path.FillType.WINDING);
        shape.draw(new DrawnLogo.Pen(){
            @Override public void move(float x,float y){path.moveTo(x,y);}
            @Override public void line(float x,float y){path.lineTo(x,y);}
            @Override public void curve(float x1,float y1,float x2,float y2,float x,float y){path.cubicTo(x1,y1,x2,y2,x,y);}
            @Override public void close(){path.close();}
        });
        return path;
    }
    private static Shader shader(DrawnLogo.Gradient g){
        if(g==null)return null;float[] f=g.from(),m=g.by();
        Shader shader=g.round()?new RadialGradient(f[0],f[1],f[2],g.colors(),g.stops(),Shader.TileMode.CLAMP):new LinearGradient(f[0],f[1],f[2],f[3],g.colors(),g.stops(),Shader.TileMode.CLAMP);
        Matrix by=new Matrix();by.setValues(new float[]{m[0],m[2],m[4],m[1],m[3],m[5],0,0,1});shader.setLocalMatrix(by);return shader;
    }
    static Bitmap decode(byte[] bytes){return decode(bytes,256);}
    /** From anywhere on the internet, so of any kind and size; only small ones are ever made. */
    static Bitmap any(byte[] bytes){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        if(o.outWidth<=0||o.outHeight<=0)return null;
        o.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(o.outWidth,o.outHeight)/256));o.inJustDecodeBounds=false;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
    }
    private static Bitmap decode(byte[] bytes,int side){
        if(bytes==null||bytes.length<24)return null;
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
        if(o.outWidth<=0||o.outHeight<=0||o.outWidth>1500||o.outHeight>1500||!"image/png".equals(o.outMimeType))return null;
        o.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(o.outWidth,o.outHeight)/side));o.inJustDecodeBounds=false;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
    }
}
