package online.soovee.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads what the TV already knows. Never opens the tuner, so it is safe while somebody watches. */
final class Catalog {
    /** Not named in the SDK, though any app may ask for it. */
    static final String LISTINGS = "android.permission.READ_TV_LISTINGS";
    private static final int ROWS_READ = 3000;
    private static final long GUIDE_AHEAD = 7 * 24 * 3600_000L;

    private Catalog() { }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(Catalog.LISTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    /** No selection or order: the provider refuses those to an ordinary app. */
    static List<Channel> channels(Context context) {
        List<Channel> channels = new ArrayList<>();
        String[] columns = {TvContract.Channels._ID, TvContract.Channels.COLUMN_INPUT_ID,
                TvContract.Channels.COLUMN_DISPLAY_NUMBER, TvContract.Channels.COLUMN_DISPLAY_NAME,
                TvContract.Channels.COLUMN_TYPE, TvContract.Channels.COLUMN_SERVICE_TYPE,
                TvContract.Channels.COLUMN_BROWSABLE, TvContract.Channels.COLUMN_SEARCHABLE,
                TvContract.Channels.COLUMN_ORIGINAL_NETWORK_ID, TvContract.Channels.COLUMN_SERVICE_ID,
                TvContract.Channels.COLUMN_VIDEO_FORMAT, TvContract.Channels.COLUMN_TRANSPORT_STREAM_ID};
        try (Cursor c = context.getContentResolver().query(TvContract.Channels.CONTENT_URI, columns, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String type = text(c, 4);
                if (TvContract.Channels.TYPE_PREVIEW.equals(type)) continue;   // rows of apps on the home screen
                channels.add(new Channel(c.getLong(0), text(c, 1), text(c, 2), text(c, 3), type, text(c, 5),
                        c.getInt(6) == 1, c.getInt(7) == 1, c.getInt(8), c.getInt(9),
                        text(c, 10).matches(".*(720|1080|2160|4320).*"), c.getInt(11)));
            }
        }
        channels.sort(Channel.BY_NUMBER);
        return channels;
    }

    static List<Programme> guide(Context context, long channel, long now) {
        List<Programme> guide = new ArrayList<>();
        String[] columns = {TvContract.Programs.COLUMN_TITLE, TvContract.Programs.COLUMN_START_TIME_UTC_MILLIS,
                TvContract.Programs.COLUMN_END_TIME_UTC_MILLIS};
        Uri uri = TvContract.buildProgramsUriForChannel(channel, now, now + GUIDE_AHEAD);
        try (Cursor c = context.getContentResolver().query(uri, columns, null, null, null)) {
            while (c != null && c.moveToNext()) guide.add(new Programme(text(c, 0), c.getLong(1), c.getLong(2)));
        }
        return guide;
    }

    /** The whole guide in one reading, by the channel's id: one question instead of one per channel. */
    static Map<Long, List<Programme>> guides(Context context, long now) {
        Map<Long, List<Programme>> guides = new HashMap<>();
        String[] columns = {TvContract.Programs.COLUMN_CHANNEL_ID, TvContract.Programs.COLUMN_TITLE,
                TvContract.Programs.COLUMN_START_TIME_UTC_MILLIS, TvContract.Programs.COLUMN_END_TIME_UTC_MILLIS,
                TvContract.Programs.COLUMN_SHORT_DESCRIPTION, TvContract.Programs.COLUMN_LONG_DESCRIPTION};
        try (Cursor c = context.getContentResolver().query(TvContract.Programs.CONTENT_URI, columns, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (c.getLong(3) <= now || c.getLong(2) > now + GUIDE_AHEAD) continue;
                guides.computeIfAbsent(c.getLong(0), id -> new ArrayList<>()).add(new Programme(text(c, 1), c.getLong(2), c.getLong(3),
                        about(text(c, 1), text(c, 4), text(c, 5)), List.of()));
            }
        }
        return guides;
    }

    /** The longer text often begins with the shorter one, and that sometimes only repeats the title. */
    static String about(String title, String brief, String full) {
        brief = brief.trim();
        full = full.trim();
        if (full.isEmpty()) return brief.equalsIgnoreCase(title.trim()) ? "" : brief;
        return brief.isEmpty() || brief.equalsIgnoreCase(title.trim()) || full.startsWith(brief) ? full : brief + " " + full;
    }

    /** The logo the TV keeps for the channel, or null: the broadcast itself usually carries none. */
    static Bitmap logo(Context context, long channel) {
        try (InputStream in = context.getContentResolver().openInputStream(TvContract.buildChannelLogoUri(channel))) {
            return in == null ? null : BitmapFactory.decodeStream(in);
        } catch (IOException | RuntimeException none) {
            return null;
        }
    }

    /** Every column of a table, whatever it is: also the maker's own ones. */
    static Coverage everything(Context context, Uri table) {
        Coverage found = new Coverage();
        try (Cursor c = context.getContentResolver().query(table, null, null, null, null)) {
            while (c != null && c.moveToNext() && c.getPosition() < ROWS_READ) {
                found.row();
                for (int i = 0; i < c.getColumnCount(); i++) {
                    boolean bytes = c.getType(i) == Cursor.FIELD_TYPE_BLOB;
                    found.value(c.getColumnName(i), bytes ? c.getBlob(i).length + " bytes" : c.getString(i));
                }
            }
        }
        return found;
    }

    static Intent handOver(long channel) {
        return new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUri(channel)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static List<String> inputs(Context context) {
        List<String> lines = new ArrayList<>();
        TvInputManager manager = (TvInputManager) context.getSystemService(Context.TV_INPUT_SERVICE);
        if (manager == null) return lines;
        for (TvInputInfo input : manager.getTvInputList()) {
            lines.add(input.getId() + " type=" + input.getType() + " tuners="
                    + (input.getType() == TvInputInfo.TYPE_TUNER ? input.getTunerCount() : 0)
                    + " state=" + manager.getInputState(input.getId()));
        }
        return lines;
    }

    static List<String> handOverTargets(Context context, long channel) {
        List<String> names = new ArrayList<>();
        for (ResolveInfo found : context.getPackageManager().queryIntentActivities(handOver(channel), 0)) {
            names.add(found.activityInfo.packageName + "/" + found.activityInfo.name);
        }
        return names;
    }

    private static String text(Cursor c, int column) {
        String value = c.getString(column);
        return value == null ? "" : value;
    }
}
