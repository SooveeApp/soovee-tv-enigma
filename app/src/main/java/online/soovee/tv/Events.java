package online.soovee.tv;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** What the TV answered during a test, for the report. */
final class Events {
    static final int KEPT = 200;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();

    private Events() { }

    static void add(String what) {
        Log.i("SooveeTv", what);
        keep(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()) + " " + what);
    }

    static synchronized void keep(String line) {
        LINES.addLast(line);
        if (LINES.size() > KEPT) LINES.removeFirst();
    }

    static synchronized String text() {
        return String.join("\n", LINES);
    }
}
