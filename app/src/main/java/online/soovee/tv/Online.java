package online.soovee.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.AtomicFile;
import android.widget.EditText;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Playlists and guides from the addresses somebody has entered. Kept in the app's own files, so that the channels are
 * there at once after a start; read again once a day, and only while the app is open.
 */
final class Online {
    interface Host {
        /** Other channels, or another guide. */
        void changed();
        void announce(String text);
        void open(String title, String sub, List<Menu.Row> rows);
        Menu menu();
        /** Everything there is a guide wanted for. */
        List<Channel> channels();
    }

    static final int PICK = 71;
    private static final int LIST = 40 << 20, REDIRECTS = 6;
    private static final long GUIDE = 1500L << 20;

    private final Activity activity;
    private final SharedPreferences saved;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor(run -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        run.run();
    }, "online"));
    private final List<OnlineList> lists;
    private final Map<String, Playlist> read = new HashMap<>();
    /** What was wrong the last time, by the list. */
    private final Map<String, String> wrong = new HashMap<>();
    private Map<String, Playlist.Station> stations = new LinkedHashMap<>();
    private List<Channel> channels = List.of();
    private GuideMemory guide = new GuideMemory();
    private final String guides;
    private final boolean usually;
    private boolean picking, guiding, once, closed;

    /**
     * @param scope   the tuner and the receiver have a guide each
     * @param usually whether the guide the app was built with is on until somebody decides
     */
    Online(Activity activity, SharedPreferences saved, String scope, boolean usually, Host host) {
        this.usually = usually;
        guides = "guide-online-" + scope + ".tsv";
        this.activity = activity;
        this.saved = saved;
        this.host = host;
        lists = OnlineList.read(saved.getString("online", ""));
        List<OnlineList> known = List.copyOf(lists);
        work.execute(() -> {
            GuideMemory kept = GuideFile.read(activity.getApplicationContext(), guides, System.currentTimeMillis());
            Map<String, Playlist> found = new HashMap<>();
            for (OnlineList one : known) if (!one.guide()) try {
                found.put(one.id(), Playlist.read(file(one).readFully(), one.address()));
            } catch (IOException none) {
                Events.add("a playlist is not here yet");
            }
            post(() -> {
                guide = kept;
                found.forEach(read::putIfAbsent);
                compose();
                refresh(false);
            });
        });
    }

    void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
        work.shutdownNow();
        pictures.shutdownNow();
    }

    private void post(Runnable what) {
        main.post(() -> {
            if (!closed) what.run();
        });
    }

    private AtomicFile file(OnlineList one) {
        File folder = new File(activity.getFilesDir(), "online");
        folder.mkdirs();
        return new AtomicFile(new File(folder, one.id() + ".list"));
    }

    // What there is

    List<Channel> channels() {
        return channels;
    }

    Playlist.Station station(String key) {
        return stations.get(key);
    }

    /** The guide of the source itself with this one in its gaps. */
    Map<String, List<Programme>> with(Map<String, List<Programme>> own) {
        Map<String, List<Programme>> all = new HashMap<>(own);
        guide.all().forEach((key, web) -> all.put(key, GuideMemory.fill(all.getOrDefault(key, List.of()), web)));
        return all;
    }

    private void compose() {
        stations = new LinkedHashMap<>();
        for (OnlineList one : lists) if (read.containsKey(one.id())) stations.putAll(one.keyed(read.get(one.id()).stations));
        channels = OnlineList.channels(stations);
        host.changed();
    }

    private void keep() {
        saved.edit().putString("online", OnlineList.save(lists)).apply();
    }

    // Reading

    /** Once a day; what is missing or was asked for at once. */
    void refresh(boolean now) {
        long time = System.currentTimeMillis();
        for (OnlineList one : List.copyOf(lists)) {
            if (one.guide()) continue;
            if (now || WebGuide.due(saved.getLong("online-read-" + one.id(), 0), saved.getLong("online-tried-" + one.id(), 0), time)) load(one, false);
        }
        guide(now);
    }

    private void load(OnlineList one, boolean fresh) {
        long time = System.currentTimeMillis();
        saved.edit().putLong("online-tried-" + one.id(), time).apply();
        work.execute(() -> {
            try {
                byte[] data;
                try (Answer in = get(one.address())) {
                    data = Unpack.all(in.body, LIST);
                }
                Playlist list = Playlist.read(data, one.address());
                AtomicFile file = file(one);
                FileOutputStream out = file.startWrite();
                try {
                    out.write(data);
                    file.finishWrite(out);
                } catch (IOException full) {
                    file.failWrite(out);
                    throw full;
                }
                Events.add("playlist: " + list.stations.size() + " stations");
                post(() -> {
                    if (!lists.stream().anyMatch(l -> l.id().equals(one.id()))) return;
                    saved.edit().putLong("online-read-" + one.id(), time).apply();
                    wrong.remove(one.id());
                    read.put(one.id(), list);
                    compose();
                    if (fresh) {
                        host.announce(Say.it("Playlist přidán · ", "Playlist added · ") + stations(list.stations.size()));
                        if (OnlineList.groups(list.stations).size() > 1 && list.stations.size() > OnlineList.LONG) groups(one, null, 0);
                    }
                    if (fresh) guide(true);
                });
            } catch (IOException | RuntimeException failed) {
                failed(one, failed, true, fresh);
            }
        });
    }

    private void failed(OnlineList one, Exception why, boolean its, boolean asked) {
        // Never the address: it may hold a password.
        Events.add("online source failed: " + why.getClass().getSimpleName());
        String text = why.getMessage() == null || why instanceof java.net.UnknownHostException || why instanceof java.net.SocketException || why instanceof java.net.SocketTimeoutException
                ? Say.it("Adresa neodpovídá.", "The address does not answer.") : why instanceof RuntimeException ? Say.it("Soubor se nepodařilo přečíst.", "The file could not be read.") : why.getMessage();
        post(() -> {
            if (its) wrong.put(one.id(), text);
            if (asked) host.announce(one.name() + ": " + text);
        });
    }

    private static final class Answer implements AutoCloseable {
        final InputStream body;
        private final HttpURLConnection call;

        Answer(InputStream body, HttpURLConnection call) {
            this.body = body;
            this.call = call;
        }

        @Override
        public void close() throws IOException {
            body.close();
            if (call != null) call.disconnect();
        }
    }

    private Answer get(String address) throws IOException {
        if (address.startsWith("content:")) {
            InputStream in = activity.getContentResolver().openInputStream(Uri.parse(address));
            if (in == null) throw new IOException(Say.it("Soubor už tu není.", "The file is gone."));
            return new Answer(in, null);
        }
        URL url = new URL(address);
        // Java does not follow a redirect from http to https by itself.
        for (int i = 0; i < REDIRECTS; i++) {
            if (!url.getProtocol().matches("https?")) break;
            HttpURLConnection call = (HttpURLConnection) url.openConnection();
            call.setInstanceFollowRedirects(false);
            call.setConnectTimeout(20_000);
            call.setReadTimeout(30_000);
            call.setRequestProperty("User-Agent", "Mozilla/5.0");
            call.setRequestProperty("Accept-Encoding", "identity");
            // Only for the server it was written for.
            if (i == 0 && url.getUserInfo() != null) call.setRequestProperty("Authorization",
                    "Basic " + Base64.getEncoder().encodeToString(Uri.decode(url.getUserInfo()).getBytes(StandardCharsets.UTF_8)));
            int code = call.getResponseCode();
            if (code == 200) return new Answer(call.getInputStream(), call);
            String to = call.getHeaderField("Location");
            call.disconnect();
            if (code < 300 || code >= 400 || to == null) throw new IOException(code == 401 || code == 403
                    ? Say.it("Server přístup odmítl (", "The server refused (") + code + ")." : Say.it("Server odpověděl chybou ", "The server answered with error ") + code + ".");
            url = new URL(url, to);
        }
        throw new IOException(Say.it("Adresa nikam nevede.", "The address leads nowhere."));
    }

    /** Own addresses first, then those the playlists name themselves, then the one the app was built with. */
    private Map<String, OnlineList> guides() {
        Map<String, OnlineList> all = new LinkedHashMap<>();
        for (OnlineList one : lists) if (one.guide()) all.put(one.address(), one);
        for (OnlineList one : lists) if (read.containsKey(one.id())) for (String address : read.get(one.id()).guides) all.putIfAbsent(address, one);
        if (usual()) all.putIfAbsent(WebGuide.ADDRESS, new OnlineList("usual", true, OnlineList.name(WebGuide.ADDRESS), WebGuide.ADDRESS, null));
        return all;
    }

    private boolean usual() {
        return WebGuide.on() && saved.getBoolean("online-usual", usually);
    }

    /** Where the guide comes from has changed, or other channels want one. */
    void guide(boolean now) {
        long time = System.currentTimeMillis();
        Map<String, OnlineList> from = guides();
        List<Channel> all = host.channels();
        if (guiding) once |= now;
        if (guiding || from.isEmpty() || all.isEmpty()) return;
        if (!now && !WebGuide.due(saved.getLong("online-guide-read", 0), saved.getLong("online-guide-tried", 0), time)) return;
        saved.edit().putLong("online-guide-tried", time).apply();
        XmlGuide.Wanted wanted = new XmlGuide.Wanted();
        Set<String> there = new LinkedHashSet<>();
        for (Channel one : all) {
            Playlist.Station station = stations.get(one.key());
            wanted.add(one.key(), one.name(), station == null ? "" : station.guideId());
            there.add(one.key());
        }
        guiding = true;
        work.execute(() -> {
            Map<String, List<Programme>> whole = new HashMap<>();
            boolean any = false;
            for (var one : from.entrySet()) {
                try (Answer in = get(one.getKey()); InputStream xml = Unpack.open(in.body, GUIDE)) {
                    XmlGuide.read(xml, wanted, time).forEach((key, list) -> whole.merge(key, list, GuideMemory::fill));
                    any = true;
                    post(() -> wrong.remove(one.getValue().id()));
                } catch (IOException | RuntimeException failed) {
                    failed(one.getValue(), failed, one.getValue().guide(), now);
                }
            }
            GuideMemory fresh = new GuideMemory();
            whole.forEach((key, list) -> fresh.learn(key, GuideMemory.fill(List.of(), list), time));
            boolean kept = any && GuideFile.write(activity.getApplicationContext(), guides, fresh);
            Events.add("online guide: " + whole.size() + " of " + there.size() + " channels");
            post(() -> {
                guiding = false;
                if (once) {
                    once = false;
                    guide(true);
                }
                if (!kept) return;
                saved.edit().putLong("online-guide-read", time).apply();
                guide = fresh;
                host.changed();
            });
        });
    }

    // Logos the playlists name

    private final ExecutorService pictures = Executors.newFixedThreadPool(2, run -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        run.run();
    }, "logos"));

    void logo(String key, Consumer<Bitmap> to) {
        Playlist.Station station = stations.get(key);
        if (station == null || !station.logo().matches("(?i)https?://.+")) return;
        File kept = new File(new File(activity.getCacheDir(), "online-logos"), Integer.toHexString(station.logo().hashCode()) + Integer.toHexString(station.logo().length()));
        pictures.execute(() -> {
            try {
                byte[] data;
                if (kept.isFile()) data = Files.readAllBytes(kept.toPath());
                else {
                    try (Answer in = get(station.logo())) {
                        data = Unpack.all(in.body, 3 << 20);
                    }
                    kept.getParentFile().mkdirs();
                    Files.write(kept.toPath(), data);
                }
                Bitmap picture = NetworkLogos.any(data);
                if (picture != null) post(() -> to.accept(picture));
            } catch (IOException | RuntimeException none) {
                // The coloured tile with the name stays.
            }
        });
    }

    // Settings

    private static Menu.Row row(String section, String title, String detail, Menu.Mark mark, Runnable run) {
        return new Menu.Row(section, title, detail, mark, run);
    }

    private static String stations(int n) {
        return Say.count(n, "stanice", "stanice", "stanic", "station", "stations");
    }

    String listState() {
        long own = lists.stream().filter(l -> !l.guide()).count();
        return own == 0 ? Say.it("Přidat playlist z internetu", "Add a playlist") : stations(channels.size());
    }

    String guideState() {
        int from = guides().size();
        return guiding ? Say.it("Načítám…", "Reading…") : from == 0 ? Say.it("Přidat adresu XMLTV", "Add an XMLTV address")
                : Say.count(guide.all().size(), "kanál má program", "kanály mají program", "kanálů má program", "channel has a guide", "channels have a guide");
    }

    void listsMenu() {
        List<Menu.Row> rows = new ArrayList<>();
        String add = Say.it("PŘIDAT", "ADD"), own = Say.it("PŘIDANÉ", "ADDED");
        for (OnlineList one : lists) if (!one.guide()) rows.add(row(own, one.name(), wrong.getOrDefault(one.id(), read.containsKey(one.id())
                ? stations(one.keyed(read.get(one.id()).stations).size()) + (one.groups() == null ? "" : Say.it(" z ", " of ") + read.get(one.id()).stations.size()) : Say.it("načítám…", "reading…")), Menu.Mark.NONE, () -> listMenu(one)));
        rows.add(row(add, Say.it("Zadat adresu", "Enter an address"), "M3U, M3U8, XSPF, PLS, JSON, Enigma2", Menu.Mark.NONE, () -> ask(false)));
        rows.add(row(add, Say.it("Vybrat soubor", "Pick a file"), Say.it("z tohoto zařízení nebo USB", "on this device or USB"), Menu.Mark.NONE, () -> pick(false)));
        host.open(Say.it("IPTV playlisty", "IPTV playlists"), Say.it("Stanice z internetu mezi ostatními kanály", "Stations from the internet among the other channels"), rows);
    }

    private void listMenu(OnlineList one) {
        List<Menu.Row> rows = new ArrayList<>();
        if (read.containsKey(one.id()) && OnlineList.groups(read.get(one.id()).stations).size() > 1)
            rows.add(row("", Say.it("Vybrat skupiny", "Choose groups"), one.groups() == null ? Say.it("Ukazují se všechny", "All are shown") : Say.it("Vybráno: ", "Chosen: ") + one.groups().size(), Menu.Mark.NONE, () -> groups(one, null, 0)));
        rows.add(row("", Say.it("Načíst znovu", "Read again"), wrong.getOrDefault(one.id(), Say.it("jinak se obnovuje jednou denně", "otherwise once a day")), Menu.Mark.NONE, () -> {
            host.announce(Say.it("Načítám playlist…", "Reading the playlist…"));
            load(one, true);
        }));
        rows.add(remove(one));
        host.open(one.name(), "", rows);
    }

    private Menu.Row remove(OnlineList one) {
        return row("", Say.it("Odebrat", "Remove"), Say.it("jen z téhle aplikace", "only from this app"), Menu.Mark.NONE, () -> {
            lists.removeIf(l -> l.id().equals(one.id()));
            read.remove(one.id());
            wrong.remove(one.id());
            file(one).delete();
            saved.edit().remove("online-read-" + one.id()).remove("online-tried-" + one.id()).apply();
            keep();
            compose();
            if (one.guide()) relearn();
            host.announce(Say.it("Odebráno.", "Removed."));
        });
    }

    private void relearn() {
        if (guides().isEmpty()) {
            guide = new GuideMemory();
            GuideFile.write(activity.getApplicationContext(), guides, guide);
            host.changed();
        } else guide(true);
    }

    /** Nothing changes until it is confirmed. */
    private void groups(OnlineList list, Set<String> wanted, int at) {
        OnlineList one = lists.stream().filter(l -> l.id().equals(list.id())).findFirst().orElse(null);
        if (one == null || !read.containsKey(one.id())) return;
        Map<String, Integer> all = OnlineList.groups(read.get(one.id()).stations);
        Set<String> chosen = wanted != null ? wanted : new LinkedHashSet<>(one.groups() == null ? all.keySet() : one.groups());
        List<Menu.Row> rows = new ArrayList<>();
        int count = 0;
        for (var group : all.entrySet()) if (chosen.contains(group.getKey())) count += group.getValue();
        int shown = count;
        String done = Say.it("HOTOVO", "DONE"), which = Say.it("SKUPINY", "GROUPS");
        rows.add(row(done, Say.it("Použít výběr", "Use these"), count == 0 ? Say.it("vyberte aspoň jednu", "choose at least one") : stations(count), Menu.Mark.NONE, () -> {
            if (shown == 0) {
                groups(one, chosen, 0);
                return;
            }
            lists.set(lists.indexOf(one), one.with(chosen.containsAll(all.keySet()) ? null : chosen));
            keep();
            compose();
            guide(true);
        }));
        boolean every = chosen.containsAll(all.keySet());
        rows.add(row(done, every ? Say.it("Zrušit všechny", "None") : Say.it("Vybrat všechny", "All"), "", Menu.Mark.NONE, () -> groups(one, every ? new LinkedHashSet<>() : new LinkedHashSet<>(all.keySet()), 1)));
        for (var group : all.entrySet()) {
            int here = rows.size();
            boolean on = chosen.contains(group.getKey());
            rows.add(row(which, group.getKey().isEmpty() ? Say.it("Bez skupiny", "Without a group") : group.getKey(), stations(group.getValue()), on ? Menu.Mark.ON : Menu.Mark.OFF, () -> {
                if (!chosen.remove(group.getKey())) chosen.add(group.getKey());
                groups(one, chosen, here);
            }));
        }
        host.open(Say.it("Které skupiny ukázat?", "Which groups to show?"), one.name(), rows);
        for (int i = 0; i < at; i++) host.menu().key(Keys.Key.DOWN, true, 1);
    }

    void guideMenu() {
        List<Menu.Row> rows = new ArrayList<>();
        String add = Say.it("PŘIDAT", "ADD"), from = Say.it("ODKUD SE BERE", "WHERE IT COMES FROM");
        for (OnlineList one : lists) if (one.guide()) rows.add(row(from, one.name(), wrong.getOrDefault(one.id(), Say.it("OK odebrat", "OK to remove")), Menu.Mark.NONE, () -> host.open(one.name(), "", List.of(remove(one)))));
        for (OnlineList one : lists) if (read.containsKey(one.id())) for (String address : read.get(one.id()).guides)
            rows.add(row(from, OnlineList.name(address), Say.it("uvádí ho playlist ", "named by the playlist ") + one.name(), Menu.Mark.NONE, () -> { }));
        if (WebGuide.on()) rows.add(row(from, OnlineList.name(WebGuide.ADDRESS), Say.it("doplní, co chybí ve vysílání", "fills what the broadcast lacks"), usual() ? Menu.Mark.ON : Menu.Mark.OFF, () -> {
            saved.edit().putBoolean("online-usual", !usual()).apply();
            relearn();
        }));
        rows.add(row(add, Say.it("Zadat adresu", "Enter an address"), "XMLTV: .xml, .xml.gz, .xz, .zip", Menu.Mark.NONE, () -> ask(true)));
        rows.add(row(add, Say.it("Vybrat soubor", "Pick a file"), Say.it("z tohoto zařízení nebo USB", "on this device or USB"), Menu.Mark.NONE, () -> pick(true)));
        if (!guides().isEmpty()) rows.add(row(add, Say.it("Načíst znovu", "Read again"), guideState(), Menu.Mark.NONE, () -> {
            host.announce(Say.it("Načítám program…", "Reading the guide…"));
            guide(true);
        }));
        host.open(Say.it("Program z internetu", "Guide from the internet"), Say.it("Doplní program tam, kde ho vysílání nemá", "Where the broadcast has no guide"), rows);
    }

    private void ask(boolean guide) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setHint(guide ? "http://…/epg.xml.gz" : "http://…/playlist.m3u");
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        int room = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(guide ? Say.it("Adresa programu XMLTV", "Address of an XMLTV guide") : Say.it("Adresa playlistu", "Address of a playlist"))
                .setMessage(Say.it("Adresa zůstane jen v tomto zařízení. Přidávejte jen to, co smíte sledovat.", "The address stays on this device. Add only what you may watch."))
                .setPositiveButton(Say.it("Přidat", "Add"), (d, w) -> add(guide, OnlineList.address(field.getText().toString())))
                .setNegativeButton(Say.it("Zrušit", "Cancel"), null).create();
        dialog.setView(field, room, 0, room, 0);
        dialog.show();
        field.requestFocus();
    }

    private void pick(boolean guide) {
        picking = guide;
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
        } catch (ActivityNotFoundException none) {
            host.announce(Say.it("Toto zařízení neumí vybírat soubory. Zadejte adresu.", "This device cannot pick files. Enter an address."));
        }
    }

    void picked(int result, Intent answer) {
        if (result != Activity.RESULT_OK || answer == null || answer.getData() == null) return;
        try {
            activity.getContentResolver().takePersistableUriPermission(answer.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException once) {
            // Read now and kept; only a later change of the file will not show.
        }
        add(picking, answer.getData().toString());
    }

    private void add(boolean guide, String address) {
        if (address.isEmpty()) {
            host.announce(Say.it("Tohle není adresa.", "That is not an address."));
            return;
        }
        if (lists.stream().anyMatch(l -> l.address().equals(address) && l.guide() == guide)) {
            host.announce(Say.it("Tuhle adresu už máte.", "You already have this address."));
            return;
        }
        OnlineList one = new OnlineList(Long.toString(System.currentTimeMillis(), 36), guide, OnlineList.name(address), address, null);
        lists.add(one);
        keep();
        if (guide) {
            host.announce(Say.it("Načítám program…", "Reading the guide…"));
            guide(true);
        } else {
            host.announce(Say.it("Načítám playlist…", "Reading the playlist…"));
            load(one, true);
        }
    }
}
