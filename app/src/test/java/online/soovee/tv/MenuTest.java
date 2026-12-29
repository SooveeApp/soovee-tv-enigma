package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import online.soovee.tv.Keys.Key;
import online.soovee.tv.Menu.Mark;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class MenuTest {
    private static Menu.Row row(String name, Mark mark) {
        return new Menu.Row("", name, "", mark, () -> { });
    }

    private static Menu menu(Menu.Row... rows) {
        return new Menu("Sound", "", "", List.of(rows));
    }

    private static Menu.Row press(Menu menu, Key key) {
        Menu.Row chosen = menu.key(key, true, 0);
        return chosen == null ? menu.key(key, false, 0) : chosen;
    }

    @Test
    public void standsOnWhatIsChosenAndGoesRound() {
        Menu.Row a = row("A", Mark.OTHER), b = row("B", Mark.CHOSEN), c = row("C", Mark.OTHER);
        assertSame(b, press(menu(a, b, c), Key.OK));
        Menu menu = menu(a, b, c);
        press(menu, Key.DOWN);
        press(menu, Key.DOWN);
        assertSame(a, press(menu, Key.OK));
        assertTrue(menu.closed());
        assertEquals("a switch comes first", "S", press(menu(row("S", Mark.OFF), b), Key.OK).title());
    }

    /** Held OK opens the menu of a channel; letting it go must not choose anything. */
    @Test
    public void theKeyThatOpenedItChoosesNothing() {
        Menu menu = menu(row("A", Mark.NONE));
        assertNull(menu.key(Key.OK, true, 7));
        assertNull(menu.key(Key.OK, false, 0));
        assertFalse(menu.closed());
        assertEquals("A", press(menu, Key.OK).title());
    }

    @Test
    public void backLeavesAndNothingIsNoCrash() {
        for (Key key : Key.values()) press(menu(), key);
        Menu menu = menu(row("A", Mark.NONE));
        assertNull(press(menu, Key.BACK));
        assertTrue(menu.closed());
    }

    @Test
    public void whatOpensComesBeforeWhatIsChosen() {
        assertEquals("Open", press(menu(row("Open", Mark.NONE), row("A", Mark.OTHER), row("B", Mark.CHOSEN)), Key.OK).title());
        assertEquals("B", press(menu(row("A", Mark.OTHER), row("B", Mark.CHOSEN)), Key.OK).title());
    }

    @Test
    public void theFocusedRowIsAlwaysSeen() {
        List<Menu.Row> rows = new ArrayList<>();
        for (int i = 0; i < 60; i++) rows.add(new Menu.Row("Part " + i / 7, "Row" + i, i % 2 == 0 ? "more" : "", Mark.values()[i % 5], () -> { }));
        Menu menu = new Menu("Long", "", "", rows);
        for (int i = 0; i < 60; i++) {
            assertTrue(DrawnText.of(menu::draw).contains("|Row" + i + "|"));
            press(menu, Key.DOWN);
        }
    }

    /** Some remotes have them all, some only the arrows; what a remote lacks is in the menus. */
    @Test
    public void theKeysOfARicherRemote() {
        assertEquals(Key.GUIDE, Keys.of(KeyEvent.KEYCODE_GUIDE));
        assertEquals(Key.INFO, Keys.of(KeyEvent.KEYCODE_INFO));
        assertEquals(Key.MENU, Keys.of(KeyEvent.KEYCODE_MENU));
        assertEquals(Key.LAST, Keys.of(KeyEvent.KEYCODE_LAST_CHANNEL));
        assertEquals(Key.NEXT, Keys.of(KeyEvent.KEYCODE_PAGE_UP));
        for (int code : new int[]{KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK, KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_TV_AUDIO_DESCRIPTION}) assertEquals(Key.TRACKS, Keys.of(code));
        for (int code : new int[]{KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_PROG_RED}) assertNull(Keys.of(code));
    }
}
