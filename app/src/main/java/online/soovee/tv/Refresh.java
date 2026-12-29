package online.soovee.tv;

import android.app.Activity;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Czech television comes 50 times a second. A screen at 60 holds every fifth picture twice as long, which is seen as
 * jerking. The mode is changed once and kept while the app is in front, so changing channels never blanks the screen.
 */
final class Refresh {
    static final float TELEVISION = 50;

    record Mode(int id, int width, int height, float rate) { }

    private Refresh() { }

    /** The mode of the same size whose rate the pictures divide evenly, the current one if it does; 0 for none. */
    static int pick(List<Mode> modes, Mode now, float pictures) {
        if (even(now.rate(), pictures)) return now.id();
        Mode best = null;
        for (Mode mode : modes)
            if (mode.width() == now.width() && mode.height() == now.height() && even(mode.rate(), pictures)
                    && (best == null || mode.rate() < best.rate())) best = mode;
        return best == null ? 0 : best.id();
    }

    private static boolean even(float rate, float pictures) {
        float times = rate / pictures;
        return times > .99f && Math.abs(times - Math.round(times)) < .005f;
    }

    /** Asks for the television's rate, unless the person has forbidden it in the system's settings. */
    static void television(Activity activity) {
        Display display = activity.getWindowManager().getDefaultDisplay();
        if (Build.VERSION.SDK_INT >= 31 && activity.getSystemService(DisplayManager.class).getMatchContentFrameRateUserPreference()
                == DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER) return;
        List<Mode> modes = new ArrayList<>();
        for (Display.Mode mode : display.getSupportedModes()) modes.add(mode(mode));
        int id = pick(modes, mode(display.getMode()), TELEVISION);
        WindowManager.LayoutParams window = activity.getWindow().getAttributes();
        if (id == 0 || window.preferredDisplayModeId == id) return;
        window.preferredDisplayModeId = id;
        activity.getWindow().setAttributes(window);
        Events.add("display mode " + id);
    }

    private static Mode mode(Display.Mode mode) {
        return new Mode(mode.getModeId(), mode.getPhysicalWidth(), mode.getPhysicalHeight(), mode.getRefreshRate());
    }
}
