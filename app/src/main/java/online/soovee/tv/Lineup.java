package online.soovee.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/** The list of channels as somebody wants it, and the menus that change it. The same for a tuner and for a receiver. */
final class Lineup {
    interface Host {
        /** Whose list it is: each receiver has an order of its own. */
        String scope();
        /** What to call the order and the logos of the source. */
        String natural();
        String ownLogos();
        /** The favourites from before there was this class, or null. */
        String olderFavourites();
        /** What tells a regional variant from another. */
        String identity(Channel channel);
        void open(String title, String sub, List<Menu.Row> rows);
        void announce(String text);
        void redraw();
        Map<String, List<Programme>> guides();
    }

    private final Activity activity;
    private final SharedPreferences saved;
    private final NetworkStage stage;
    private final NetworkLogos logos;
    private final Executor quiet;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private List<Channel> all = new ArrayList<>();
    private boolean packComing, closed;
    private int packHere, packAll;

    Lineup(Activity activity, SharedPreferences saved, NetworkStage stage, NetworkLogos logos, Executor quiet, Host host) {
        this.activity = activity;
        this.saved = saved;
        this.stage = stage;
        this.logos = logos;
        this.quiet = quiet;
        this.host = host;
        logos.use(logoUse());
    }

    void close() {
        closed = true;
    }

    String preference(String key) {
        return "network-" + key + "-" + host.scope();
    }

    private List<String> kept(String key) {
        return Favourites.read(saved.getString(preference(key), ""));
    }

    /** Everything the sources offer now, in their order. */
    void channels(List<Channel> found) {
        all = new ArrayList<>(found);
        logos.name(all);
        followNames();
        sync();
        if (logoUse() == LogoPack.Use.PACK) fetchPack();
    }

    List<Channel> all() {
        return all;
    }

    private static Menu.Row row(String section, String title, String detail, Menu.Mark mark, Runnable run) {
        return new Menu.Row(section, title, detail, mark, run);
    }

    private static Menu.Mark mark(boolean chosen) {
        return chosen ? Menu.Mark.CHOSEN : Menu.Mark.OTHER;
    }

    // The order

    NetworkCatalogue.Order order() {
        try {
            return NetworkCatalogue.Order.valueOf(saved.getString(preference("order"), "RECEIVER"));
        } catch (IllegalArgumentException odd) {
            return NetworkCatalogue.Order.RECEIVER;
        }
    }

    List<Channel> ordered() {
        List<Channel> numbered = new ArrayList<>();
        int n = 0;
        for (Channel channel : NetworkCatalogue.ordered(all, order(), kept("custom-order"))) numbered.add(channel.as(Integer.toString(++n), channel.name()));
        return numbered;
    }

    List<String> chosen() {
        String now = saved.getString(preference("favourites"), null), older = now == null ? host.olderFavourites() : null;
        return now != null ? Favourites.read(now) : older == null ? List.of() : NetworkCatalogue.followed(Favourites.read(older), Map.of(), all);
    }

    void toggleFavourite(Channel channel) {
        List<String> next = new ArrayList<>(chosen());
        if (!next.remove(channel.key())) next.add(channel.key());
        saved.edit().putString(preference("favourites"), Favourites.save(next)).apply();
        sync();
    }

    void sync() {
        stage.regions(regions());
        stage.channels(ordered(), chosen());
        stage.guides(host.guides());
        stage.sort(switch (order()) {
            case RECEIVER -> Say.it("původní", "original");
            case MULTIPLEX -> Say.it("multiplexy", "multiplexes");
            case ALPHABET -> "A–Z";
            case CUSTOM -> Say.it("vlastní", "own");
        });
        host.redraw();
    }

    void restoreView() {
        try {
            stage.selection(NetworkStage.View.valueOf(saved.getString(preference("view"), "ALL")), saved.getString(preference("mux"), ""));
        } catch (IllegalArgumentException odd) {
            stage.selection(NetworkStage.View.ALL, "");
        }
    }

    void keepView() {
        saved.edit().putString(preference("view"), stage.view().name()).putString(preference("mux"), stage.muxId()).apply();
    }

    private String[] orders() {
        return new String[]{host.natural(), Say.it("Podle multiplexu", "By multiplex"), Say.it("Abecedně A–Z", "By name A–Z"), Say.it("Vlastní pořadí", "Own order")};
    }

    String orderName() {
        return orders()[order().ordinal()];
    }

    void orderMenu() {
        List<Menu.Row> rows = new ArrayList<>();
        String own = Say.it("SROVNAT PODLE SEBE", "PUT IN ORDER"), whole = Say.it("POŘADÍ V SEZNAMU", "ORDER OF THE LIST");
        String[] details = {"", "MUX 21, 22, 23, 24", "", Say.it("podle toho, jak jste je srovnali", "as you have arranged them")};
        String[] titles = {Say.it("Srovnat kanály", "Arrange channels"), Say.it("Srovnat oblíbené", "Arrange favourites"), Say.it("Srovnat rádia", "Arrange radios")};
        for (NetworkStage.Rows one : List.of(NetworkStage.Rows.MAIN, NetworkStage.Rows.FAVOURITES, NetworkStage.Rows.RADIOS)) {
            int count = listed(one, all).size();
            String title = titles[one.ordinal()];
            if (count > 1) rows.add(row(own, title, Say.it("OK čísluje, podržet OK přesouvá · celkem ", "OK numbers, holding OK moves · ") + count, Menu.Mark.NONE, () -> arrange(one, title)));
        }
        for (NetworkCatalogue.Order one : NetworkCatalogue.Order.values()) rows.add(row(whole, orders()[one.ordinal()], details[one.ordinal()], mark(order() == one), () -> {
            saved.edit().putString(preference("order"), one.name()).apply();
            sync();
        }));
        rows.add(row(whole, Say.it("Vymazat vlastní pořadí", "Forget the own order"), Say.it("Oblíbené a stanice zůstanou", "Favourites and stations stay"), Menu.Mark.NONE, () ->
                new AlertDialog.Builder(activity).setTitle(Say.it("Vymazat uložené vlastní pořadí?", "Forget the order you have made?"))
                        .setMessage(Say.it("Oblíbené a stanice zůstanou beze změny.", "Favourites and stations stay as they are."))
                        .setPositiveButton(Say.it("Vymazat", "Forget"), (x, y) -> {
                            saved.edit().remove(preference("custom-order")).remove(preference("numbered-MAIN")).remove(preference("numbered-RADIOS"))
                                    .putString(preference("order"), "RECEIVER").apply();
                            sync();
                        }).setNegativeButton(Say.it("Zrušit", "Cancel"), null).show()));
        host.open(Say.it("Řazení kanálů", "Order of channels"), "", rows);
    }

    /** All channels with the order somebody made, or as they are shown when there is none yet. */
    private List<Channel> ownOrder() {
        List<String> own = kept("custom-order");
        return own.isEmpty() ? ordered() : NetworkCatalogue.ordered(all, NetworkCatalogue.Order.CUSTOM, own);
    }

    private List<Channel> listed(NetworkStage.Rows rows, List<Channel> all) {
        return switch (rows) {
            case FAVOURITES -> Favourites.of(Channel.of(all, Channel.Kind.TV), chosen());
            case RADIOS -> Channel.of(all, Channel.Kind.RADIO);
            default -> NetworkCatalogue.mainTV(all, regions());
        };
    }

    private void numbered(NetworkStage.Rows rows, List<String> keys) {
        saved.edit().putString(preference("numbered-" + rows), Favourites.save(keys)).apply();
    }

    private void arrange(NetworkStage.Rows rows, String title) {
        // The cards lie as the list is sorted now, by multiplexes for example; the numbers belong to the order somebody made.
        List<Channel> own = listed(rows, ownOrder());
        stage.arrange(new Arranging(title, rows, listed(rows, ordered()), own.subList(0, NetworkCatalogue.numbered(own, kept("numbered-" + rows)))));
        host.redraw();
    }

    void arranged() {
        Arranging cards = stage.arranging();
        List<String> keys = new ArrayList<>();
        for (Channel c : cards.numbered()) keys.add(c.key());
        numbered(cards.rows(), keys);
        keepOrder(cards.rows(), ownOrder(), cards.order());
    }

    private void keepOrder(NetworkStage.Rows rows, List<Channel> all, List<Channel> list) {
        List<String> keys = new ArrayList<>();
        if (rows == NetworkStage.Rows.FAVOURITES) {
            for (Channel c : list) keys.add(c.key());
            saved.edit().putString(preference("favourites"), Favourites.save(NetworkCatalogue.keeping(keys, chosen()))).apply();
        } else {
            keys = rows == NetworkStage.Rows.MAIN ? NetworkCatalogue.main(all, list, regions()) : NetworkCatalogue.within(all, list);
            saved.edit().putString(preference("custom-order"), Favourites.save(NetworkCatalogue.keeping(keys, kept("custom-order")))).putString(preference("order"), "CUSTOM").apply();
        }
        sync();
    }

    /** One channel was carried elsewhere: into the numbered ones it gets a number, out of them it loses it. */
    void moved(Channel channel) {
        NetworkStage.Rows rows = stage.listed();
        List<Channel> list = new ArrayList<>(stage.lifted());
        if (rows != NetworkStage.Rows.MULTIPLEX) {
            // Another order on the screen than the numbered one: those numbers are gone with it.
            List<String> keys = rows != NetworkStage.Rows.FAVOURITES && order() != NetworkCatalogue.Order.CUSTOM ? new ArrayList<>() : kept("numbered-" + rows);
            int count = NetworkCatalogue.numbered(listed(rows, ordered()), keys);
            keys.remove(channel.key());
            if (stage.liftedAt() < count) keys.add(channel.key());
            numbered(rows, keys);
        }
        keepOrder(rows, ordered(), list);
    }

    /** A station that moved to another multiplex has a new address: it is found by its name and keeps its place. */
    private void followNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (String line : kept("names")) {
            String[] parts = line.split("\t", 2);
            if (parts.length == 2) names.put(parts[0], parts[1]);
        }
        SharedPreferences.Editor edit = saved.edit();
        for (String kept : new String[]{"custom-order", "favourites", "numbered-MAIN", "numbered-FAVOURITES", "numbered-RADIOS", "ct1-region", "regions"}) {
            List<String> keys = kept(kept);
            if (!keys.isEmpty()) edit.putString(preference(kept), Favourites.save(NetworkCatalogue.followed(keys, names, all)));
        }
        Regions regions = regions();
        if (!regions.joined().isEmpty()) {
            List<String> now = NetworkCatalogue.followed(new ArrayList<>(regions.joined().keySet()), names, all), lines = new ArrayList<>();
            int i = 0;
            for (String group : regions.joined().values()) lines.add(now.get(i++) + "\t" + group);
            edit.putString(preference("regions-joined"), Favourites.save(lines));
        }
        for (Channel c : all) if (!c.online()) names.put(c.key(), c.name());
        List<String> lines = new ArrayList<>();
        names.forEach((key, name) -> lines.add(key + "\t" + name));
        edit.putString(preference("names"), Favourites.save(lines)).apply();
    }

    // Regional stations

    /** Before other countries had theirs, the choice was only that of ČT1. */
    Regions regions() {
        return Regions.of(Favourites.read(saved.getString(preference("regions"), saved.getString(preference("ct1-region"), ""))), kept("regions-joined"), kept("regions-apart"));
    }

    private void regions(Regions now) {
        saved.edit().putString(preference("regions"), Favourites.save(List.copyOf(now.chosen()))).putString(preference("regions-joined"), Favourites.save(now.lines()))
                .putString(preference("regions-apart"), Favourites.save(List.copyOf(now.apart()))).apply();
        sync();
    }

    private String state(Regions.Group group) {
        Channel picked = regions().picked(group);
        return group.apart() ? Say.it("Všechny zvlášť", "Each on its own") : picked == null ? Say.it("Automaticky · ", "Automatic · ") + Regions.automatic(group).name() : picked.name();
    }

    String regionState() {
        List<Regions.Group> groups = regions().groups(all);
        return groups.isEmpty() ? Say.it("Žádná nemá víc variant", "None has variants") : groups.size() == 1 ? groups.get(0).name() + " · " + state(groups.get(0))
                : groups.stream().map(Regions.Group::name).collect(Collectors.joining(", "));
    }

    void regionsMenu() {
        List<Regions.Group> groups = regions().groups(ordered());
        if (groups.size() == 1) {
            choose(groups.get(0));
            return;
        }
        List<Menu.Row> rows = new ArrayList<>();
        for (Regions.Group group : groups) rows.add(row("", group.name(), state(group), Menu.Mark.NONE, () -> choose(group)));
        if (rows.isEmpty()) rows.add(row("", Say.it("Žádná stanice tu nemá víc variant", "No station here has variants"), Say.it("spojit je jde ručně: podržte OK na kanálu", "join them by hand: hold OK on a channel"), Menu.Mark.NONE, () -> { }));
        host.open(Say.it("Regionální stanice", "Regional stations"), Say.it("Stanice, které vysílají víc variant", "Stations broadcast in several variants"), rows);
    }

    private void choose(Regions.Group group) {
        Regions now = regions();
        Channel picked = now.picked(group);
        List<Menu.Row> rows = new ArrayList<>();
        String which = Say.it("V SEZNAMU SE UKÁŽE", "THE LIST SHOWS"), more = Say.it("DALŠÍ", "MORE");
        rows.add(row(which, Say.it("Automaticky", "Automatic"), Regions.automatic(group).name(), mark(!group.apart() && picked == null), () -> regions(now.apart(group, false).pick(group, null))));
        for (Channel c : group.variants()) rows.add(row(which, c.name(), host.identity(c), mark(!group.apart() && picked != null && picked.key().equals(c.key())), () -> regions(now.apart(group, false).pick(group, c.key()))));
        rows.add(row(which, Say.it("Všechny zvlášť", "Each on its own"), Say.it("každá varianta má svoje místo", "every variant has its place"), mark(group.apart()), () -> regions(now.apart(group, true))));
        if (group.byHand()) rows.add(row(more, Say.it("Zrušit ruční spojení", "Undo the joining"), "", Menu.Mark.NONE, () -> regions(now.split(group))));
        host.open(Say.it("Varianty stanice ", "Variants of ") + group.name(), "", rows);
    }

    /** For stations the application does not know: which one is this a variant of. */
    private void join(Channel channel) {
        List<Menu.Row> near = new ArrayList<>(), far = new ArrayList<>();
        String first = Names.slug(channel.name().split(" ")[0]);
        for (Channel c : NetworkCatalogue.mainTV(ordered(), regions())) {
            if (c.key().equals(channel.key())) continue;
            boolean alike = Names.slug(c.name().split(" ")[0]).equals(first);
            (alike ? near : far).add(row(alike ? Say.it("PODOBNÝ NÁZEV", "SIMILAR NAME") : Say.it("OSTATNÍ", "OTHERS"), c.name(), "", Menu.Mark.NONE, () -> {
                regions(regions().join(all, channel, c));
                host.announce(Say.it("Spojeno. Výběr je v Nastavení → Regionální stanice.", "Joined. Choose under Settings → Regional stations."));
            }));
        }
        near.addAll(far);
        host.open(Say.it("Spojit ", "Join ") + channel.name(), Say.it("Se kterou stanicí je to totéž, jen pro jiný region?", "Of which station is this another region?"), near);
    }

    // The menu of one channel

    void channelRows(List<Menu.Row> rows, String seen, Channel channel) {
        if (channel.kind() != Channel.Kind.TV) return;
        boolean liked = chosen().contains(channel.key());
        rows.add(row(seen, Say.it("Oblíbená", "Favourite"), liked ? Say.it("Je mezi oblíbenými", "Among the favourites") : Say.it("Není mezi oblíbenými", "Not among the favourites"),
                liked ? Menu.Mark.ON : Menu.Mark.OFF, () -> toggleFavourite(channel)));
        Regions.Group group = regions().group(ordered(), channel.key());
        if (group != null) rows.add(row(seen, Say.it("Regionální varianta", "Regional variant"), state(group), Menu.Mark.NONE, () -> choose(group)));
        else rows.add(row(seen, Say.it("Spojit s jinou stanicí", "Join with another station"), Say.it("když je to totéž pro jiný region", "when it is the same for another region"), Menu.Mark.NONE, () -> join(channel)));
    }

    void listRows(List<Menu.Row> rows, String list, Channel channel) {
        rows.add(row(list, Say.it("Přesunout v seznamu", "Move in the list"), Say.it("šipkami nahoru a dolů, OK položí", "with the arrows, OK puts it down"), Menu.Mark.NONE, () -> stage.lift(channel)));
        rows.add(row(list, Say.it("Řazení kanálů", "Order of channels"), orderName(), Menu.Mark.NONE, this::orderMenu));
    }

    // Logos

    LogoPack.Use logoUse() {
        try {
            return LogoPack.Use.valueOf(saved.getString("logos", "RECEIVER"));
        } catch (IllegalArgumentException odd) {
            return LogoPack.Use.RECEIVER;
        }
    }

    private void logoUse(LogoPack.Use use) {
        saved.edit().putString("logos", use.name()).apply();
        logos.use(use);
        if (use == LogoPack.Use.PACK) fetchPack();
        host.redraw();
    }

    private void show(Runnable what) {
        main.post(() -> {
            if (closed) return;
            what.run();
            host.redraw();
        });
    }

    /** Asked for by somebody; later only what a new channel lacks or what is old. */
    private void fetchPack() {
        if (packComing) return;
        List<String> wanted = logos.wanted(System.currentTimeMillis());
        packAll = logos.inPack().size();
        packHere = packAll - wanted.size();
        if (wanted.isEmpty()) return;
        File folder = logos.folder();
        packComing = true;
        quiet.execute(() -> {
            for (String slug : wanted) {
                if (closed) return;
                try {
                    LogoPack.Logo logo = LogoPack.known().get(slug);
                    byte[] picture = LogoPack.download(logo.url());
                    if (NetworkLogos.picture(logo, picture) == null) throw new IOException("no picture");
                    LogoPack.save(folder, slug, picture);
                    show(() -> {
                        packHere++;
                        logos.arrived(slug);
                    });
                } catch (IOException | RuntimeException failed) {
                    Events.add("logo " + slug + ": " + failed.getMessage());
                }
            }
            show(() -> packComing = false);
        });
    }

    String logoState() {
        String pack = Say.it("Jednotná sada", "One set");
        return switch (logoUse()) {
            case NONE -> Say.it("Bez log, jen názvy", "No logos, only names");
            case RECEIVER -> host.ownLogos();
            default -> packComing ? Say.it("Stahuji jednotnou sadu · ", "Downloading the set · ") + packHere + Say.it(" z ", " of ") + packAll
                    : packAll == 0 ? pack : pack + " · " + packHere + Say.it(" z ", " of ") + packAll;
        };
    }

    void logosMenu() {
        LogoPack.Use now = logoUse();
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(row("", Say.it("Jednotná sada", "One set"), Say.it("stáhne se z internetu", "downloaded from the internet"), mark(now == LogoPack.Use.PACK), now == LogoPack.Use.PACK ? this::fetchPack : this::askPack));
        rows.add(row("", host.ownLogos(), Say.it("loga, která sama nabízí zdroj", "what the source itself has"), mark(now == LogoPack.Use.RECEIVER), () -> logoUse(LogoPack.Use.RECEIVER)));
        rows.add(row("", Say.it("Bez log", "No logos"), Say.it("barevné dlaždice s názvem", "coloured tiles with the name"), mark(now == LogoPack.Use.NONE), () -> logoUse(LogoPack.Use.NONE)));
        host.open(Say.it("Loga stanic", "Logos of stations"), "", rows);
    }

    private void askPack() {
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(row("", Say.it("Stáhnout", "Download"), Say.it("z GitHubu: tv-logos a picons", "from GitHub: tv-logos and picons"), Menu.Mark.NONE, () -> logoUse(LogoPack.Use.PACK)));
        rows.add(row("", Say.it("Teď ne", "Not now"), "", Menu.Mark.NONE, () -> { }));
        host.open(Say.it("Stáhnout loga?", "Download the logos?"), Say.it("Patří stanicím, sbírky spravují dobrovolníci", "They belong to the stations; volunteers keep the collections"), rows);
    }

    /** A logo from the source itself. */
    void logo(String key, Bitmap picture) {
        if (picture != null) show(() -> logos.own(key, picture));
    }
}
