package online.soovee.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One address somebody has entered: a playlist or a guide.
 * @param groups the groups of the playlist to show; null for all of them
 */
record OnlineList(String id, boolean guide, String name, String address, Set<String> groups) {
    /** More than this nobody walks through with a remote. */
    static final int SHOWN = 3000;
    /** Of a longer list its owner is asked first what to show. */
    static final int LONG = 80;

    /** What to call it without giving away a password from the address. */
    static String name(String address) {
        String path = address.replaceAll("[?#].*$", ""), host = path.replaceFirst("^[a-z]+://", "").replaceFirst("^[^/@]*@", "").replaceAll("[/:].*$", "");
        String file = path.substring(path.lastIndexOf('/') + 1).replaceAll("%[0-9A-Fa-f]{2}", " ");
        return address.startsWith("content:") ? Say.it("Soubor z tohoto zařízení", "A file on this device") : file.isEmpty() || !path.replaceFirst("://", "").contains("/") ? host : host + " · " + file;
    }

    /** As people type it on a remote. */
    static String address(String typed) {
        String text = typed.trim().replaceAll("\\s+", "");
        if (text.isEmpty()) return "";
        if (text.matches("(?i)content://.+")) return text;
        if (!text.contains("://")) text = "http://" + text;
        return text.matches("(?i)https?://[^/?#]+\\.?[^/?#]*.*") && !text.matches("(?i)https?://[/?#].*") ? text : "";
    }

    static List<OnlineList> read(String saved) {
        List<OnlineList> lists = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(saved == null || saved.isEmpty() ? "[]" : saved);
            for (int i = 0; i < all.length(); i++) {
                JSONObject one = all.getJSONObject(i);
                Set<String> groups = null;
                JSONArray picked = one.optJSONArray("groups");
                if (picked != null) {
                    groups = new LinkedHashSet<>();
                    for (int j = 0; j < picked.length(); j++) groups.add(picked.getString(j));
                }
                lists.add(new OnlineList(one.getString("id"), one.optBoolean("guide"), one.optString("name"), one.getString("address"), groups));
            }
        } catch (JSONException damaged) {
            // What could be read stays.
        }
        return lists;
    }

    static String save(List<OnlineList> lists) {
        JSONArray all = new JSONArray();
        try {
            for (OnlineList one : lists)
                all.put(new JSONObject().put("id", one.id).put("guide", one.guide).put("name", one.name).put("address", one.address)
                        .put("groups", one.groups == null ? null : new JSONArray(one.groups)));
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return all.toString();
    }

    OnlineList with(Set<String> picked) {
        return new OnlineList(id, guide, name, address, picked);
    }

    /** How many stations each group has, in the order of the list. */
    static Map<String, Integer> groups(List<Playlist.Station> stations) {
        Map<String, Integer> groups = new LinkedHashMap<>();
        for (Playlist.Station one : stations) groups.merge(one.group(), 1, Integer::sum);
        return groups;
    }

    /** Stations by the keys of their channels. The address changes with every token, so the name makes the key. */
    Map<String, Playlist.Station> keyed(List<Playlist.Station> stations) {
        Map<String, Playlist.Station> keyed = new LinkedHashMap<>();
        Map<String, Integer> same = new HashMap<>();
        for (Playlist.Station one : stations) {
            String called = Names.slug(one.name()) + (Tile.high(one.name()) ? "hd" : "");
            if (called.isEmpty()) called = Integer.toHexString(one.name().hashCode());
            int again = same.merge(called, 1, Integer::sum);
            if (groups == null || groups.contains(one.group())) keyed.put(Channel.ONLINE + id + ":" + called + (again > 1 ? "-" + again : ""), one);
        }
        return keyed;
    }

    static List<Channel> channels(Map<String, Playlist.Station> stations) {
        List<Channel> channels = new ArrayList<>();
        for (var one : stations.entrySet()) {
            if (channels.size() >= SHOWN) break;
            String name = Names.clean(one.getValue().name());
            channels.add(new Channel(0, one.getKey(), "", name, "TYPE_OTHER", one.getValue().radio() ? "SERVICE_TYPE_AUDIO" : "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0, 0, Tile.high(name)));
        }
        return channels;
    }
}
