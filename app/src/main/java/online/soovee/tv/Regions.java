package online.soovee.tv;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One station broadcast several times, once per region: ČT1 in Czechia, WDR in Germany, BBC One in Britain. The list shows
 * one of them. Known stations are found by name ({@link Names#station}); the rest can be put together by hand, because
 * every network writes its regions differently.
 *
 * @param chosen keys of the variants somebody has picked
 * @param joined key of a channel to the group it was put in by hand
 * @param apart  groups whose variants are all to be listed
 */
record Regions(Set<String> chosen, Map<String, String> joined, Set<String> apart) {
    static final Regions NONE = new Regions(Set.of(), Map.of(), Set.of());

    /** One station and all it is broadcast as, in the order of the list. */
    record Group(String id, String name, List<Channel> variants, boolean apart, boolean byHand) { }

    static Regions of(Collection<String> chosen, Collection<String> joined, Collection<String> apart) {
        Map<String, String> groups = new LinkedHashMap<>();
        for (String line : joined) {
            String[] parts = line.split("\t", 2);
            if (parts.length == 2) groups.put(parts[0], parts[1]);
        }
        return new Regions(new LinkedHashSet<>(chosen), groups, new LinkedHashSet<>(apart));
    }

    List<String> lines() {
        List<String> lines = new ArrayList<>();
        joined.forEach((key, group) -> lines.add(key + "\t" + group));
        return lines;
    }

    private String id(Channel channel) {
        if (channel.kind() != Channel.Kind.TV) return null;
        String byHand = joined.get(channel.key());
        return byHand != null ? byHand : channel.online() ? null : Names.station(Names.clean(channel.name()));
    }

    /** Every station that is there at least twice, also those listed apart. */
    List<Group> groups(List<Channel> all) {
        Map<String, List<Channel>> found = new LinkedHashMap<>();
        for (Channel channel : all) {
            String id = id(channel);
            if (id != null) found.computeIfAbsent(id, one -> new ArrayList<>()).add(channel);
        }
        List<Group> groups = new ArrayList<>();
        found.forEach((id, variants) -> {
            if (variants.size() < 2) return;
            boolean byHand = false;
            for (Channel one : variants) byHand |= joined.containsKey(one.key());
            groups.add(new Group(id, id.startsWith("own:") ? variants.get(0).name() : id, variants, apart.contains(id), byHand));
        });
        return groups;
    }

    Group group(List<Channel> all, String key) {
        for (Group group : groups(all)) if (Channel.find(group.variants(), key) >= 0) return group;
        return null;
    }

    /** What is shown when nobody has picked: the first in the list, for ČT1 by {@link Names#REGIONS}. */
    static Channel automatic(Group group) {
        for (String region : Names.REGIONS)
            for (Channel one : group.variants()) if (region.equals(Names.region(Names.clean(one.name())))) return one;
        return group.variants().get(0);
    }

    Channel picked(Group group) {
        for (Channel one : group.variants()) if (chosen.contains(one.key())) return one;
        return null;
    }

    Channel shown(Group group) {
        Channel picked = picked(group);
        return picked != null ? picked : automatic(group);
    }

    /** With this variant shown, or the automatic one for null. */
    Regions pick(Group group, String key) {
        Set<String> next = new LinkedHashSet<>(chosen);
        for (Channel one : group.variants()) next.remove(one.key());
        if (key != null) next.add(key);
        return new Regions(next, joined, apart);
    }

    /** With the first channel, and all that belong to it, made variants of the second one. */
    Regions join(List<Channel> all, Channel channel, Channel to) {
        Group from = group(all, channel.key()), target = group(all, to.key());
        String id = target != null ? target.id() : "own:" + to.key();
        Map<String, String> next = new LinkedHashMap<>(joined);
        next.put(to.key(), id);
        for (Channel one : from != null ? from.variants() : List.of(channel)) next.put(one.key(), id);
        Set<String> listed = new LinkedHashSet<>(apart);
        listed.remove(id);
        return new Regions(chosen, next, listed);
    }

    /** Without what was put together by hand in this group. */
    Regions split(Group group) {
        Map<String, String> next = new LinkedHashMap<>(joined);
        for (Channel one : group.variants()) next.remove(one.key());
        return new Regions(chosen, next, apart);
    }

    Regions apart(Group group, boolean listed) {
        Set<String> next = new LinkedHashSet<>(apart);
        if (listed) next.add(group.id()); else next.remove(group.id());
        return new Regions(chosen, joined, next);
    }

    /** Which channel stands for each variant; channels without variants are left out. */
    Map<String, Channel> stand(List<Channel> all) {
        Map<String, Channel> stand = new LinkedHashMap<>();
        for (Group group : groups(all)) if (!group.apart()) for (Channel one : group.variants()) stand.put(one.key(), shown(group));
        return stand;
    }
}
