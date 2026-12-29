package online.soovee.tv;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The findings as plain text, short enough for one ADB answer. */
final class Report {
    static final int CHANNELS_LISTED = 60;

    private Report() { }

    static String channels(List<Channel> channels) {
        Map<String, Integer> kinds = new TreeMap<>();
        for (Channel c : channels) {
            kinds.merge(c.inputId() + " " + c.type() + " " + c.serviceType() + " browsable=" + c.browsable()
                    + " searchable=" + c.searchable(), 1, Integer::sum);
        }
        StringBuilder text = new StringBuilder("channels: ").append(channels.size()).append('\n');
        kinds.forEach((kind, count) -> text.append("  ").append(count).append("x ").append(kind).append('\n'));
        return text.toString();
    }

    static String line(Channel channel, List<Programme> guide, long now) {
        Programme on = Programme.now(guide, now), next = Programme.next(guide, now);
        return channel.id() + " | " + channel.number() + " | " + channel.name() + " | guide " + guide.size()
                + " | now " + (on == null ? "-" : on.title() + " " + on.progress(now) + "%")
                + " | next " + (next == null ? "-" : next.title());
    }
}
