package online.soovee.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Keys of the favourite channels in their order. Until somebody chooses, the first few channels stand in. */
final class Favourites {
    static final int FIRST = 6;

    private Favourites() { }

    static List<Channel> of(List<Channel> channels, List<String> chosen) {
        if (chosen == null) return channels.subList(0, Math.min(FIRST, channels.size()));
        List<Channel> some = new ArrayList<>();
        for (String key : chosen) {
            int at = Channel.find(channels, key);
            if (at >= 0) some.add(channels.get(at));
        }
        return some;
    }

    /** Adds at the end or takes away. The stand-ins become a real choice with the first change. */
    static List<String> toggle(List<Channel> channels, List<String> chosen, String key) {
        List<String> next = new ArrayList<>();
        if (chosen != null) next.addAll(chosen);
        else for (Channel channel : of(channels, null)) next.add(channel.key());
        if (!next.remove(key)) next.add(key);
        return next;
    }

    static String save(List<String> keys) {
        return String.join("\n", keys);
    }

    static List<String> read(String saved) {
        if (saved == null) return null;
        return saved.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }
}
