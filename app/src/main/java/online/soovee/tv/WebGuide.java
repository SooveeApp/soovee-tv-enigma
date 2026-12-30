package online.soovee.tv;

import java.util.Map;

/**
 * The public guide the app was built with: the TV itself writes programmes down only for the channel it is tuned to. By
 * {@link Names#slug}, which the guide's names lead to as well.
 */
final class WebGuide {
    static final String ADDRESS = BuildConfig.GUIDE;
    private static final long HOUR = 3600_000L, FRESH = 20 * HOUR, AGAIN = HOUR / 2;
    /** Where the guide calls a channel otherwise than the broadcast; ČT :D and ČT art share one place. */
    private static final Map<String, String> OTHERWISE = Map.of("barrandov", "tvbarrandov", "barrandovkino", "kinobarrandov",
            "noe", "tvnoe", "retromusic", "retromusictv", "ctd", "ctdart", "ctart", "ctdart",
            "impuls", "radioimpuls", "radiozurnalsport", "croradiozurnalsport");

    private WebGuide() { }

    static boolean on() {
        return !ADDRESS.isEmpty();
    }

    /** Once a day; after a failure again in half an hour. A clock put back must not stop it. */
    static boolean due(long read, long tried, long now) {
        return Math.abs(now - read) >= FRESH && Math.abs(now - tried) >= AGAIN;
    }

    static String channel(String id) {
        String slug = Names.slug(id.replaceAll("\\.[a-z]{2}(?:@\\w+)?$", ""));
        return OTHERWISE.getOrDefault(slug, slug);
    }
}
