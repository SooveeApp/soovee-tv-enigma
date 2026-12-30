package online.soovee.tv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * The browser for the stations' pages, clear above the picture. The page finds a television in it thanks to ORB's
 * scripts and soovee.js (tools/hbbtv, joined in assets/hbbtv); here is only what the page cannot do itself.
 */
@SuppressLint("ViewConstructor")
final class HbbtvView extends WebView {
    interface Television {
        /** Where the picture belongs, on a page of 1280 × 720. */
        void picture(int x, int y, int width, int height);
        /** The page plays something itself and needs the picture and sound of the tuner gone. */
        void suspend(boolean on);
        void gone(String why);
        /** The page wants other keys, or it came or went. */
        default void changed() { }
    }

    private static final int WIDTH = 1280, HEIGHT = 720, TIMEOUT = 15_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Television television;
    private final MakeWay way;
    private volatile String channel = "{}", agent;
    private final Map<String, Boolean> hosts = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean shown, covered;
    private String start;
    private int groups;
    private boolean open, leaving;
    /** A radio has a screen of ours in place of a picture, so its page stays hidden until somebody asks for it. */
    private boolean radio, asked;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    HbbtvView(Context context, Television television) {
        super(context);
        this.television = television;
        way = new MakeWay(television::suspend, new MakeWay.Clock() {
            @Override public void later(Runnable what, long ms) { main.postDelayed(what, ms); }
            @Override public void never(Runnable what) { main.removeCallbacks(what); }
        });
        setBackgroundColor(Color.TRANSPARENT);
        setFocusable(false);
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        WebSettings settings = getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        // Films often come unencrypted, on a page that is encrypted.
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setUseWideViewPort(false);
        settings.setTextZoom(100);
        agent = settings.getUserAgentString() + " HbbTV/1.5.1 (;Soovee;SooveeTV;1;1;)";
        settings.setUserAgentString(agent);
        setWebViewClient(new Client());
        // Without this Android draws a big grey arrow until a film starts.
        setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });
        addJavascriptInterface(new Bridge(), "sooveeTv");
        addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft && right > left) setInitialScale(Math.round((right - left) * 100f / WIDTH));
        });
    }

    boolean open() {
        return open;
    }

    boolean wants(int code) {
        return open && code >= 0 && Hbbtv.wants(groups, code);
    }

    void open(Channel of, String url) {
        try {
            channel = new JSONObject().put("onid", of.network()).put("sid", Hbbtv.service(of)).put("name", Hbbtv.plain(of.name()))
                    .put("majorChannel", major(of.number())).toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        radio = of.kind() == Channel.Kind.RADIO;
        start = url;
        load(url);
    }

    private static int major(String number) {
        try {
            return Integer.parseInt(number.trim().split("[.\\-]")[0]);
        } catch (RuntimeException odd) {
            return 0;
        }
    }

    private void load(String url) {
        open = true;
        leaving = true;
        if (url.equals(start)) asked = false;
        // A radio offers its page only once the page itself wants the red button; some addresses lead to nothing.
        groups = radio ? 0 : Hbbtv.RED;
        show(true);
        loadUrl(url);
        television.changed();
    }

    /** Something of ours lies over the page and it must not show through; it goes on working. */
    void covered(boolean by) {
        if (covered == by) return;
        covered = by;
        show(shown);
    }

    /** Whether the page is in front, so that keys belong to it. */
    boolean seen() {
        return open && (!radio || asked);
    }

    /** Whether there is anything to ask for. */
    boolean offers() {
        return open && (!radio || asked || (groups & Hbbtv.RED) != 0);
    }

    void ask() {
        if (!open) return;
        asked = true;
        show(shown);
        television.changed();
    }

    /** The radio's own menu, from which Back leads to our screen. */
    boolean atRadio() {
        return radio && seen() && Hbbtv.home(getUrl(), start);
    }

    /** Whether the page has been read; until then it knows no keys. */
    boolean ready() {
        return open && !leaving;
    }

    /** Takes the page away and gives the picture back. */
    void leave() {
        if (!open) return;
        open = false;
        groups = 0;
        asked = false;
        stopLoading();
        loadUrl("about:blank");
        whole();
        television.changed();
    }

    /** Another page of the station; closing it leads back to the channel's own. */
    void visit(String url) {
        if (open) load(url);
    }

    /** Out of whatever the page is showing, back to the channel with its red button. */
    void restart() {
        if (open) load(start);
    }

    private void whole() {
        television.picture(0, 0, WIDTH, HEIGHT);
        way.now();
    }

    private void show(boolean on) {
        shown = on;
        setAlpha(on && !covered && seen() ? 1 : 0);
    }

    void key(boolean down, int code) {
        evaluateJavascript("document.sooveeKey&&document.sooveeKey('" + (down ? "keydown" : "keyup") + "'," + code + ")", null);
    }

    /** The tuner's picture is there: a page waiting for the channel may go on. */
    void presenting(Channel of) {
        if (!open) return;
        evaluateJavascript("document.dispatchBridgeEvent&&document.dispatchBridgeEvent('ChannelStatusChanged',{onetId:" + of.network()
                + ",transId:0,servId:" + Hbbtv.service(of) + ",statusCode:-3,permanentError:false})", null);
    }

    /** What the page asks for. It runs on the browser's thread, and a frame inside the page may ask too: nothing here may harm. */
    private final class Bridge {
        @JavascriptInterface
        public String channel() {
            return channel;
        }

        @JavascriptInterface
        public void picture(int x, int y, int width, int height) {
            when(() -> television.picture(x, y, width, height));
        }

        @JavascriptInterface
        public void suspend(boolean on) {
            when(() -> way.suspend(on));
        }

        @JavascriptInterface
        public void keys(int wanted) {
            when(() -> {
                groups = wanted;
                if (radio && asked && !leaving && Hbbtv.waiting(wanted) && Hbbtv.home(getUrl(), start)) {
                    asked = false;
                    HbbtvView.this.show(shown);
                }
                television.changed();
            });
        }

        @JavascriptInterface
        public void show(boolean on) {
            when(() -> HbbtvView.this.show(on));
        }

        @JavascriptInterface
        public void open(String url) {
            when(() -> {
                String address = Hbbtv.broadcast(url) ? start : Hbbtv.address(url);
                if (address != null) load(address);
            });
        }

        /** The page ends itself. After an archive the channel's own page comes back, as on any television. */
        @JavascriptInterface
        public void close() {
            when(() -> {
                if (leaving) return; // it has just opened the next one
                String now = getUrl();
                if (Hbbtv.home(now, start)) leave();
                else load(start);
            });
        }

        private void when(Runnable what) {
            main.post(() -> {
                if (open) what.run();
            });
        }
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (!request.isForMainFrame()) return false;
            String url = request.getUrl().toString(), address = Hbbtv.broadcast(url) ? start : Hbbtv.address(url);
            if (address == null) return true;
            if (address.equals(url)) return false;
            load(address);
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            if (open) whole();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            leaving = false;
            if (open) Events.add("page " + Uri.parse(url).getHost() + Uri.parse(url).getPath());
            else clearHistory();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) lost("page error " + error.getErrorCode());
        }

        /** The page's process died, on a small television mostly for memory. The app must not go with it. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            open = false;
            television.gone(detail.didCrash() ? "page crashed" : "page out of memory");
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (!outside(request.getUrl().getHost())) {
                Events.add("page asked for something at home or unknown");
                if (request.isForMainFrame()) main.post(() -> lost("page not reachable"));
                return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", Map.of(), new ByteArrayInputStream(new byte[0]));
            }
            String path = request.getUrl().getPath();
            if (path != null && path.startsWith(Hbbtv.OURS)) return ours(path.substring(Hbbtv.OURS.length()), request.getUrl());
            String scheme = request.getUrl().getScheme();
            if (!request.isForMainFrame() || !"GET".equals(request.getMethod()) || scheme == null || !scheme.startsWith("http")) return null;
            try {
                return fetch(request);
            } catch (IOException | RuntimeException failed) {
                main.post(() -> lost("page failed " + failed.getClass().getSimpleName()));
                return text("text/html", "");
            }
        }
    }

    /**
     * A page comes from the internet unencrypted and must not reach the receiver or anything else at home, whatever
     * somebody on the way writes into it.
     */
    private boolean outside(String host) {
        if (host == null) return true; // data: and blob:, made by the page itself
        Boolean known = hosts.get(host);
        if (known != null) return known;
        boolean outside = true;
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) outside &= Hbbtv.outside(address);
        } catch (IOException unknown) {
            return false;
        }
        hosts.put(host, outside);
        return outside;
    }

    private void lost(String why) {
        Events.add(why);
        leave();
    }

    private WebResourceResponse ours(String name, Uri asked) {
        try {
            switch (name) {
                case "hbbtv.js":
                case "player.js":
                case "mpegts.js":
                    return new WebResourceResponse("text/javascript", "utf-8", getContext().getAssets().open("hbbtv/" + name));
                case "player":
                    return text("text/html", new String(read(getContext().getAssets().open("hbbtv/player.html")), StandardCharsets.UTF_8)
                            .replace("<head>", "<head><script src=\"" + Hbbtv.OURS + "player.js\"></script>"));
                case "kind":
                    try (Live live = new Live(asked.getQueryParameter("u"))) {
                        return text("text/plain", live.repack ? "ts" : "");
                    }
                case "stream":
                    Live live = new Live(asked.getQueryParameter("u"));
                    if (live.repack) return new WebResourceResponse("video/mp2t", null, live);
                    live.close();
                    return text("text/plain", "");
                default: return text("text/plain", "");
            }
        } catch (IOException | RuntimeException missing) {
            return text("text/plain", "");
        }
    }

    /**
     * A live transport stream for the player's page, as it comes. Nothing else gets through: this way round the
     * browser's own rules must not become a way to read other things.
     */
    private final class Live extends InputStream {
        private static final int BEGINNING = 189, HOPS = 5;
        final boolean repack;
        private final byte[] beginning = new byte[BEGINNING];
        private HttpURLConnection call;
        private InputStream rest;
        private int given;

        Live(String address) throws IOException {
            URL url = new URL(address);
            for (int hop = 0; ; hop++) {
                if (hop > HOPS || Hbbtv.address(url.toString()) == null) throw new IOException("no stream");
                for (InetAddress host : InetAddress.getAllByName(url.getHost())) if (!Hbbtv.outside(host)) throw new IOException("not outside");
                call = (HttpURLConnection) url.openConnection();
                call.setInstanceFollowRedirects(false);
                call.setConnectTimeout(TIMEOUT);
                call.setReadTimeout(TIMEOUT);
                call.setRequestProperty("User-Agent", agent);
                String to = call.getResponseCode() / 100 == 3 ? call.getHeaderField("Location") : null;
                if (to == null) break;
                call.disconnect();
                url = new URL(url, to);
            }
            boolean good = false;
            try {
                if (call.getResponseCode() == 200) {
                    rest = call.getInputStream();
                    int read = 0;
                    for (int n; read < BEGINNING && (n = rest.read(beginning, read, BEGINNING - read)) > 0; ) read += n;
                    good = read == BEGINNING && Hbbtv.transportStream(beginning);
                }
            } finally {
                if (!good) call.disconnect();
            }
            repack = good;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] to, int from, int length) throws IOException {
            if (given == BEGINNING) return rest.read(to, from, length);
            int some = Math.min(length, BEGINNING - given);
            System.arraycopy(beginning, given, to, from, some);
            given += some;
            return some;
        }

        /** The browser takes any other number for the length of the whole. */
        @Override
        public int available() {
            return 0;
        }

        @Override
        public void close() {
            call.disconnect();
        }
    }

    /** The page itself goes through here: the browser would offer its type for saving, and our script has to get in. */
    private WebResourceResponse fetch(WebResourceRequest request) throws IOException {
        String url = request.getUrl().toString();
        HttpURLConnection call = (HttpURLConnection) new URL(url).openConnection();
        try {
            call.setInstanceFollowRedirects(false);
            call.setConnectTimeout(TIMEOUT);
            call.setReadTimeout(TIMEOUT);
            for (Map.Entry<String, String> header : request.getRequestHeaders().entrySet())
                if (!header.getKey().equalsIgnoreCase("Accept-Encoding")) call.setRequestProperty(header.getKey(), header.getValue());
            call.setRequestProperty("User-Agent", agent);
            CookieManager cookies = CookieManager.getInstance();
            String cookie = cookies.getCookie(url);
            if (cookie != null) call.setRequestProperty("Cookie", cookie);
            int code = call.getResponseCode();
            List<String> set = call.getHeaderFields().get("Set-Cookie");
            if (set != null) for (String one : set) cookies.setCookie(url, one);
            String to = call.getHeaderField("Location");
            if (code >= 300 && code < 400 && to != null) // An answer made here cannot send the browser elsewhere by itself.
                return text("text/html", "<script>location.replace(" + JSONObject.quote(new URL(new URL(url), to).toString()) + ")</script>");
            if (code >= 400) throw new IOException("HTTP " + code);
            String type = call.getContentType();
            byte[] body = read(call.getInputStream());
            if (!Hbbtv.page(type)) return new WebResourceResponse(type == null ? "text/plain" : type.split(";")[0].trim(), null, new ByteArrayInputStream(body));
            int at = type.toLowerCase(java.util.Locale.ROOT).indexOf("charset=");
            String charset = at < 0 ? "utf-8" : type.substring(at + 8).split(";")[0].replace("\"", "").trim();
            // Byte for byte, whatever the page is written in.
            String page = Hbbtv.inject(new String(body, StandardCharsets.ISO_8859_1));
            return new WebResourceResponse(Hbbtv.mime(type), charset, new ByteArrayInputStream(page.getBytes(StandardCharsets.ISO_8859_1)));
        } finally {
            call.disconnect();
        }
    }

    private static WebResourceResponse text(String mime, String text) {
        return new WebResourceResponse(mime, "utf-8", new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] read(InputStream from) throws IOException {
        try (InputStream in = from) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] part = new byte[16384];
            for (int n; (n = in.read(part)) > 0; ) all.write(part, 0, n);
            return all.toByteArray();
        }
    }
}
