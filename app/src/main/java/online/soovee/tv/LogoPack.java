package online.soovee.tv;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One look for all logos, on white tiles: from the public collection github.com/picons/picons (GPL-3.0), and from
 * github.com/tv-logo/tv-logos what the first one lacks or has old. The logos stay the stations' trade marks, so the app
 * carries only the addresses and fetches them when somebody asks for them.
 */
final class LogoPack {
    /** What is on the tiles. */
    enum Use { PACK, RECEIVER, NONE }

    static final int WHITE = 0xFFFFFFFF, LIMIT = 300_000;
    /** For the few whose letters are white. */
    private static final int DARK = 0xFF1E293E;
    private static final long FRESH = 90L * 24 * 3600 * 1000;

    record Logo(String url, int ground) {
        boolean drawn() { return url.endsWith(".svg"); }
    }

    private static final String TV = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/czech-republic/",
            PICONS = "https://raw.githubusercontent.com/picons/picons/master/build-source/logos/";
    /** The channel and its file, where they are not called the same. */
    private static final String DRAWN = "a11 amc axn axnblack axnwhite barrandovkrimi cnnprimanews csfilm cshistory csmystery ct1 ct2 ct24 ctart ctd ctdart=ctd_ctart ctsport "
            + "filmbox filmboxextra filmboxfamily filmeurope hbo hbo2 hbo3 hittv jojcinema jojfamily jojsvet kanal1 kinobarrandov lalatv leotv mnam=mnamtv mnautv "
            + "novafun novagold novalady ocko ockoexpres ockostar paramountnetwork prima prima1=primaplus1 primacool primakrimi primalove primamax primaplus primashow "
            + "primasport primastar primazoom rebel retro=retromusictv retromusictv seznamcztv=seznamcz televizeseznam=seznamcz spektrum spektrumhome tvbarrandov tvnoe=noetv "
            // Slovak
            + "jednotka=stvrjednotka dvojka=stvrdvojka joj=jojtv jojplus joj24 jojkrimi jojsport markiza markizakrimi markizaklasik dajto=markizadajto doma=markizadoma "
            // Radios
            + "croradiozurnal=ceskyrozhlasradiozurnal crodvojka=ceskyrozhlasdvojka crovltava=ceskyrozhlasvltava croradiowave=ceskyrozhlasradiowave "
            + "croddur=ceskyrozhlasddur croplus=ceskyrozhlasplus crojazz=ceskyrozhlasjazz croradiojunior=ceskyrozhlasradiojunior radioproglas";
    private static final String PAINTED = "nova novaaction=nova-action novacinema=nova-cinema novakrimi=nova-krimi novasport1=nova-sport-1 novasport2=nova-sport-2 "
            + "novasport3=nova-sport-3 novasport4=nova-sport-4 novasport5=nova-sport-5 novasport6=nova-sport-6 hobbytv=hobby-tv polar prahatv=praha-tv "
            + "premiersport1=premier-sport-1 premiersport2=premier-sport-2 premiersport3=premier-sport-3 regionyplus=regiony-plus relax tvpaprika=tv-paprika";
    private static final String WHITE_LETTERS = "filmplus=film-plus filmboxpremium=filmbox-premium filmboxstars=filmbox-stars filmeuropeplus=film-europe-plus minimax "
            + "oneplaysport1=oneplay-sport-1 oneplaysport2=oneplay-sport-2 oneplaysport3=oneplay-sport-3 oneplaysport4=oneplay-sport-4";
    private static final Map<String, Logo> KNOWN = new LinkedHashMap<>();

    static {
        // Not "abctv" of the first collection: that one is Australian.
        add(DRAWN, PICONS, ".default.svg", WHITE);
        add("jtv nasregion=nasregiontv slagerpremium=slagrpremium", PICONS, ".default.png", WHITE);
        add("warnertv", PICONS, ".dark.png", WHITE);
        add("slagermuzika=slagr2muzika slageroriginal=slagr1original", PICONS, ".dark.svg", WHITE);
        add(PAINTED, TV, "-cz.png", WHITE);
        add(WHITE_LETTERS, TV, "-cz.png", DARK);
    }

    private LogoPack() { }

    private static void add(String list, String from, String end, int ground) {
        for (String one : list.split(" ")) {
            String[] parts = one.split("=");
            KNOWN.put(parts[0], new Logo(from + parts[parts.length - 1] + end, ground));
        }
    }

    static Map<String, Logo> known() {
        return KNOWN;
    }

    static File file(File folder, String slug) {
        return new File(folder, slug);
    }

    /** An old one is asked for again, and stays when nobody answers. */
    static boolean due(File file, long now) {
        return !file.isFile() || Math.abs(now - file.lastModified()) > FRESH;
    }

    static byte[] download(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            if (connection.getResponseCode() != 200) throw new IOException("logo: " + connection.getResponseCode());
            try (InputStream in = connection.getInputStream()) {
                return limited(in);
            }
        } finally {
            connection.disconnect();
        }
    }

    static byte[] limited(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] part = new byte[8192];
        for (int n; (n = in.read(part)) > 0; ) {
            if (all.size() + n > LIMIT) throw new IOException("logo: too big");
            all.write(part, 0, n);
        }
        return all.toByteArray();
    }

    /** Whole or not at all, so that a cut one never stays. */
    static void save(File folder, String slug, byte[] picture) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("logo: no folder");
        File part = new File(folder, slug + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(picture);
        }
        if (!part.renameTo(file(folder, slug))) throw new IOException("logo: not kept");
    }
}
