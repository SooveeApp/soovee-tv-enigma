package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import online.soovee.tv.Keys.Key;

import org.junit.Test;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Where the keys lead on every screen, and that no screen fails to draw. */
public class StageTest {
    private static final long NOW = 1000 * Stage.HALF + 5 * Stage.MINUTE;
    private static final Words WORDS = new Words("Channels", "Guide", "Radios", "Favourites", "All", "Next %1$s", "None", "on %1$d", "Tracks",
            "Loading", "all", "favourites");

    private static Channel channel(int id, String name, boolean radio) {
        return new Channel(id, "tuner", String.valueOf(id), name, "TYPE_DVB_T2", radio ? "SERVICE_TYPE_AUDIO" : "SERVICE_TYPE_AUDIO_VIDEO",
                true, true, 1, id, false);
    }

    private static List<Channel> channels(int tv, int radios) {
        List<Channel> all = new ArrayList<>();
        for (int i = 1; i <= tv; i++) all.add(channel(i, "TV" + i, false));
        for (int i = 1; i <= radios; i++) all.add(channel(100 + i, "Radio" + i, true));
        return all;
    }

    private static Stage stage(int tv, int radios, List<String> favourites) {
        Stage stage = new Stage(WORDS, ZoneOffset.UTC);
        stage.channels(channels(tv, radios), favourites);
        return stage;
    }

    private static String press(Stage stage, Key... keys) {
        Stage.Act act = null;
        for (Key key : keys) {
            act = stage.key(key, NOW);
            draw(stage);
        }
        return act.what() + (act.channel() == null ? "" : " " + act.channel().name());
    }

    /** Collects what is written; also the check that drawing never fails. */
    private static String draw(Stage stage) {
        StringBuilder written = new StringBuilder();
        int[] clips = {0};
        for (int i = 0; i < 50; i++) stage.move();
        stage.draw(new Paper() {
            @Override public void box(float x, float y, float w, float h, float round, int fill, int edge, float thick) { assertTrue(w > 0 && h > 0); }
            @Override public void shade(float x, float y, float w, float h, float round, int color) { }
            @Override public void text(String text, float x, float baseline, float size, int weight, int color, float max) {
                assertNotNull(text);
                written.append(text).append('|');
            }
            @Override public float width(String text, float size, int weight) { return text.length() * size * .6f; }
            @Override public float logo(String name) { return 0; }
            @Override public void picture(String name, float x, float y, float w, float h) { }
            @Override public void clip(float x, float y, float w, float h) { clips[0]++; }
            @Override public void unclip() { clips[0]--; }
        }, NOW);
        assertEquals(0, clips[0]);
        return written.toString();
    }

    @Test
    public void favouritesThenAllChannelsThenTheTabs() {
        Stage stage = stage(20, 3, null);
        assertEquals("PLAY TV1", press(stage, Key.OK));
        assertEquals("PLAY TV3", press(stage, Key.RIGHT, Key.RIGHT, Key.OK));
        assertEquals("PLAY TV2", press(stage, Key.DOWN, Key.DOWN, Key.OK));
        assertEquals("MENU TV2", press(stage, Key.HOLD));
        assertEquals("PLAY TV3", press(stage, Key.UP, Key.UP, Key.OK));
        // Up to the tabs, two to the right are the radios.
        assertEquals("PLAY Radio2", press(stage, Key.UP, Key.RIGHT, Key.RIGHT, Key.DOWN, Key.DOWN, Key.OK));
        assertEquals("EXIT", press(stage, Key.BACK, Key.BACK));
    }

    @Test
    public void zappingGoesRoundAmongItsOwnKind() {
        Stage stage = stage(3, 2, null);
        stage.play(channel(3, "TV3", false));
        assertEquals("PLAY TV1", press(stage, Key.UP));
        assertEquals("PLAY TV2", press(stage, Key.PREVIOUS));
        stage.play(channel(102, "Radio2", true));
        assertEquals("PLAY Radio1", press(stage, Key.NEXT));
    }

    @Test
    public void theListOverThePicture() {
        Stage stage = stage(20, 0, Arrays.asList("1:4", "1:9"));
        stage.play(channel(4, "TV4", false));
        assertEquals("PLAY TV9", press(stage, Key.OK, Key.DOWN, Key.OK));
        // To the side are all of them, still on the same channel; a playing one that is no favourite opens there.
        assertEquals("PLAY TV5", press(stage, Key.BACK, Key.OK, Key.RIGHT, Key.DOWN, Key.OK));
        stage.play(channel(15, "TV15", false));
        assertEquals("PLAY TV16", press(stage, Key.OK, Key.DOWN, Key.OK));
        press(stage, Key.BACK);
        assertEquals(Stage.Over.NONE, stage.over());
        assertEquals("TV15", stage.playing().name());
    }

    @Test
    public void backLeavesThePictureStandingOnItsChannel() {
        Stage stage = stage(20, 0, null);
        stage.play(channel(12, "TV12", false));
        press(stage, Key.BACK);
        assertEquals("STOP TV12", press(stage, Key.BACK));
        stage.stopped();
        assertEquals("PLAY TV12", press(stage, Key.OK));
    }

    @Test
    public void theInformationStaysOnlyForRadios() {
        Stage stage = stage(2, 1, null);
        stage.play(channel(1, "TV1", false));
        assertEquals("TRACKS TV1", press(stage, Key.RIGHT));
        stage.hideInfo();
        assertEquals("", draw(stage));
        stage.play(channel(101, "Radio1", true));
        stage.hideInfo();
        assertTrue(draw(stage).contains("Radio1"));
        assertEquals("STOP Radio1", press(stage, Key.BACK));
    }

    @Test
    public void theGuideMovesByProgrammesAndCrossesGaps() {
        Stage stage = stage(9, 0, null);
        long start = NOW - 20 * Stage.MINUTE, half = NOW + 40 * Stage.MINUTE;
        stage.guides(Map.of("1:1", Arrays.asList(new Programme("News", start, half), new Programme("Film", half, half + 90 * Stage.MINUTE))));
        press(stage, Key.GUIDE);
        assertTrue(draw(stage).contains("News|TV1"));
        press(stage, Key.RIGHT);
        assertTrue(draw(stage).contains("Film|TV1"));
        press(stage, Key.RIGHT, Key.RIGHT, Key.RIGHT);
        assertTrue(draw(stage).contains("None|TV1"));
        press(stage, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT);
        assertTrue(draw(stage).contains("News|TV1"));
        assertEquals("PLAY TV3", press(stage, Key.DOWN, Key.DOWN, Key.OK));
        for (int i = 0; i < 400; i++) stage.key(Key.RIGHT, NOW);
        draw(stage);
    }

    @Test
    public void aGapReachesFromOneProgrammeToTheNext() {
        List<Programme> guide = Arrays.asList(new Programme("A", 0, 10), new Programme("B", 30, 40));
        assertEquals(new Programme("", 10, 30), Programme.cell(guide, 20));
        assertEquals("B", Programme.cell(guide, 30).title());
    }

    @Test
    public void typedNumbers() {
        Stage stage = stage(20, 1, null);
        stage.digit(1);
        stage.digit(2);
        assertTrue(draw(stage).contains("12|"));
        assertEquals("TV12", stage.typed().name());
        stage.digit(0);
        stage.digit(7);
        assertEquals("TV7", stage.typed().name());
        stage.digit(9);
        stage.digit(9);
        assertNull(stage.typed());
    }

    @Test
    public void aNewScanKeepsTheSelectionAndThePicture() {
        Stage stage = stage(10, 0, null);
        press(stage, Key.DOWN, Key.DOWN, Key.DOWN, Key.DOWN);
        List<Channel> after = channels(10, 0);
        after.add(0, channel(50, "New", false));
        stage.channels(after, null);
        assertEquals("PLAY TV4", press(stage, Key.OK));
        stage.play(after.get(4));
        stage.channels(after.subList(0, 3), null);
        assertEquals("PLAY New", press(stage, Key.UP));
    }

    @Test
    public void nothingToShowIsNoCrash() {
        Stage stage = new Stage(WORDS, ZoneOffset.UTC);
        for (int round = 0; round < 2; round++) {
            for (Key key : Key.values()) press(stage, key);
            for (Key key : Key.values()) press(stage, Key.GUIDE, key);
            stage.channels(Collections.emptyList(), new ArrayList<>());
        }
        stage.play(channel(1, "TV1", false));
        for (Key key : Key.values()) press(stage, key);
    }

    @Test
    public void favouritesAreChosenAndKept() {
        List<Channel> tv = channels(9, 0);
        assertEquals(Favourites.FIRST, Favourites.of(tv, Favourites.read(null)).size());
        List<String> next = Favourites.toggle(tv, null, "1:2");
        assertEquals(Arrays.asList("1:1", "1:3", "1:4", "1:5", "1:6"), next);
        next = Favourites.toggle(tv, next, "1:9");
        assertEquals(next, Favourites.read(Favourites.save(next)));
        // One that a scan has lost is not shown, and an empty choice stays empty.
        assertTrue(Favourites.of(tv, Collections.singletonList("1:77")).isEmpty());
        assertTrue(Favourites.of(tv, Favourites.read("")).isEmpty());
    }

    @Test
    public void onlyTheAerialAndNoTestCards() {
        Channel play = new Channel(5, "google", "1-1", "Filmy Play", "TYPE_OTHER", "SERVICE_TYPE_AUDIO_VIDEO", true, true, 0, 0, true);
        Channel odd = new Channel(6, "tuner", "3", "Odd", "", "", true, true, 0, 0, false);
        assertEquals(Arrays.asList(channel(1, "Nova", false), odd), Channel.aired(Arrays.asList(channel(1, "Nova", false), play, odd)));
        assertEquals(Collections.singletonList(play), Channel.aired(Collections.singletonList(play)));
        List<Channel> tidy = Names.tidy(Arrays.asList(channel(1, "Test-1", false), channel(2, "Naladte se na digitalni vysilani CRA", false),
                channel(3, "Testament", false)));
        assertEquals("Testament", tidy.get(0).name());
        assertEquals(1, tidy.size());
    }

    @Test
    public void onlyAQuickRowOfPressesWaits() {
        assertEquals(0, Zapping.pause(5000));
        assertTrue(Zapping.pause(200) > 0);
        assertFalse(Zapping.pause(200) > 500);
    }

    @Test
    public void longNamesTakeTwoLines() {
        assertEquals(Collections.singletonList("ČT1"), Tile.lines("ČT1 HD"));
        assertEquals(Arrays.asList("Barrandov", "Krimi"), Tile.lines("Barrandov Krimi"));
        assertEquals(Collections.singletonList("Seznam.cz"), Tile.lines("Seznam.cz"));
    }
}
