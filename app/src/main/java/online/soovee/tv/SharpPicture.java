package online.soovee.tv;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Between the decoder and the screen: makes Full HD of 960 × 540 with a tiny network taught what
 * such pictures lose, on scenes made of broadcasts, tables and captions. Small enough for the graphics chip of a projector to keep up with fifty pictures a second.
 */
final class SharpPicture implements SurfaceHolder.Callback {
    enum Mode { OFF, ON, HALF }

    static final int WIDTH = 1920, HEIGHT = 1080;
    /** A picture later than this is left out: two more are waiting behind it already. */
    private static final long LATE = 40_000_000;
    private static final long WATCH = 10_000;

    /** The nine places around a point come from here, so that the chip can fetch them ahead. */
    private static final String VERTEX = "attribute vec2 at;uniform vec2 scale,offset,texel;varying highp vec2 uv,a,b,c,d,e,f,g,h;varying highp float x;"
            + "void main(){uv=offset+vec2(at.x*.5+.5,.5-at.y*.5)*scale;vec2 r=vec2(texel.x,0.),n=vec2(0.,texel.y);"
            + "a=uv-r-n;b=uv-n;c=uv+r-n;d=uv-r;e=uv+r;f=uv-r+n;g=uv+n;h=uv+r+n;x=at.x*.5+.5;gl_Position=vec4(at,0.,1.);}";
    private static final String AROUND = "precision mediump float;varying highp vec2 uv,a,b,c,d,e,f,g,h;uniform sampler2D tex;";
    private static final String[] PLACES = {"a", "b", "c", "d", "uv", "e", "f", "g", "h"};
    /** The decoder's picture as an ordinary texture, with the brightness ready in the fourth part. */
    private static final String COPY = "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float;varying highp vec2 uv;uniform samplerExternalOES tex;"
            + "void main(){vec3 c=texture2D(tex,uv).rgb;gl_FragColor=vec4(c,dot(c,vec3(.2126,.7152,.0722)));}";
    /** The picture enlarged softly, and to each of the four points made of one what the network says is missing. */
    private static final String JOIN = "precision mediump float;varying highp vec2 uv;varying highp float x;"
            + "uniform sampler2D tex,missing;uniform highp vec2 size;uniform float half_;"
            + "void main(){vec3 c=texture2D(tex,uv).rgb;vec4 m=texture2D(missing,uv);highp vec2 q=fract(uv*size);"
            + "vec2 t=q.x<.5?m.xz:m.yw;float add=(q.y<.5?t.x:t.y)-.50196;"
            + "gl_FragColor=vec4(c+(x<half_?0.:add)+(abs(x-half_)<.0008?1.:0.),1.);}";

    /** The first layer: four features of the brightness in 3 × 3 points. */
    static String features() {
        StringBuilder text = new StringBuilder(AROUND + "void main(){vec4 s=" + vec(SharpNet.B1, 0) + ";");
        for (int i = 0; i < 9; i++) text.append("s+=texture2D(tex,").append(PLACES[i]).append(").a*").append(vec(SharpNet.W1, i * 4)).append(';');
        return text + "gl_FragColor=s;}";
    }

    /** The second layer: four better features from the first ones in 3 × 3 points. */
    static String again() {
        return layer(SharpNet.W2, SharpNet.B2, "", new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8});
    }

    /** The last layer: from the features in a cross of five points what is missing in the four points of the enlarged picture. */
    static String missing() {
        return layer(SharpNet.W3, SharpNet.B3, "+.50196", new int[]{1, 3, 4, 5, 7});
    }

    private static String layer(float[] weights, float[] base, String more, int[] where) {
        StringBuilder text = new StringBuilder(AROUND + "void main(){vec4 s=" + vec(base, 0) + more + ";");
        for (int i : where) {
            text.append("s+=mat4(");
            for (int k = 0; k < 4; k++) text.append(k == 0 ? "" : ",").append(vec(weights, i * 16 + k * 4));
            text.append(")*texture2D(tex,").append(PLACES[i]).append(");");
        }
        return text + "gl_FragColor=s;}";
    }

    private static String vec(float[] from, int at) {
        return String.format(java.util.Locale.ROOT, "vec4(%.5f,%.5f,%.5f,%.5f)", from[at], from[at + 1], from[at + 2], from[at + 3]);
    }

    /** The network has learnt to make four points of one, for 960 × 540. Full HD has nothing missing and is left alone. */
    static boolean helps(int width, int height) {
        return width * 2 == WIDTH && height * 2 == HEIGHT;
    }

    private final SurfaceView target;
    private final Consumer<Surface> ready;
    private final Consumer<String> failed;
    private final HandlerThread thread = new HandlerThread("picture", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
    private final Handler gl, main = new Handler(Looper.getMainLooper());
    private final float[] matrix = new float[16];
    private volatile Mode mode;
    private volatile int width = 960, height = 540;
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLConfig config;
    private EGLSurface window = EGL14.EGL_NO_SURFACE, none = EGL14.EGL_NO_SURFACE;
    private SurfaceTexture texture;
    private Surface input;
    private final int[] names = new int[5], frames = new int[4];
    private int[] layers = {};
    private int copy, features, again, missing, join, shown, skipped, slow;
    private long since;
    private boolean released;

    SharpPicture(SurfaceView target, Mode mode, Consumer<Surface> ready, Consumer<String> failed) {
        this.target = target;
        this.mode = mode;
        this.ready = ready;
        this.failed = failed;
        thread.start();
        gl = new Handler(thread.getLooper());
        SurfaceHolder holder = target.getHolder();
        holder.addCallback(this);
        holder.setFixedSize(WIDTH, HEIGHT);
        if (holder.getSurface() != null && holder.getSurface().isValid()) surfaceCreated(holder);
    }

    void mode(Mode wanted) {
        mode = wanted;
    }

    void size(int w, int h) {
        if (w <= 0 || h <= 0) return;
        width = w;
        height = h;
    }

    /** Pictures the player itself had to leave out while drawing goes through here. */
    void dropped(int count) {
        gl.post(() -> skipped += count);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        Surface surface = holder.getSurface();
        gl.post(() -> attach(surface));
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) { }

    /** The screen's surface must not be drawn to once this returns. */
    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        await(this::detach);
    }

    /** Gives the surface back, so that the decoder can draw to it by itself again. */
    void release() {
        target.getHolder().removeCallback(this);
        await(this::end);
        thread.quitSafely();
        target.getHolder().setSizeFromLayout();
    }

    private void await(Runnable what) {
        CountDownLatch done = new CountDownLatch(1);
        if (!gl.post(() -> {
            try {
                what.run();
            } finally {
                done.countDown();
            }
        })) return;
        try {
            done.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    // On the picture's own thread

    private void attach(Surface surface) {
        if (released || !surface.isValid()) return;
        try {
            if (context == EGL14.EGL_NO_CONTEXT) begin();
            detach();
            window = EGL14.eglCreateWindowSurface(display, config, surface, new int[]{EGL14.EGL_NONE}, 0);
            if (window == null || window == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("window " + EGL14.eglGetError());
            current(window);
            if (texture == null) source();
            Surface made = input;
            main.post(() -> ready.accept(made));
        } catch (RuntimeException broken) {
            fail(broken.getMessage());
        }
    }

    private void begin() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2], count = new int[1];
        EGLConfig[] found = new EGLConfig[1];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)
                || !EGL14.eglChooseConfig(display, new int[]{EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE}, 0, found, 0, 1, count, 0) || count[0] == 0) throw new IllegalStateException("no EGL");
        config = found[0];
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        none = EGL14.eglCreatePbufferSurface(display, config, new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (context == EGL14.EGL_NO_CONTEXT || none == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("no context");
    }

    private void current(EGLSurface surface) {
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw new IllegalStateException("current " + EGL14.eglGetError());
    }

    private void source() {
        copy = program(COPY);
        features = program(features());
        again = program(again());
        missing = program(missing());
        join = program(JOIN);
        FloatBuffer corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        corners.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        GLES20.glEnableVertexAttribArray(0);
        // Kept by the graphics chip: memory of the app could be cleared away while still being drawn from.
        int[] buffer = new int[1];
        GLES20.glGenBuffers(1, buffer, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 32, corners, GLES20.GL_STATIC_DRAW);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, 0);
        // The picture, the three layers, and the last one the decoder's.
        GLES20.glGenTextures(5, names, 0);
        GLES20.glGenFramebuffers(4, frames, 0);
        for (int i = 0; i < 5; i++) {
            int kind = i == 4 ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES : GLES20.GL_TEXTURE_2D, filter = i == 0 || i == 4 ? GLES20.GL_LINEAR : GLES20.GL_NEAREST;
            GLES20.glBindTexture(kind, names[i]);
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, filter);
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, filter);
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        }
        texture = new SurfaceTexture(names[4]);
        texture.setOnFrameAvailableListener(ignored -> draw(), gl);
        input = new Surface(texture);
    }

    private static int program(String fragment) {
        int program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fragment));
        GLES20.glBindAttribLocation(program, 0, "at");
        GLES20.glLinkProgram(program);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
        return program;
    }

    private static int shader(int kind, String text) {
        int shader = GLES20.glCreateShader(kind);
        GLES20.glShaderSource(shader, text);
        GLES20.glCompileShader(shader);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(shader));
        return shader;
    }

    private void draw() {
        if (released || texture == null) return;
        try {
            long begun = System.nanoTime();
            texture.updateTexImage();
            long updated = System.nanoTime(), late = begun - texture.getTimestamp();
            if (window == EGL14.EGL_NO_SURFACE) return;
            // Pictures the decoder wrote over before their turn came are lost as well.
            skipped += lost(texture.getTimestamp() - last);
            last = texture.getTimestamp();
            lateness += late;
            updating += updated - begun;
            arrived++;
            if (late > LATE) {
                skipped++;
            } else {
                texture.getTransformMatrix(matrix);
                enlarge(width, height);
                // The player has said when the picture belongs on the screen; it goes on with it, so sound stays in step.
                EGLExt.eglPresentationTimeANDROID(display, window, texture.getTimestamp());
                if (!EGL14.eglSwapBuffers(display, window)) throw new IllegalStateException("swap " + EGL14.eglGetError());
                drawing += System.nanoTime() - updated;
                shown++;
            }
            watch();
        } catch (RuntimeException broken) {
            fail(broken.getMessage());
        }
    }

    /** How many pictures are missing in the gap; a long one is the reception's, not ours. */
    static int lost(long gap) {
        return gap < 30_000_000 || gap > 200_000_000 ? 0 : (int) Math.round(gap / 20e6) - 1;
    }

    private long last, lateness, updating, drawing;
    private int arrived;
    private boolean settled;

    private void enlarge(int w, int h) {
        if (!Arrays.equals(layers, new int[]{w, h})) {
            layers = new int[]{w, h};
            for (int i = 0; i < 4; i++) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[i]);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frames[i]);
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, names[i], 0);
            }
        }
        // Between the layers the picture is kept with its top first, as the network has learnt it. The decoder's matrix
        // has its beginning at the bottom.
        float sy = -matrix[5], oy = matrix[13] + matrix[5];
        pass(copy, frames[0], w, h, matrix[0], -sy, matrix[12], oy + sy);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[0]);
        pass(features, frames[1], w, h, 1, -1, 0, 1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[1]);
        pass(again, frames[2], w, h, 1, -1, 0, 1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[2]);
        pass(missing, frames[3], w, h, 1, -1, 0, 1);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[3]);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, names[0]);
        pass(join, 0, WIDTH, HEIGHT, 1, 1, 0, 0);
    }

    private void pass(int program, int to, int w, int h, float sx, float sy, float ox, float oy) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, to);
        GLES20.glUseProgram(program);
        GLES20.glViewport(0, 0, w, h);
        // Says that the previous picture need not be loaded back.
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glUniform2f(place(program, "scale"), sx, sy);
        GLES20.glUniform2f(place(program, "offset"), ox, oy);
        GLES20.glUniform2f(place(program, "texel"), 1f / layers[0], 1f / layers[1]);
        GLES20.glUniform2f(place(program, "size"), layers[0], layers[1]);
        GLES20.glUniform1i(place(program, "missing"), 1);
        GLES20.glUniform1f(place(program, "half_"), mode == Mode.HALF ? .5f : -1);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private final java.util.Map<String, Integer> places = new java.util.HashMap<>();

    private int place(int program, String name) {
        return places.computeIfAbsent(program + name, unknown -> GLES20.glGetUniformLocation(program, name));
    }

    private void watch() {
        long now = System.nanoTime() / 1_000_000;
        if (since == 0) since = now;
        if (now - since < WATCH) return;
        int wrong = GLES20.glGetError();
        if (wrong != 0) throw new IllegalStateException("drawing " + wrong);
        Events.add("sharp picture: shown " + shown + ", skipped " + skipped + " in " + (now - since) + " ms, " + width + "x" + height
                + String.format(java.util.Locale.ROOT, ", late %.1f, update %.1f, draw %.1f", lateness / 1e6 / Math.max(1, arrived),
                updating / 1e6 / Math.max(1, arrived), drawing / 1e6 / Math.max(1, shown)));
        lateness = updating = drawing = 0;
        arrived = 0;
        // The first ten seconds are the channel and its page starting.
        slow = settled && tooSlow(shown, skipped) ? slow + 1 : 0;
        settled = true;
        since = now;
        shown = 0;
        skipped = 0;
        if (slow >= 3) fail(Say.it("zařízení nestíhá", "the device cannot keep up"));
    }

    /** More than one picture in fifty lost is seen. */
    static boolean tooSlow(int shown, int skipped) {
        return skipped * 50 > shown + skipped;
    }

    private void fail(String why) {
        if (released) return;
        released = true;
        Events.add("sharp picture off: " + why);
        main.post(() -> failed.accept(why));
    }

    private void detach() {
        if (window == EGL14.EGL_NO_SURFACE) return;
        EGL14.eglMakeCurrent(display, none, none, context);
        EGL14.eglDestroySurface(display, window);
        window = EGL14.EGL_NO_SURFACE;
    }

    private void end() {
        released = true;
        if (display == EGL14.EGL_NO_DISPLAY) return;
        detach();
        if (input != null) input.release();
        if (texture != null) texture.release();
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (none != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, none);
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
        display = EGL14.EGL_NO_DISPLAY;
        texture = null;
        input = null;
    }
}
