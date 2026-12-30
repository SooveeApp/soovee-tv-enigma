package online.soovee.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Draws the {@link NetworkStage} over the picture. One view, no list items to build: cheap for the TV's slow processor. */
final class NetworkStageView extends View implements Paper {
    private final NetworkStage stage;
    private final Typeface font;
    private final Map<Integer, TextPaint> pens = new HashMap<>();
    private final Map<Integer, LinearGradient> shades = new HashMap<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF spot = new RectF();
    /** Null for a channel without one, so that it is looked for only once. */
    private final NetworkLogos logos;
    private Canvas canvas;

    NetworkStageView(Context context, NetworkStage stage, NetworkLogos logos) {
        super(context);
        this.stage = stage;
        this.logos=logos;
        font = context.getResources().getFont(R.font.manrope);
        edge.setStyle(Paint.Style.STROKE);
        setFocusable(true);
    }

    @Override
    protected void onDraw(Canvas target) {
        canvas = target;
        boolean more = stage.move();
        target.save();
        target.scale(getWidth() / 960f, getHeight() / 540f);
        stage.draw(this, System.currentTimeMillis());
        target.restore();
        if (more) postInvalidateOnAnimation();
    }

    @Override
    public void box(float x, float y, float w, float h, float round, int color, int line, float thick) {
        fill.setShader(null);
        fill.setColor(color);
        canvas.drawRoundRect(x, y, x + w, y + h, round, round, fill);
        if (thick <= 0) return;
        edge.setColor(line);
        edge.setStrokeWidth(thick);
        float in = thick / 2;
        canvas.drawRoundRect(x + in, y + in, x + w - in, y + h - in, round - in, round - in, edge);
    }

    @Override
    public void shade(float x, float y, float w, float h, float round, int color) {
        fill.setColor(0xFFFFFFFF);
        // Made once per colour for a unit square and moved into place: nothing to collect while scrolling.
        LinearGradient shade = shades.computeIfAbsent(color,
                c -> new LinearGradient(0, 0, 1, 1, c, c & 0x00FFFFFF | 0x99000000, Shader.TileMode.CLAMP));
        android.graphics.Matrix place = new android.graphics.Matrix();
        place.setScale(w, h);
        place.postTranslate(x, y);
        shade.setLocalMatrix(place);
        fill.setShader(shade);
        canvas.drawRoundRect(x, y, x + w, y + h, round, round, fill);
    }

    private final LinearGradient videoScrim=new LinearGradient(0,0,0,1,new int[]{0x0005090D,0xD405090D,0xFA05090D},new float[]{0f,.53f,1f},Shader.TileMode.CLAMP);
    private final android.graphics.Matrix scrimMatrix=new android.graphics.Matrix();
    @Override public void scrim(float x,float y,float w,float h){
        scrimMatrix.setScale(w,h);scrimMatrix.postTranslate(x,y);videoScrim.setLocalMatrix(scrimMatrix);
        fill.setColor(0xFFFFFFFF);fill.setShader(videoScrim);canvas.drawRect(x,y,x+w,y+h,fill);fill.setShader(null);
    }
    private final LinearGradient headerScrim=new LinearGradient(0,0,0,1,0xB005090D,0x0005090D,Shader.TileMode.CLAMP);
    @Override public void topScrim(float x,float y,float w,float h){
        scrimMatrix.setScale(w,h);scrimMatrix.postTranslate(x,y);headerScrim.setLocalMatrix(scrimMatrix);
        fill.setColor(0xFFFFFFFF);fill.setShader(headerScrim);canvas.drawRect(x,y,x+w,y+h,fill);fill.setShader(null);
    }
    private TextPaint pen(int weight, float size) {
        TextPaint pen = pens.computeIfAbsent(weight, w -> {
            TextPaint made = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            made.setTypeface(font);
            made.setFontVariationSettings("'wght' " + w);
            return made;
        });
        pen.setTextSize(size);
        return pen;
    }

    @Override
    public void text(String text, float x, float baseline, float size, int weight, int color, float max) {
        TextPaint pen = pen(weight, size);
        pen.setColor(color);
        String shown = max > 0 ? TextUtils.ellipsize(text, pen, max, TextUtils.TruncateAt.END).toString() : text;
        canvas.drawText(shown, x, baseline, pen);
    }

    @Override
    public float width(String text, float size, int weight) {
        return pen(weight, size).measureText(text);
    }

    @Override public float logo(String name) { Bitmap b=logos.get(name);return b==null?0:(float)b.getWidth()/b.getHeight(); }
    @Override public int ground(String name) { return logos.ground(name); }
    @Override public void picture(String name,float x,float y,float w,float h) {Bitmap b=logos.get(name);if(b==null)return;spot.set(x,y,x+w,y+h);canvas.drawBitmap(b,null,spot,smooth); }

    @Override
    public void clip(float x, float y, float w, float h) {
        canvas.save();
        canvas.clipRect(x, y, x + w, y + h);
    }

    @Override
    public void unclip() {
        canvas.restore();
    }
}
