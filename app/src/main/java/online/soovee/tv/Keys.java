package online.soovee.tv;

import android.view.KeyEvent;

/** The remote's keys as the screens know them. */
final class Keys {
    enum Key { UP, DOWN, LEFT, RIGHT, OK, HOLD, BACK, NEXT, PREVIOUS, INFO, GUIDE, TRACKS, MENU, LAST }

    private Keys() { }

    /** Null for what is none of ours, volume and Home above all. */
    static Key of(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return Key.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return Key.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return Key.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return Key.RIGHT;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: return Key.OK;
            case KeyEvent.KEYCODE_BACK: return Key.BACK;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP: return Key.NEXT;
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN: return Key.PREVIOUS;
            case KeyEvent.KEYCODE_INFO: return Key.INFO;
            case KeyEvent.KEYCODE_GUIDE: return Key.GUIDE;
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK:
            case KeyEvent.KEYCODE_CAPTIONS:
            case KeyEvent.KEYCODE_TV_AUDIO_DESCRIPTION: return Key.TRACKS;
            case KeyEvent.KEYCODE_MENU: return Key.MENU;
            case KeyEvent.KEYCODE_LAST_CHANNEL: return Key.LAST;
            default: return null;
        }
    }

    static int digit(int code) {
        return code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 ? code - KeyEvent.KEYCODE_0 : -1;
    }

    /** Left to the TV's session while a channel plays. */
    static boolean session(int code) {
        return code == KeyEvent.KEYCODE_TV_TELETEXT || code >= KeyEvent.KEYCODE_PROG_RED && code <= KeyEvent.KEYCODE_PROG_BLUE;
    }
}
