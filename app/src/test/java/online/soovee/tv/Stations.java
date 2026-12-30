package online.soovee.tv;

import java.util.ArrayList;
import java.util.List;

/** Channels as a tuner lists them, for the tests. */
final class Stations {
    private Stations() { }

    /** The numbers of the broadcast are hexadecimal, as people know them. */
    static Channel one(int place, String name, String service, String stream, String network, boolean radio) {
        String clean = Names.clean(name);
        return new Channel(place, "tuner", Integer.toString(place), clean, "TYPE_DVB_T2", radio ? "SERVICE_TYPE_AUDIO" : "SERVICE_TYPE_AUDIO_VIDEO", true, true,
                Integer.parseInt(network, 16), Integer.parseInt(service, 16), Tile.high(clean), Integer.parseInt(stream, 16));
    }

    /** Name, service and stream after each other. */
    static List<Channel> all(String... facts) {
        List<Channel> all = new ArrayList<>();
        for (int i = 0; i < facts.length; i += 3) all.add(one(all.size() + 1, facts[i], facts[i + 1], facts[i + 2], "20CB", false));
        return all;
    }
}
