package online.soovee.tv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One channel as the TV lists it.
 * @param transport the multiplex it comes in, 0 when that is not known
 */
record Channel(long id, String inputId, String number, String name, String type, String serviceType,
               boolean browsable, boolean searchable, int network, int service, boolean high, int transport) {
    /** The beginning of the key of what comes from a playlist. */
    static final String ONLINE = "iptv:";

    Channel(long id, String inputId, String number, String name, String type, String serviceType,
            boolean browsable, boolean searchable, int network, int service, boolean high) {
        this(id, inputId, number, name, type, serviceType, browsable, searchable, network, service, high, 0);
    }

    Channel as(String shownNumber, String shownName) {
        return new Channel(id, inputId, shownNumber, shownName, type, serviceType, browsable, searchable,
                network, service, high, transport);
    }

    boolean online() {
        return inputId.startsWith(ONLINE);
    }

    /**
     * The same channel after a new scan: that gives it another id, the broadcaster's numbers stay. Two multiplexes may
     * use one service number for two stations, so the multiplex belongs to it.
     */
    String key() {
        if (online() || inputId.startsWith("enigma:")) return inputId;
        return service > 0 ? network + ":" + service + (transport > 0 ? ":" + transport : "") : "name:" + name;
    }

    /** Where the channel with this key is, or -1. */
    static int find(List<Channel> channels, String key) {
        for (int i = 0; i < channels.size(); i++) if (channels.get(i).key().equals(key)) return i;
        return -1;
    }

    /** What the TV marks for watching; all of them on a TV that marks none. */
    static List<Channel> offered(List<Channel> channels) {
        List<Channel> marked = new ArrayList<>();
        for (Channel channel : channels) if (channel.browsable) marked.add(channel);
        return marked.isEmpty() ? channels : marked;
    }

    /** Only what comes from an aerial: other apps offer channels too, "Filmy Play" between ČT1 and ČT2. */
    static List<Channel> aired(List<Channel> channels) {
        Set<String> tuners = new HashSet<>();
        for (Channel c : channels) if (!c.type.isEmpty() && !"TYPE_OTHER".equals(c.type)) tuners.add(c.inputId);
        List<Channel> aired = new ArrayList<>();
        for (Channel c : channels) if (tuners.contains(c.inputId)) aired.add(c);
        return aired.isEmpty() ? channels : aired;
    }

    /** Radios and data services share the multiplex, and the numbers, with television. */
    enum Kind { TV, RADIO, OTHER }

    /** Only what says so is taken out of television: a channel with an unknown type must not get lost. */
    Kind kind() {
        if ("SERVICE_TYPE_AUDIO".equals(serviceType)) return Kind.RADIO;
        return "SERVICE_TYPE_OTHER".equals(serviceType) ? Kind.OTHER : Kind.TV;
    }

    static List<Channel> of(List<Channel> all, Kind kind) {
        List<Channel> some = new ArrayList<>();
        for (Channel channel : all) if (channel.kind() == kind) some.add(channel);
        return some;
    }

    /** The next kind a step away that has any channels. */
    static Kind turn(List<Channel> all, Kind from, int by) {
        Kind[] kinds = Kind.values();
        for (int i = 1; i <= kinds.length; i++) {
            Kind kind = kinds[Math.floorMod(from.ordinal() + i * by, kinds.length)];
            if (!of(all, kind).isEmpty()) return kind;
        }
        return from;
    }

    /** By the number on the remote; channels without one come last, by name. */
    static final Comparator<Channel> BY_NUMBER = (a, b) -> {
        int major = Integer.compare(part(a.number, 0), part(b.number, 0));
        if (major != 0) return major;
        int minor = Integer.compare(part(a.number, 1), part(b.number, 1));
        return minor != 0 ? minor : a.name.compareToIgnoreCase(b.name);
    };

    /** The major (0) or minor (1) half of "7", "7.1" or "7-1". */
    private static int part(String number, int half) {
        String[] parts = number == null ? new String[0] : number.trim().split("[.\\-]");
        if (half >= parts.length) return half == 0 ? Integer.MAX_VALUE : 0;
        try {
            return Integer.parseInt(parts[half]);
        } catch (NumberFormatException odd) {
            return Integer.MAX_VALUE;
        }
    }

    /** Index of the channel a step away, going round at both ends; -1 in an empty list; from an unknown one the first. */
    static int step(int index, int by, int count) {
        if (index < 0 && count > 0) return 0;
        return count <= 0 ? -1 : Math.floorMod(index + by, count);
    }
}
