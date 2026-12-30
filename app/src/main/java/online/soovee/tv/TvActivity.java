package online.soovee.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Color;
import android.media.tv.TvContentRating;
import android.media.tv.TvContract;
import android.media.tv.TvInputManager;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.media3.common.util.UnstableApi;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Television from the tuner of the device itself, with the {@link NetworkStage} over it. The tuner is opened only while
 * one of its channels plays; stations of a playlist go through our own player.
 */
@UnstableApi
public class TvActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final long PAGE = 1500, HUSH = 300, INFO = 5000, NOTICE = 6000, TYPING = 1500, SETTLE = 5000, SETTLE_PLAYING = 30_000, MINUTE = 60_000,
            HOLD = 500, VISIT_WAITS = 60_000;
    private static final String LAST = "last", FAVOURITES = "favourites";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor(TvActivity::quiet), pictures = Executors.newFixedThreadPool(2, TvActivity::quiet);
    /** Only on the reader's thread. */
    private GuideMemory memory;
    private boolean waiting, resume, held, asking;
    private final ContentObserver changes = new ContentObserver(main) {
        @Override
        public void onChange(boolean self) {
            // A scan or a multiplex being read reports hundreds of changes: one reading for all of them, and a rare
            // one while watching, when the TV has enough to do.
            if (waiting) return;
            waiting = true;
            main.postDelayed(reload, tv == null ? SETTLE : SETTLE_PLAYING);
        }
    };
    private final Runnable reload = this::load, minute = this::everyMinute, tune = this::tune, numbered = this::numbered;
    private final Runnable hideInfo = this::hideInfo, page = this::page, hush = this::hush, quietAgain = () -> announce(""), pageChanged = this::pageChanged;
    private SharedPreferences saved;
    private NetworkStage stage;
    private NetworkStageView view;
    private NetworkLogos logos;
    private Lineup lineup;
    private Online internet;
    private FrameLayout root;
    private TvView tv;
    private LivePlayer live;
    private View curtain;
    private HbbtvView web;
    private boolean silent, silence, webOk, webHeld;
    /** The key held down in the page: its release belongs there too, even when the page has just closed. */
    private int inPage = -1, released = -1;
    /** Where the station's page wants the picture, of 1280 × 720; null for the whole screen. */
    private int[] wanted;
    private String placed = "", notice = "";
    private List<Channel> aired = new ArrayList<>();
    private boolean listed;
    private Map<String, List<Programme>> guides = Map.of();
    private long asked, tuned;

    /** The guide and the logos may take their time; the picture may not. */
    private static Thread quiet(Runnable work) {
        return new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            work.run();
        }, "quiet");
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        saved = getSharedPreferences("tv", MODE_PRIVATE);
        // Debug builds only, for ADB: am start … --ez look true lets the Mac see into the station's page.
        if (BuildConfig.DEBUG && getIntent().getBooleanExtra("look", false)) WebView.setWebContentsDebuggingEnabled(true);
        Say.czech = List.of("cs", "sk").contains(getResources().getConfiguration().getLocales().get(0).getLanguage());
        stage = new NetworkStage(Words.usual(), ZoneId.systemDefault());
        logos = new NetworkLogos(this);
        root = new FrameLayout(this);
        view = new NetworkStageView(this, stage, logos);
        view.setTranslationZ(2);
        root.addView(view, new FrameLayout.LayoutParams(MATCH, MATCH));
        setContentView(root);
        lineup = new Lineup(this, saved, stage, logos, pictures, new ListHost());
        internet = new Online(this, saved, "tuner", true, new OnlineHost());
        logos.fetch(key -> internet.logo(key, picture -> lineup.logo(key, picture)));
        lineup.restoreView();
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) main.post(() -> {
                placed = "";
                place();
            });
        });
        redraw();
        view.requestFocus();
        if (!Catalog.allowed(this)) {
            asking = true;
            requestPermissions(new String[]{Catalog.LISTINGS}, 1);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        resume = true;
        follow();
    }

    /** Reads everything and keeps up with it: a new scan, a new channel, the guide coming in while watching. */
    private void follow() {
        getContentResolver().unregisterContentObserver(changes);
        if (Catalog.allowed(this)) {
            getContentResolver().registerContentObserver(TvContract.Channels.CONTENT_URI, true, changes);
            getContentResolver().registerContentObserver(TvContract.Programs.CONTENT_URI, true, changes);
        }
        main.removeCallbacks(minute);
        main.postDelayed(minute, MINUTE);
        load();
    }

    private void everyMinute() {
        redraw();
        internet.refresh(false);
        main.postDelayed(minute, MINUTE);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        asking = false;
        follow();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent answer) {
        if (request == Online.PICK) internet.picked(result, answer);
        else super.onActivityResult(request, result, answer);
    }

    private void load() {
        waiting = false;
        Context app = getApplicationContext();
        boolean allowed = Catalog.allowed(this);
        reader.execute(() -> {
            long now = System.currentTimeMillis();
            if (memory == null) memory = GuideFile.read(app, GuideFile.AIRED, now);
            List<Channel> found = new ArrayList<>();
            if (allowed) try {
                found = Names.readable(Channel.aired(Channel.offered(Catalog.channels(app))));
            } catch (RuntimeException refused) {
                Events.add("channels refused: " + refused);
            }
            List<Channel> readable = found;
            Map<String, List<Programme>> kept = memory.all();
            main.post(() -> show(readable, kept));
            if (!allowed) return;
            boolean learnt = false;
            try {
                Map<Long, List<Programme>> read = Catalog.guides(app, now);
                for (Channel channel : readable) learnt |= memory.learn(channel.key(), read.getOrDefault(channel.id(), List.of()), now);
            } catch (RuntimeException refused) {
                Events.add("guide refused: " + refused);
            }
            if (!learnt) return;
            GuideFile.write(app, GuideFile.AIRED, memory);
            Map<String, List<Programme>> read = memory.all();
            main.post(() -> {
                guides = read;
                stage.guides(internet.with(guides));
                redraw();
            });
        });
    }

    private void show(List<Channel> found, Map<String, List<Programme>> kept) {
        boolean others = !keys(found).equals(keys(aired));
        aired = found;
        guides = kept;
        listed = true;
        combine();
        if (others) {
            for (Channel channel : found) pictures.execute(() -> lineup.logo(channel.key(), Catalog.logo(getApplicationContext(), channel.id())));
            internet.guide(false);
        }
    }

    private static List<String> keys(List<Channel> channels) {
        List<String> keys = new ArrayList<>();
        for (Channel one : channels) keys.add(one.key());
        return keys;
    }

    /** What the tuner has and after it the stations of the playlists. */
    private void combine() {
        if (!listed) return;
        List<Channel> all = new ArrayList<>(aired);
        all.addAll(internet.channels());
        lineup.channels(all);
        if (all.isEmpty() && !asking) announce(Catalog.allowed(this) ? Say.it("Televize nemá naladěné kanály. Můžete přidat IPTV playlist v Nastavení.", "The TV has no channels. You can add an IPTV playlist in Settings.")
                : Say.it("Čtení kanálů televize není povolené.", "Reading the TV's channels is not allowed."));
        // Like any television: it comes on with the channel watched last.
        if (!resume || all.isEmpty() || asking) return;
        String last = NetworkCatalogue.followed(List.of(saved.getString(LAST, "")), Map.of(), all).get(0);
        int at = Channel.find(all, last);
        // The playlists are read a moment later than the tuner's channels.
        if (at < 0 && last.startsWith(Channel.ONLINE)) return;
        resume = false;
        if (at >= 0 && stage.current() == null) play(all.get(at));
    }

    private final class ListHost implements Lineup.Host {
        @Override public String scope() { return "tuner"; }
        @Override public String natural() { return Say.it("Pořadí televize", "The TV's order"); }
        @Override public String ownLogos() { return Say.it("Z televize", "From the TV"); }
        @Override public String olderFavourites() { return saved.getString(FAVOURITES, null); }
        @Override public String identity(Channel channel) { return channel.online() ? "IPTV" : NetworkCatalogue.muxLabel(NetworkCatalogue.mux(channel)) + " · SID " + channel.service(); }
        @Override public void open(String title, String sub, List<Menu.Row> rows) { TvActivity.this.open(title, sub, rows); }
        @Override public void announce(String text) { TvActivity.this.announce(text); }
        @Override public void redraw() { TvActivity.this.redraw(); }
        @Override public Map<String, List<Programme>> guides() { return internet == null ? guides : internet.with(guides); }
    }

    private final class OnlineHost implements Online.Host {
        @Override public void changed() { combine(); }
        @Override public void announce(String text) { TvActivity.this.announce(text); }
        @Override public void open(String title, String sub, List<Menu.Row> rows) { TvActivity.this.open(title, sub, rows); }
        @Override public Menu menu() { return stage.menu(); }
        @Override public List<Channel> channels() { return lineup.all(); }
    }

    // Watching

    /** The panel answers the key at once; the picture follows, and quick presses in a row wait for the last one. */
    private void play(Channel channel) {
        resume = false;
        if ((tv != null || live != null) && stage.back(channel)) {
            info();
            main.removeCallbacks(page);
            main.postDelayed(page, PAGE);
            return;
        }
        leavePage();
        if (live != null) {
            live.rest();
            curtain.setVisibility(View.VISIBLE);
        }
        stage.play(channel);
        stage.note(Say.it("Přepínám stanici…", "Changing the station…"));
        info();
        main.removeCallbacks(tune);
        long now = SystemClock.uptimeMillis(), wait = Zapping.pause(now - asked);
        asked = now;
        if (wait == 0) tune();
        else main.postDelayed(tune, wait);
    }

    private void tune() {
        Channel channel = stage.current();
        if (channel == null) return;
        silent = silence = false;
        placed = "";
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saved.edit().putString(LAST, channel.key()).apply();
        if (channel.online()) stream(channel);
        else receive(channel);
        place();
        // Of a radio nothing says that it plays.
        if (channel.kind() == Channel.Kind.RADIO) main.postDelayed(() -> {
            if (channel.equals(stage.current())) clearNote();
        }, 3000);
    }

    private void receive(Channel channel) {
        endStream();
        if (tv == null) {
            tv = new TvView(this);
            tv.setFocusable(false);
            tv.setCallback(new Answers());
            root.addView(tv, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        tuned = SystemClock.uptimeMillis();
        Events.add("tune " + channel.number() + " " + channel.name());
        facts();
        try {
            tv.tune(channel.inputId(), TvContract.buildChannelUri(channel.id()));
        } catch (RuntimeException refused) {
            Events.add("tune refused: " + refused);
            unavailable(String.valueOf(refused.getMessage()));
        }
    }

    private void stream(Channel channel) {
        endTuner();
        Playlist.Station station = internet.station(channel.key());
        if (station == null) {
            unavailable(Say.it("stanice už v playlistu není", "the station is no longer in the playlist"));
            return;
        }
        Feed feed = OnlineFeed.of(channel.key(), station);
        boolean small = !Tile.high(channel.name());
        LivePlayer.Watcher watcher = new LivePlayer.Watcher() {
            private boolean on() { return live != null && stage.current() != null && stage.current().key().equals(channel.key()); }
            @Override public void picture() {
                if (!on()) return;
                curtain.setVisibility(View.GONE);
                clearNote();
            }
            @Override public void facts() { if (on()) TvActivity.this.facts(); }
            @Override public void page(String url) { }
            @Override public void waiting() { if (on()) say(Say.it("Stanice vypadla, zkouším to znovu…", "The station has dropped out, trying again…")); }
            @Override public void lost(boolean decoder, String code) {
                if (on()) unavailable(decoder ? Say.it("tenhle obraz zařízení neumí", "the device cannot decode this") : Say.it("stanice z internetu neodpovídá", "the station does not answer"));
            }
            @Override public void plain(String why) {
                if (!on()) return;
                sharpen(SharpPicture.Mode.OFF);
                say(Say.it("Vylepšení obrazu se vypnulo: ", "The improvement went off: ") + why);
            }
        };
        if (live != null) live.change(feed, small, watcher);
        else {
            live = new LivePlayer(this, feed, false, small, watcher);
            root.addView(live.view, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
            curtain = new View(this);
            root.addView(curtain, 1, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        if (channel.kind() == Channel.Kind.RADIO) curtain.setBackgroundResource(R.drawable.backdrop);
        else curtain.setBackgroundColor(Color.BLACK);
        curtain.setVisibility(View.VISIBLE);
        live.described(saved.getBoolean("described", false));
        live.sharp(channel.kind() == Channel.Kind.TV ? sharpMode() : SharpPicture.Mode.OFF);
        Refresh.television(this);
        facts();
    }

    private void endStream() {
        if (live == null) return;
        live.release();
        root.removeView(live.view);
        root.removeView(curtain);
        live = null;
        curtain = null;
    }

    private void endTuner() {
        if (tv == null) return;
        tv.reset();
        root.removeView(tv);
        tv = null;
        Events.add("tuner let go");
    }

    /** Lets the tuner go, so the TV's own app can have it at once. */
    private void stop() {
        for (Runnable one : new Runnable[]{tune, hideInfo, numbered}) main.removeCallbacks(one);
        if (stage.playing() != null) stage.stopped();
        stage.quiet();
        closePage();
        endTuner();
        endStream();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        redraw();
    }

    /** From the whole screen to the pages; the channel plays on in a corner of them. */
    private void shrink() {
        main.removeCallbacks(hideInfo);
        leavePage();
        // The page may have stopped the tuner for a video of its own.
        if (silent && tv != null) tune();
        redraw();
    }

    /** Puts the picture where our page or the station's wants it. It stays the same one, so nothing stops or starts. */
    private void place() {
        View picture = tv != null ? tv : live != null ? live.view : null;
        Channel on = stage.current();
        float[] small = stage.window();
        boolean black = picture != null && small == null && on != null && on.kind() == Channel.Kind.TV;
        String to = black + java.util.Arrays.toString(small) + java.util.Arrays.toString(wanted) + (picture == null ? 0 : picture.hashCode());
        if (to.equals(placed) || root.getWidth() == 0) return;
        placed = to;
        if (black) root.setBackgroundColor(Color.BLACK);
        else root.setBackgroundResource(R.drawable.backdrop);
        if (picture == null) return;
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(MATCH, MATCH);
        if (small != null) at = at(small[0], small[1], small[2], small[3], 960, 540);
        else if (wanted != null) at = at(wanted[0], wanted[1], wanted[2], wanted[3], 1280, 720);
        picture.setLayoutParams(at);
        // A page has its background behind the small picture too, so there the picture has to be on top.
        picture.setTranslationZ(small == null && wanted != null ? 1 : 0);
        if (curtain != null) curtain.setLayoutParams(new FrameLayout.LayoutParams(at));
    }

    private FrameLayout.LayoutParams at(float x, float y, float w, float h, float wide, float tall) {
        float across = root.getWidth() / wide, down = root.getHeight() / tall;
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Math.round(w * across), Math.round(h * down));
        at.leftMargin = Math.round(x * across);
        at.topMargin = Math.round(y * down);
        return at;
    }

    // The station's page

    /** Once the picture is there, so that the page never slows changing channels down. */
    private void page() {
        Channel channel = stage.playing();
        String address = channel == null ? null : Hbbtv.address(channel, null);
        if (address == null || tv == null || web != null && web.open()) return;
        if (web == null) {
            try {
                web = new HbbtvView(this, new Around());
            } catch (RuntimeException none) { // no browser on this television, or just being updated
                Events.add("no browser: " + none);
                return;
            }
            root.addView(web, 1, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        web.open(channel, address);
        visited();
        facts();
    }

    /** What was chosen under "Živě online" while the channel's own page was not there yet. */
    private String visit = "", visitOn = "";
    private long visitAsked;

    private void onlineRows(List<Menu.Row> rows, String section, Channel channel) {
        List<Hbbtv.Online> there = Hbbtv.online(channel);
        if (there.isEmpty()) return;
        List<String> names = new ArrayList<>();
        for (Hbbtv.Online one : there) names.add(one.name());
        String title = Say.it("Živě online", "Live online");
        rows.add(row(section, title, String.join(", ", names), () -> {
            if (there.size() == 1) {
                goOnline(channel, there.get(0));
                return;
            }
            List<Menu.Row> choice = new ArrayList<>();
            for (Hbbtv.Online one : there) choice.add(row("", one.name(), one.detail(), () -> goOnline(channel, one)));
            open(title, Say.it("Z internetu, ze stránky stanice", "From the internet, on the station's page"), choice);
        }));
    }

    /** The page lies over a channel, so that one plays first; closing the page leads back to it. */
    private void goOnline(Channel channel, Hbbtv.Online one) {
        visit = one.url();
        visitOn = channel.key();
        visitAsked = SystemClock.elapsedRealtime();
        boolean on = stage.playing() != null && stage.playing().key().equals(channel.key());
        if (!on) play(channel);
        else if (web == null || !web.open()) page();
        visited();
    }

    private void visited() {
        if (visit.isEmpty() || web == null || !web.open() || stage.playing() == null) return;
        String url = visit;
        visit = "";
        if (!stage.playing().key().equals(visitOn) || SystemClock.elapsedRealtime() - visitAsked > VISIT_WAITS) return;
        stage.hideInfo();
        web.visit(url);
        redraw();
    }

    /** The channel goes, the browser stays for the next one. */
    private void leavePage() {
        main.removeCallbacks(page);
        main.removeCallbacks(hush);
        if (web != null) web.leave();
        silence = false;
        wanted = null;
        inPage = -1;
        webOk = false;
    }

    private void closePage() {
        main.removeCallbacks(page);
        main.removeCallbacks(hush);
        if (web == null) return;
        root.removeView(web);
        web.destroy();
        web = null;
        inPage = -1;
        webOk = false;
    }

    /** The page plays its own video: the tuner stops, and comes back when the page has finished. */
    private void hush() {
        if (tv == null || silence == silent || stage.playing() == null) return;
        silent = silence;
        Events.add(silent ? "tuner makes way" : "tuner back");
        if (silent) tv.reset();
        else tune();
    }

    private final class Around implements HbbtvView.Television {
        @Override
        public void picture(int x, int y, int width, int height) {
            if (tv == null || stage.behind() != null) return;
            boolean whole = x == 0 && y == 0 && width == 1280 && height == 720;
            wanted = whole ? null : new int[]{x, y, width, height};
            place();
        }

        /** Pages switch this there and back within a moment; only the last word counts. */
        @Override
        public void suspend(boolean on) {
            silence = on;
            main.removeCallbacks(hush);
            main.postDelayed(hush, HUSH);
        }

        @Override
        public void gone(String why) {
            Events.add(why);
            wanted = null;
            closePage();
            suspend(false);
            changed();
        }

        @Override
        public void changed() {
            main.removeCallbacks(pageChanged);
            main.post(pageChanged);
        }
    }

    private void pageChanged() {
        if (stage.playing() != null) facts();
    }

    /** Remotes without coloured keys: holding OK is the red one. */
    private void pressRed() {
        if (web == null || !web.open() || !web.offers()) {
            say(Say.it("Tahle stanice teď HbbTV nenabízí.", "This station offers no HbbTV now."));
            return;
        }
        if (!web.ready()) {
            say(Say.it("Stránka stanice se ještě načítá, zkuste to za chvíli.", "The station's page is still loading, try again in a moment."));
            return;
        }
        web.ask();
        colour(403);
    }

    private void colour(int code) {
        if (web == null || !web.wants(code)) return;
        hideInfo();
        web.key(true, code);
        web.key(false, code);
    }

    // What the screen says

    private void info() {
        redraw();
        main.removeCallbacks(hideInfo);
        main.postDelayed(hideInfo, INFO);
    }

    private void redraw() {
        Channel on = stage.playing();
        // Nothing of the station's page shows through our panels.
        if (web != null) web.covered(on != null && stage.over() != NetworkStage.Over.NONE || stage.menu() != null || stage.about() != null);
        stage.badge(Say.it("Tuner televize", "The TV's tuner"), "", notice);
        if (stage.isSettingsTab()) settings();
        place();
        view.invalidate();
    }

    private void hideInfo() {
        stage.hideInfo();
        redraw();
    }

    private void clearNote() {
        stage.note("");
        info();
    }

    private void say(String what) {
        stage.note(what);
        info();
    }

    private void unavailable(String why) {
        say(Say.it("Bez obrazu: ", "No picture: ") + why);
    }

    /** Over the picture as a note, on the pages at the top. */
    private void announce(String what) {
        main.removeCallbacks(quietAgain);
        notice = what;
        if (!what.isEmpty()) {
            main.postDelayed(quietAgain, NOTICE);
            if (stage.playing() != null) {
                say(what);
                return;
            }
        }
        redraw();
    }

    /** Only what is known: a tuner tells no quality of the signal. */
    private void facts() {
        Channel on = stage.current();
        if (on == null) return;
        String media = "";
        if (live != null) media = live.facts();
        else if (tv != null) {
            List<TvTrackInfo> pictures = tv.getTracks(TvTrackInfo.TYPE_VIDEO);
            String selected = tv.getSelectedTrack(TvTrackInfo.TYPE_VIDEO);
            if (pictures != null) for (TvTrackInfo one : pictures) if (one.getId().equals(selected) && one.getVideoWidth() > 0)
                media = one.getVideoWidth() + "×" + one.getVideoHeight() + (one.getVideoFrameRate() > 0 ? String.format(Locale.ROOT, " · %.0f fps", one.getVideoFrameRate()) : "");
        }
        stage.media(media);
        stage.signal(on.online() ? Say.it("z internetu", "from the internet") : on.type().replace("TYPE_", "").replace('_', '-'));
        boolean page = web != null && web.offers();
        stage.hbbtv(page ? "HbbTV" : "", page);
        redraw();
    }

    // Keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode(), digit = Keys.digit(code);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN, watching = stage.playing() != null;
        if (released == code && !down) {
            released = -1;
            return true;
        }
        if (stage.menu() != null && toMenu(event, code)) return true;
        if (watching && web != null && toPage(event, code)) return true;
        // A coloured key before the page has come says so instead of doing nothing.
        if (code == KeyEvent.KEYCODE_PROG_RED && watching && !stage.busy()) {
            if (down && event.getRepeatCount() == 0) pressRed();
            return true;
        }
        if (tv != null && Keys.session(code)) return tv.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
        if (digit >= 0) {
            if (down && event.getRepeatCount() == 0) {
                stage.digit(digit);
                redraw();
                main.removeCallbacks(numbered);
                main.postDelayed(numbered, TYPING);
            }
            return true;
        }
        Keys.Key key = Keys.of(code);
        if (key == null) return super.dispatchKeyEvent(event);
        if (key == Keys.Key.OK) {
            // Held or not is known only later, so OK acts on release and everything else at once.
            if (down && event.getRepeatCount() == 0) held = false;
            else if (down && !held && event.isLongPress()) {
                held = true;
                act(stage.key(Keys.Key.HOLD, System.currentTimeMillis()));
            } else if (!down && !held && !event.isCanceled()) act(stage.key(Keys.Key.OK, System.currentTimeMillis()));
        } else if (down && (event.getRepeatCount() == 0 || key != Keys.Key.BACK)) {
            act(stage.key(key, System.currentTimeMillis()));
        }
        return true;
    }

    /** An open menu takes everything but the volume and the like. */
    private boolean toMenu(KeyEvent event, int code) {
        Keys.Key key = Keys.of(code);
        if (key == null && Keys.digit(code) < 0 && !Keys.session(code)) return false;
        Menu menu = stage.menu();
        Menu.Row chosen = menu.key(key, event.getAction() == KeyEvent.ACTION_DOWN, event.getRepeatCount());
        if (menu.closed()) stage.menu(null);
        if (chosen != null) chosen.run().run();
        redraw();
        return true;
    }

    private void open(String title, String sub, List<Menu.Row> rows) {
        stage.menu(new Menu(title, sub, Say.it("OK vybrat · Zpět zavřít", "OK choose · Back close"), rows));
        redraw();
    }

    /** What the page asked for goes to it. Channel keys never do, and holding Back always leads out of it. */
    private boolean toPage(KeyEvent event, int key) {
        if (!web.seen()) return false;
        int code = Hbbtv.code(key), repeat = event.getRepeatCount();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (code == Hbbtv.BACK && down && repeat == 0 && !stage.covering() && web.atRadio()) {
            released = key;
            web.restart();
            return true;
        }
        if (code == 13 && (webOk || down && repeat == 0 && web.wants(13) && !stage.covering())) {
            if (down && repeat == 0) {
                webOk = true;
                webHeld = false;
            } else if (down && !webHeld && event.getEventTime() - event.getDownTime() >= HOLD) {
                webHeld = true;
                coloursMenu();
            } else if (!down) {
                webOk = false;
                if (!webHeld && !event.isCanceled()) {
                    web.key(true, 13);
                    web.key(false, 13);
                }
            }
            return true;
        }
        if (!down && inPage != key || down && (stage.covering() || !web.wants(code))) return false;
        inPage = down ? key : -1;
        if (code == Hbbtv.BACK && repeat > 0) {
            if (event.isLongPress()) web.restart();
            return true;
        }
        if (stage.over() == NetworkStage.Over.INFO) hideInfo();
        web.key(down, code);
        return true;
    }

    private void act(NetworkStage.Act act) {
        switch (act.what()) {
            case PLAY: play(act.channel()); break;
            case BROWSE: shrink(); break;
            case EXIT: finish(); break;
            case MENU: channelMenu(act.channel()); break;
            case TRACKS: tracks(); break;
            case MANAGE: stage.homeTab(); break;
            case ORDER: lineup.orderMenu(); break;
            case HBBTV: pressRed(); break;
            case ARRANGED: lineup.arranged(); break;
            case MOVED: lineup.moved(act.channel()); break;
            case VIEW_CHANGED: lineup.keepView(); break;
            default: if (stage.playing() != null && stage.over() == NetworkStage.Over.INFO) info();
        }
        redraw();
    }

    private void numbered() {
        Channel channel = stage.typed();
        redraw();
        if (channel != null) play(channel);
    }

    // Menus

    private static Menu.Row row(String section, String title, String detail, Runnable run) {
        return new Menu.Row(section, title, detail, Menu.Mark.NONE, run);
    }

    private static Menu.Mark mark(boolean chosen) {
        return chosen ? Menu.Mark.CHOSEN : Menu.Mark.OTHER;
    }

    /** The page with everything that can be set. */
    private void settings() {
        String channels = Say.it("KANÁLY", "CHANNELS"), net = Say.it("Z INTERNETU", "FROM THE INTERNET"), device = Say.it("TELEVIZE", "TELEVISION");
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(row(channels, Say.it("Řazení", "Order"), lineup.orderName(), lineup::orderMenu));
        rows.add(row(channels, Say.it("Regionální stanice", "Regional stations"), lineup.regionState(), lineup::regionsMenu));
        rows.add(row(channels, Say.it("Loga stanic", "Logos of stations"), lineup.logoState(), lineup::logosMenu));
        rows.add(row(channels, Say.it("Obnovit seznam", "Read the list again"), Say.it("Po novém ladění televize", "After the TV was tuned again"), () -> {
            announce(Say.it("Načítám kanály z televize…", "Reading the TV's channels…"));
            load();
        }));
        rows.add(row(net, Say.it("IPTV playlisty", "IPTV playlists"), internet.listState(), internet::listsMenu));
        rows.add(row(net, Say.it("Program z internetu", "Guide from the internet"), internet.guideState(), internet::guideMenu));
        rows.add(row(net, Say.it("Vylepšení obrazu", "Picture improvement"), sharpState(), this::pictureMenu));
        rows.add(row(device, Say.it("Původní aplikace televize", "The TV's own app"), Say.it("Ladění a nastavení tuneru", "Tuning and the tuner's settings"), () -> {
            Channel on = stage.current();
            if (on != null && !on.online()) handOver(on);
            else if (!aired.isEmpty()) handOver(aired.get(0));
            else announce(Say.it("Televize nemá naladěné kanály.", "The TV has no channels."));
        }));
        stage.settings(rows, Say.count(aired.size(), "stanice z tuneru", "stanice z tuneru", "stanic z tuneru", "station from the tuner", "stations from the tuner")
                + (internet.channels().isEmpty() ? "" : "  ·  " + internet.channels().size() + " IPTV"));
    }

    private void channelMenu(Channel channel) {
        List<Menu.Row> rows = new ArrayList<>();
        String seen = Say.it("STANICE", "STATION"), list = Say.it("SEZNAM", "LIST");
        rows.add(row(seen, Say.it("Přehrát", "Play"), "", () -> play(channel)));
        rows.add(row(seen, Say.it("O pořadu", "About the programme"), Say.it("Popis a co bude dál", "What it is and what follows"), () -> stage.tell(channel)));
        onlineRows(rows, seen, channel);
        lineup.channelRows(rows, seen, channel);
        if (!channel.online()) rows.add(row(seen, Say.it("Otevřít v původní aplikaci", "Open in the TV's own app"), Say.it("tuner jí uvolním", "lets the tuner go"), () -> handOver(channel)));
        lineup.listRows(rows, list, channel);
        open(channel.name(), "", rows);
    }

    private void handOver(Channel channel) {
        stop();
        try {
            startActivity(Catalog.handOver(channel.id()));
            Events.add("handed over " + channel.id());
        } catch (ActivityNotFoundException | SecurityException refused) {
            Events.add("hand over refused: " + refused);
            announce(Say.it("Tento kanál neotevře žádná jiná aplikace.", "No other app opens this channel."));
        }
    }

    private SharpPicture.Mode sharpMode() {
        try {
            return SharpPicture.Mode.valueOf(saved.getString("sharp", "OFF"));
        } catch (IllegalArgumentException odd) {
            return SharpPicture.Mode.OFF;
        }
    }

    private void sharpen(SharpPicture.Mode mode) {
        saved.edit().putString("sharp", mode.name()).apply();
        if (live != null) live.sharp(mode);
    }

    private String sharpState() {
        return switch (sharpMode()) {
            case OFF -> Say.it("Vypnuto · jen pro IPTV", "Off · only for IPTV");
            case ON -> Say.it("Zapnuto pro IPTV pod Full HD", "On for IPTV below Full HD");
            default -> Say.it("Porovnání vlevo a vpravo", "Left and right compared");
        };
    }

    /** The tuner's picture goes straight to the screen and no app may touch it. */
    private void pictureMenu() {
        String[] names = {Say.it("Vypnuto", "Off"), Say.it("Zapnuto", "On"), Say.it("Porovnání", "Comparison")};
        String[] details = {Say.it("obraz tak, jak přišel", "the picture as it came"), Say.it("dopočítá menší obraz na Full HD", "smaller pictures made Full HD"), Say.it("vlevo původní, vpravo vylepšený", "the original left, the improved right")};
        List<Menu.Row> rows = new ArrayList<>();
        for (SharpPicture.Mode mode : SharpPicture.Mode.values()) rows.add(new Menu.Row("", names[mode.ordinal()], details[mode.ordinal()], mark(sharpMode() == mode), () -> sharpen(mode)));
        open(Say.it("Vylepšení obrazu", "Picture improvement"), Say.it("Pro stanice z internetu; obraz z tuneru kreslí televize sama", "For stations from the internet; the TV draws the tuner's picture itself"), rows);
    }

    /** The sound and subtitles the channel sends right now. */
    private void tracks() {
        List<Menu.Row> rows = new ArrayList<>();
        if (live != null) {
            LiveTracks.rows(rows, live, on -> {
                saved.edit().putBoolean("described", on).apply();
                if (live != null) live.described(on);
            });
            rows.add(row(Say.it("OBRAZ", "PICTURE"), Say.it("Vylepšení obrazu", "Picture improvement"), sharpState(), this::pictureMenu));
        } else if (tv != null) tunerTracks(rows);
        if (stage.playing() != null) onlineRows(rows, "HBBTV", stage.playing());
        colours(rows, Say.it("TLAČÍTKA HBBTV", "HBBTV KEYS"));
        if (rows.isEmpty()) {
            say(Say.it("Kanál teď nenabízí jiný zvuk ani titulky", "The channel offers no other sound or subtitles now"));
            return;
        }
        open(Say.it("Zvuk a titulky", "Sound and subtitles"), stage.playing() == null ? "" : stage.playing().name(), rows);
    }

    private void tunerTracks(List<Menu.Row> rows) {
        for (int type : new int[]{TvTrackInfo.TYPE_AUDIO, TvTrackInfo.TYPE_SUBTITLE}) {
            List<TvTrackInfo> tracks = tv.getTracks(type);
            if (tracks == null || tracks.isEmpty()) continue;
            boolean sound = type == TvTrackInfo.TYPE_AUDIO;
            String selected = tv.getSelectedTrack(type), section = sound ? Say.it("ZVUK", "SOUND") : Say.it("TITULKY", "SUBTITLES");
            List<Tracks.Track> facts = new ArrayList<>();
            for (TvTrackInfo track : tracks) facts.add(facts(track));
            List<String> called = Tracks.names(facts, LiveTracks.words(sound), getResources().getConfiguration().getLocales().get(0));
            if (!sound) rows.add(new Menu.Row(section, Say.it("Bez titulků", "No subtitles"), "", mark(selected == null), () -> {
                if (tv == null) return;
                tv.selectTrack(type, null);
                tv.setCaptionEnabled(false);
            }));
            for (int i = 0; i < tracks.size(); i++) {
                TvTrackInfo track = tracks.get(i);
                // "Čeština, Dolby" in two lines, the language first.
                String[] name = called.get(i).split(", ", 2);
                rows.add(new Menu.Row(section, name[0], name.length > 1 ? name[1] : "", mark(track.getId().equals(selected)), () -> {
                    if (tv == null) return;
                    if (!sound) tv.setCaptionEnabled(true);
                    tv.selectTrack(type, track.getId());
                }));
            }
        }
    }

    /** For a remote without the coloured keys. */
    private void colours(List<Menu.Row> rows, String section) {
        String[] names = {Say.it("Červené", "Red"), Say.it("Zelené", "Green"), Say.it("Žluté", "Yellow"), Say.it("Modré", "Blue")};
        for (int i = 0; i < 4; i++) {
            int code = 403 + i;
            if (web != null && web.wants(code)) rows.add(row(section, names[i], "", () -> {
                if (code == 403) pressRed();
                else colour(code);
            }));
        }
    }

    private void coloursMenu() {
        List<Menu.Row> rows = new ArrayList<>();
        colours(rows, "");
        rows.add(row("", Say.it("Zpět na kanál", "Back to the channel"), Say.it("zavře stránku stanice", "closes the station's page"), () -> {
            if (web != null) web.restart();
        }));
        open(Say.it("Barevná tlačítka", "Coloured keys"), Say.it("Pro stránku stanice", "For the station's page"), rows);
    }

    private static Tracks.Track facts(TvTrackInfo track) {
        boolean sound = track.getType() == TvTrackInfo.TYPE_AUDIO, tells = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
        String language = track.getLanguage() == null ? "" : track.getLanguage();
        String description = track.getDescription() == null ? "" : track.getDescription().toString().trim();
        Map<String, String> extra = new HashMap<>();
        if (track.getExtra() != null) for (String name : track.getExtra().keySet()) extra.put(name, String.valueOf(track.getExtra().get(name)));
        Tracks.Track facts = Tracks.of(language, sound ? track.getAudioChannelCount() : 0, tells && sound && track.isAudioDescription(),
                tells && track.isHardOfHearing(), description, extra);
        // For the report: what this television tells about them.
        Events.add("track " + track.getId() + " " + language + " described " + facts.described() + " hearing " + facts.hearing()
                + " dolby " + facts.dolby() + " text " + description + " " + extra);
        return facts;
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(changes);
        main.removeCallbacks(reload);
        waiting = false;
        main.removeCallbacks(minute);
        stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        lineup.close();
        internet.close();
        reader.shutdownNow();
        pictures.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final class Answers extends TvView.TvInputCallback {
        @Override public void onConnectionFailed(String input) { failed("connection failed"); }
        @Override public void onDisconnected(String input) { failed("disconnected"); }
        @Override public void onVideoSizeChanged(String input, int width, int height) { Events.add("size " + width + "x" + height); }
        @Override public void onTracksChanged(String input, List<TvTrackInfo> tracks) { facts(); }

        @Override
        public void onTrackSelected(String input, int type, String track) {
            Events.add("track selected " + type + " " + track);
            facts();
        }

        @Override
        public void onVideoAvailable(String input) {
            Events.add("video available after " + (SystemClock.uptimeMillis() - tuned) + " ms");
            Channel channel = stage.playing();
            if (stage.current() != null) clearNote();
            facts();
            if (channel == null) return;
            if (web != null && web.open()) web.presenting(channel);
            else {
                main.removeCallbacks(page);
                main.postDelayed(page, PAGE);
            }
        }

        @Override
        public void onVideoUnavailable(String input, int reason) {
            Events.add("video unavailable " + reason);
            boolean passing = silent || reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING
                    || reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING
                    || reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY;
            if (!passing) unavailable(reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL ? Say.it("slabý signál", "weak signal") : String.valueOf(reason));
        }

        @Override
        public void onContentBlocked(String input, TvContentRating rating) {
            Events.add("content blocked " + rating.flattenToString());
            say(Say.it("Zamčeno rodičovským zámkem", "Locked by parental control"));
        }

        private void failed(String what) {
            Events.add(what);
            if (silent) return;
            unavailable(what);
        }
    }
}
