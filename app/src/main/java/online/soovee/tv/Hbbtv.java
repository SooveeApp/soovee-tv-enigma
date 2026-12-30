package online.soovee.tv;

import android.view.KeyEvent;

import java.net.InetAddress;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What is known about the stations' HbbTV pages and their rules, without any view. */
final class Hbbtv {
    /** Groups of keys a page asks for (OIPF KeySet). */
    static final int RED = 0x1, GREEN = 0x2, YELLOW = 0x4, BLUE = 0x8, NAVIGATION = 0x10, PLAYBACK = 0x20, NUMERIC = 0x100;
    static final int BACK = 461;
    /** Served from the app's assets, under the address of the page itself. */
    static final String OURS = "/__soovee/";

    /** Not https: from there the browser asks for the films by https too, and their servers refuse it. */
    private static final String CT = "http://hbbtv.ceskatelevize.cz/start/";
    /**
     * České Radiokomunikace's crossing for the other stations: by the channel's number from the broadcast it opens that
     * station's own page, or does nothing. The address is sent in the broadcast.
     */
    private static final String STATIONS = "http://dispatcher.hybridtv.cra.cz/tv/";
    private static final String ENTRY = STATIONS + "55ba188bd865c09c4c45e008/index.html";
    private static final Pattern STATION = Pattern.compile("^(NOVA|PRIMA|CNN PRIMA|OCKO|(TV |KINO |KRIMI )?BARRANDOV)\\b.*");
    private static final Object[][] NUMBERS = {{"novacinema", 514}, {"novaaction", 515}, {"novafun", 517}, {"novagold", 518}, {"nova", 513},
            {"primalove", 772}, {"primazoom", 774}, {"primamax", 779}, {"primakrimi", 788}, {"prima", 773}, {"cnnprima", 795}, {"ocko", 1025},
            {"barrandovkrimi", 2052}, {"kinobarrandov", 2053}, {"tvbarrandov", 2049}};
    private static final Pattern CT_NAME = Pattern.compile("^CT ?(\\d|SPORT|ART|:).*");
    private static final Pattern HEAD = Pattern.compile("(?i)<head(\\s[^>]*)?>");

    /** What a station plays over the internet, opened by the address its own menu uses. */
    record Online(String name, String detail, String url) { }

    private static final String APPS = "http://dispatcher.hybridtv.cra.cz/apps/";
    private static final Online[] NOVA_ONLINE = {new Online("TN Live", "zprávy živě", APPS + "nova/nova-tn-2024/index.html?sectionid=650"),
            new Online("Nova Lady", "živě, nejdřív bývá reklama", APPS + "nova/nova-lady-player/index.html")};
    private static final Online[] PRIMA_ONLINE = {new Online("Kanály Prima", "živě s účtem prima+",
            APPS + "archiv/prima-plus/index.html?skiplogin=1&skipuserprofileselect=1&section=epg")};

    private Hbbtv() { }

    /** Empty for the stations that play nothing there. */
    static List<Online> online(Channel channel) {
        if (channel.online()) return List.of();
        if (page(channel) != ENTRY) return List.of();
        String name = plain(channel.name());
        return name.startsWith("NOVA") ? List.of(NOVA_ONLINE) : name.contains("PRIMA") ? List.of(PRIMA_ONLINE) : List.of();
    }

    /** The page a channel opens by itself, or null. The tuner does not tell the address, so the known ones are here. */
    static String page(Channel channel) {
        if (channel.online() || channel.kind() != Channel.Kind.TV) return null;
        String name = plain(channel.name());
        return CT_NAME.matcher(name).matches() ? CT : STATION.matcher(name).matches() ? ENTRY : null;
    }

    /**
     * The number the page is told. The crossing knows the stations by their older numbers and turns the present ones
     * away (Nova is 525 in the air and 513 there); a sister channel it does not know at all gets its main station.
     */
    /** Television without a page known in advance, and every radio, opens what it broadcasts itself. */
    static String address(Channel channel, String broadcast) {
        String known = page(channel);
        return channel.online() ? null : known != null ? known : address(broadcast);
    }

    /** A page that wants no more than its red button is waiting behind the programme. */
    static boolean waiting(int groups) {
        return (groups & ~RED) == 0;
    }

    static int service(Channel channel) {
        if (page(channel) != ENTRY) return channel.service();
        String name = Names.slug(channel.name());
        for (Object[] known : NUMBERS) if (name.startsWith((String) known[0])) return (int) known[1];
        return channel.service();
    }

    /** Whether the address is the channel's first page, the one its red button waits on. */
    static boolean home(String url, String start) {
        return url != null && (url.startsWith(start) || start.startsWith(STATIONS) && url.startsWith(STATIONS));
    }

    /** The name as the broadcast has it, "CT1 HD": the pages compare it with their own list. */
    static String plain(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
    }

    /** Null for what is no page of the internet. */
    static String address(String url) {
        String lower = url == null ? "" : url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") ? url : null;
    }

    /** "dvb://current.ait/…" means the page of the channel being watched. */
    static boolean broadcast(String url) {
        return url != null && url.toLowerCase(Locale.ROOT).startsWith("dvb:");
    }

    static boolean page(String mime) {
        return mime != null && (mime.contains("hbbtv") || mime.contains("html"));
    }

    /** Packets of 188 bytes, each beginning with the same one; what the server calls it does not matter. */
    static boolean transportStream(byte[] beginning) {
        return beginning.length > 188 && beginning[0] == 0x47 && beginning[188] == 0x47;
    }

    /** A page may have a stream fetched only from the internet, never from the home it is shown in. */
    static boolean outside(InetAddress host) {
        byte[] ip = host.getAddress();
        boolean home6 = ip.length == 16 && (ip[0] & 0xFE) == 0xFC, shared = ip.length == 4 && ip[0] == 100 && (ip[1] & 0xC0) == 64;
        return !(host.isLoopbackAddress() || host.isAnyLocalAddress() || host.isLinkLocalAddress() || host.isSiteLocalAddress()
                || host.isMulticastAddress() || home6 || shared);
    }

    /** The browser knows the television's type of page only as XHTML. */
    static String mime(String sent) {
        return sent.contains("hbbtv") || sent.contains("xhtml") ? "application/xhtml+xml" : "text/html";
    }

    /** The television's objects have to be there before the page's first script. */
    static String inject(String html) {
        Matcher head = HEAD.matcher(html);
        if (!head.find()) return html;
        return html.substring(0, head.end()) + "<script type=\"text/javascript\" src=\"" + OURS + "hbbtv.js\"></script>" + html.substring(head.end());
    }

    /** The code a page knows the key by, or -1. */
    static int code(int key) {
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) return 48 + key - KeyEvent.KEYCODE_0;
        switch (key) {
            case KeyEvent.KEYCODE_PROG_RED: return 403;
            case KeyEvent.KEYCODE_PROG_GREEN: return 404;
            case KeyEvent.KEYCODE_PROG_YELLOW: return 405;
            case KeyEvent.KEYCODE_PROG_BLUE: return 406;
            case KeyEvent.KEYCODE_DPAD_LEFT: return 37;
            case KeyEvent.KEYCODE_DPAD_UP: return 38;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return 39;
            case KeyEvent.KEYCODE_DPAD_DOWN: return 40;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: return 13;
            case KeyEvent.KEYCODE_BACK: return BACK;
            case KeyEvent.KEYCODE_MEDIA_PLAY: return 415;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: return 19;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return 402;
            case KeyEvent.KEYCODE_MEDIA_STOP: return 413;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return 417;
            case KeyEvent.KEYCODE_MEDIA_REWIND: return 412;
            default: return -1;
        }
    }

    /** Whether a page that asked for these groups gets the key; the rest stays with the television. */
    static boolean wants(int groups, int code) {
        if (code >= 48 && code <= 57) return (groups & NUMERIC) != 0;
        switch (code) {
            case 403: return (groups & RED) != 0;
            case 404: return (groups & GREEN) != 0;
            case 405: return (groups & YELLOW) != 0;
            case 406: return (groups & BLUE) != 0;
            case 13: case 37: case 38: case 39: case 40: case BACK: return (groups & NAVIGATION) != 0;
            case 19: case 402: case 412: case 413: case 415: case 417: return (groups & PLAYBACK) != 0;
            default: return false;
        }
    }
}
