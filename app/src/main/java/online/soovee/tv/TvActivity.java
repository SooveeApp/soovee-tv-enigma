package online.soovee.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.media.tv.TvContentRating;
import android.media.tv.TvContract;
import android.media.tv.TvInputManager;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.IOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The picture with the {@link Stage} over it. The tuner is opened only while a channel plays. */
public class TvActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final long PAGE = 1500, HUSH = 300, INFO = 5000, TYPING = 1500, SETTLE = 5000, SETTLE_PLAYING = 30_000, MINUTE = 60_000;
    private static final String LAST = "last", FAVOURITES = "favourites", WEB_READ = "web_read", WEB_TRIED = "web_tried";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor(), internet = Executors.newSingleThreadExecutor();
    /** Only on the reader's thread. */
    private GuideMemory memory, webGuide;
    private boolean waiting, resume, held;
    private final ContentObserver changes = new ContentObserver(main) {
        @Override
        public void onChange(boolean self) {
            // A scan or a multiplex being read reports hundreds of changes: one reading for all of them, and a rare
            // one while watching, when the TV has enough to do.
            if (waiting) return;
            waiting = true;
            main.postDelayed(reload, stage.playing() == null ? SETTLE : SETTLE_PLAYING);
        }
    };
    private final Runnable reload = this::load, minute = this::everyMinute, tune = this::tune, numbered = this::numbered;
    private final Runnable hideInfo = this::hideInfo, page = this::page, hush = this::hush;
    private SharedPreferences saved;
    private Stage stage;
    private StageView view;
    private FrameLayout root;
    private TvView tv;
    private HbbtvView web;
    private boolean silent, silence;
    /** The key held down in the page: its release belongs there too, even when the page has just closed. */
    private int inPage = -1;
    private int[] place = {0, 0, 1280, 720};
    private List<Channel> all = new ArrayList<>();
    private long asked, tuned;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        saved = getSharedPreferences("tv", MODE_PRIVATE);
        // Debug builds only, for ADB: am start … --ez look true lets the Mac see into the station's page.
        if (BuildConfig.DEBUG && getIntent().getBooleanExtra("look", false)) WebView.setWebContentsDebuggingEnabled(true);
        stage = new Stage(new Words(getString(R.string.channels), getString(R.string.guide), getString(R.string.radios),
                getString(R.string.favourites), getString(R.string.all_channels), getString(R.string.next_programme),
                getString(R.string.no_programme), getString(R.string.running), getString(R.string.tracks),
                getString(R.string.loading), getString(R.string.side_all), getString(R.string.side_favourites)), ZoneId.systemDefault());
        root = new FrameLayout(this);
        view = new StageView(this, stage);
        view.setTranslationZ(2);
        root.addView(view, new FrameLayout.LayoutParams(MATCH, MATCH));
        backdrop();
        setContentView(root);
        view.requestFocus();
        if (!Catalog.allowed(this)) requestPermissions(new String[]{Catalog.LISTINGS}, 1);
    }

    @Override
    protected void onStart() {
        super.onStart();
        resume = true;
        if (Catalog.allowed(this)) follow();
    }

    /** Reads everything and keeps up with it: a new scan, a new channel, the guide coming in while watching. */
    private void follow() {
        getContentResolver().unregisterContentObserver(changes);
        getContentResolver().registerContentObserver(TvContract.Channels.CONTENT_URI, true, changes);
        getContentResolver().registerContentObserver(TvContract.Programs.CONTENT_URI, true, changes);
        main.removeCallbacks(minute);
        main.postDelayed(minute, MINUTE);
        load();
    }

    private void everyMinute() {
        view.invalidate();
        publicGuide();
        main.postDelayed(minute, MINUTE);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (Catalog.allowed(this)) follow();
        else Toast.makeText(this, R.string.no_permission, Toast.LENGTH_LONG).show();
    }

    private void load() {
        waiting = false;
        Context app = getApplicationContext();
        reader.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            long now = System.currentTimeMillis();
            if (memory == null) memory = GuideFile.read(app, GuideFile.AIRED, now);
            if (webGuide == null) webGuide = GuideFile.read(app, GuideFile.WEB, now);
            List<Channel> found = new ArrayList<>();
            try {
                found = Names.tidy(Channel.aired(Channel.offered(Catalog.channels(app))));
            } catch (RuntimeException refused) {
                Events.add("channels refused: " + refused);
            }
            List<Channel> tidy = found;
            Map<String, List<Programme>> kept = known(tidy);
            main.post(() -> show(tidy, kept));
            boolean learnt = false;
            try {
                Map<Long, List<Programme>> read = Catalog.guides(app, now);
                for (Channel channel : tidy) learnt |= memory.learn(channel.key(), read.getOrDefault(channel.id(), List.of()), now);
            } catch (RuntimeException refused) {
                Events.add("guide refused: " + refused);
            }
            if (!learnt) return;
            GuideFile.write(app, GuideFile.AIRED, memory);
            Map<String, List<Programme>> read = known(tidy);
            main.post(() -> {
                stage.guides(read);
                view.invalidate();
            });
        });
    }

    /** On the reader's thread: the broadcast guide with the public one in its gaps. */
    private Map<String, List<Programme>> known(List<Channel> channels) {
        Map<String, List<Programme>> known = new HashMap<>();
        for (Channel channel : channels) known.put(channel.key(), GuideMemory.fill(memory.of(channel.key()), webGuide.of(Names.slug(channel.name()))));
        return known;
    }

    /** Once a day and only with the app open: nothing of ours runs behind the TV's back. */
    private void publicGuide() {
        long now = System.currentTimeMillis();
        if (!WebGuide.on() || all.isEmpty() || !WebGuide.due(saved.getLong(WEB_READ, 0), saved.getLong(WEB_TRIED, 0), now)) return;
        saved.edit().putLong(WEB_TRIED, now).apply();
        Set<String> wanted = new HashSet<>();
        for (Channel channel : all) wanted.add(Names.slug(channel.name()));
        Context app = getApplicationContext();
        internet.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                GuideMemory read = WebGuide.download(wanted, now);
                Events.add("public guide: " + read.all().size() + " channels after " + (System.currentTimeMillis() - now) + " ms");
                if (read.all().isEmpty() || !GuideFile.write(app, GuideFile.WEB, read)) return;
                saved.edit().putLong(WEB_READ, now).apply();
                reader.execute(() -> webGuide = read);
                main.post(this::load);
            } catch (IOException | RuntimeException failed) {
                Events.add("public guide failed: " + failed);
            }
        });
    }

    private void show(List<Channel> found, Map<String, List<Programme>> guides) {
        all = found;
        stage.guides(guides);
        stage.channels(found, chosen());
        view.invalidate();
        if (saved.getLong(WEB_READ, 0) == 0) publicGuide();
        if (found.isEmpty()) Toast.makeText(this, R.string.no_channels, Toast.LENGTH_LONG).show();
        // Like any television: it comes on with the channel watched last.
        int last = Channel.find(found, saved.getString(LAST, ""));
        if (resume && last >= 0 && stage.playing() == null) play(found.get(last));
        resume = false;
    }

    private List<String> chosen() {
        return Favourites.read(saved.getString(FAVOURITES, null));
    }

    // Watching

    /** The panel answers the key at once; the tuner follows, and quick presses in a row wait for the last one. */
    private void play(Channel channel) {
        resume = false;
        leavePage();
        stage.play(channel);
        backdrop();
        info();
        main.removeCallbacks(tune);
        long now = SystemClock.uptimeMillis();
        long wait = Zapping.pause(now - asked);
        asked = now;
        if (wait == 0) tune();
        else main.postDelayed(tune, wait);
    }

    private void tune() {
        Channel channel = stage.playing();
        if (channel == null) return;
        if (tv == null) {
            tv = new TvView(this);
            place = new int[]{0, 0, 1280, 720};
            tv.setFocusable(false);
            tv.setCallback(new Answers());
            root.addView(tv, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        silent = silence = false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        saved.edit().putString(LAST, channel.key()).apply();
        Uri uri = TvContract.buildChannelUri(channel.id());
        tuned = SystemClock.uptimeMillis();
        Events.add("tune " + channel.number() + " " + channel.name());
        try {
            tv.tune(channel.inputId(), uri);
        } catch (RuntimeException refused) {
            Events.add("tune refused: " + refused);
            say(getString(R.string.unavailable, String.valueOf(refused.getMessage())));
        }
    }

    /** Lets the tuner go, so the TV's own app can have it at once. */
    private void stop() {
        main.removeCallbacks(tune);
        main.removeCallbacks(hideInfo);
        main.removeCallbacks(numbered);
        stage.stopped();
        closePage();
        if (tv != null) {
            tv.reset();
            root.removeView(tv);
            tv = null;
            Events.add("stopped");
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        backdrop();
        view.invalidate();
    }

    // The station's page

    /** Once the picture is there, so that the page never slows changing channels down. */
    private void page() {
        Channel channel = stage.playing();
        String address = channel == null ? null : Hbbtv.page(channel);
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
    }

    /** The channel goes, the browser stays for the next one. */
    private void leavePage() {
        main.removeCallbacks(page);
        if (web != null) web.leave();
        main.removeCallbacks(hush);
    }

    private void closePage() {
        main.removeCallbacks(page);
        main.removeCallbacks(hush);
        if (web == null) return;
        root.removeView(web);
        web.destroy();
        web = null;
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
            if (tv == null || Arrays.equals(place, new int[]{x, y, width, height})) return;
            place = new int[]{x, y, width, height};
            boolean whole = x == 0 && y == 0 && width == 1280 && height == 720;
            float scale = root.getWidth() / 1280f;
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(whole ? MATCH : Math.round(width * scale), whole ? MATCH : Math.round(height * scale));
            at.leftMargin = Math.round(x * scale);
            at.topMargin = Math.round(y * scale);
            tv.setLayoutParams(at);
            // A page has its background behind the small picture too, so there the picture has to be on top.
            tv.setTranslationZ(whole ? 0 : 1);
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
            picture(0, 0, 1280, 720);
            closePage();
            suspend(false);
        }
    }

    /** Behind the pages and radios; over the picture nothing. */
    private void backdrop() {
        Channel playing = stage.playing();
        if (playing == null || playing.kind() == Channel.Kind.RADIO) view.setBackgroundResource(R.drawable.backdrop);
        else view.setBackground(null);
    }

    private void info() {
        view.invalidate();
        main.removeCallbacks(hideInfo);
        main.postDelayed(hideInfo, INFO);
    }

    private void hideInfo() {
        stage.hideInfo();
        view.invalidate();
    }

    private void say(String what) {
        stage.note(what);
        info();
    }

    // Keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode(), digit = Keys.digit(code);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (tv != null && web != null && toPage(event, code)) return true;
        if (tv != null && Keys.session(code)) return tv.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
        if (digit >= 0) {
            if (down && event.getRepeatCount() == 0) {
                stage.digit(digit);
                view.invalidate();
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

    /** What the page asked for goes to it. Channel keys never do, and holding Back always leads out of it. */
    private boolean toPage(KeyEvent event, int key) {
        int code = Hbbtv.code(key);
        boolean list = stage.over() == Stage.Over.LIST;
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (!down && inPage != key || down && (list || !web.wants(code))) return false;
        inPage = down ? key : -1;
        if (code == Hbbtv.BACK && event.getRepeatCount() > 0) {
            if (event.isLongPress()) web.restart();
            return true;
        }
        if (stage.over() == Stage.Over.INFO) hideInfo();
        web.key(down, code);
        return true;
    }

    private void act(Stage.Act act) {
        switch (act.what()) {
            case PLAY: play(act.channel()); break;
            case STOP: stop(); break;
            case EXIT: finish(); break;
            case MENU: menu(act.channel()); break;
            case TRACKS: tracks(); break;
            default:
                if (stage.over() == Stage.Over.INFO) info();
        }
        view.invalidate();
    }

    private void numbered() {
        Channel channel = stage.typed();
        view.invalidate();
        if (channel != null) play(channel);
    }

    private void menu(Channel channel) {
        List<String> now = new ArrayList<>();
        for (Channel one : Favourites.of(Channel.of(all, Channel.Kind.TV), chosen())) now.add(one.key());
        boolean radio = channel.kind() == Channel.Kind.RADIO;
        List<String> names = new ArrayList<>();
        if (!radio) names.add(getString(now.contains(channel.key()) ? R.string.unfavourite : R.string.favourite));
        names.add(getString(R.string.open_original));
        new AlertDialog.Builder(this).setTitle(channel.name()).setItems(names.toArray(new String[0]), (dialog, which) -> {
            if (which == 0 && !radio) {
                List<String> next = Favourites.toggle(Channel.of(all, Channel.Kind.TV), chosen(), channel.key());
                saved.edit().putString(FAVOURITES, Favourites.save(next)).apply();
                stage.channels(all, next);
                view.invalidate();
            } else handOver(channel);
        }).show();
    }

    private void handOver(Channel channel) {
        stop();
        try {
            startActivity(Catalog.handOver(channel.id()));
            Events.add("handed over " + channel.id());
        } catch (ActivityNotFoundException | SecurityException refused) {
            Events.add("hand over refused: " + refused);
            Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show();
        }
    }

    /** The sound and subtitles the channel sends right now. */
    private void tracks() {
        if (tv == null) return;
        List<String> names = new ArrayList<>();
        List<Runnable> picks = new ArrayList<>();
        for (int type : new int[]{TvTrackInfo.TYPE_AUDIO, TvTrackInfo.TYPE_SUBTITLE}) {
            List<TvTrackInfo> tracks = tv.getTracks(type);
            if (tracks == null) continue;
            String selected = tv.getSelectedTrack(type);
            List<Tracks.Track> facts = new ArrayList<>();
            for (TvTrackInfo track : tracks) facts.add(facts(track));
            List<String> called = Tracks.names(facts, new Tracks.Words(getString(type == TvTrackInfo.TYPE_AUDIO ? R.string.sound : R.string.subtitles),
                    getString(R.string.original_sound), getString(R.string.several_languages), getString(R.string.described),
                    getString(R.string.hearing)), getResources().getConfiguration().getLocales().get(0));
            for (TvTrackInfo track : tracks) {
                names.add((track.getId().equals(selected) ? "●  " : "○  ") + called.get(tracks.indexOf(track)));
                picks.add(() -> {
                    if (type == TvTrackInfo.TYPE_SUBTITLE) tv.setCaptionEnabled(true);
                    tv.selectTrack(type, track.getId());
                });
            }
            if (type == TvTrackInfo.TYPE_SUBTITLE && !tracks.isEmpty()) {
                names.add((selected == null ? "●  " : "○  ") + getString(R.string.subtitles_off));
                picks.add(() -> {
                    tv.selectTrack(type, null);
                    tv.setCaptionEnabled(false);
                });
            }
        }
        if (names.isEmpty()) {
            say(getString(R.string.no_tracks));
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.tracks).setItems(names.toArray(new String[0]), (dialog, which) -> {
            if (tv != null) picks.get(which).run();
        }).show();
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
        reader.shutdownNow();
        internet.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final class Answers extends TvView.TvInputCallback {
        @Override public void onConnectionFailed(String input) { failed("connection failed"); }
        @Override public void onDisconnected(String input) { failed("disconnected"); }
        @Override public void onVideoSizeChanged(String input, int width, int height) { Events.add("size " + width + "x" + height); }
        @Override public void onTrackSelected(String input, int type, String track) { Events.add("track selected " + type + " " + track); }

        @Override
        public void onVideoAvailable(String input) {
            Events.add("video available after " + (SystemClock.uptimeMillis() - tuned) + " ms");
            Channel channel = stage.playing();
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
            if (!passing) say(getString(R.string.unavailable, String.valueOf(reason)));
        }

        @Override
        public void onContentBlocked(String input, TvContentRating rating) {
            Events.add("content blocked " + rating.flattenToString());
            say(getString(R.string.blocked));
        }

        private void failed(String what) {
            Events.add(what);
            if (silent) return;
            say(getString(R.string.unavailable, what));
        }
    }
}
