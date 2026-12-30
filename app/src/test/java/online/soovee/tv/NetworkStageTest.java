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
public class NetworkStageTest {
    private static final long NOW = 1000 * NetworkStage.HALF + 5 * NetworkStage.MINUTE;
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

    private static NetworkStage stage(int tv, int radios, List<String> favourites) {
        NetworkStage stage = new NetworkStage(WORDS, ZoneOffset.UTC);
        stage.channels(channels(tv, radios), favourites);
        return stage;
    }

    private static String press(NetworkStage stage, Key... keys) {
        NetworkStage.Act act = null;
        for (Key key : keys) {
            act = stage.key(key, NOW);
            draw(stage);
        }
        return act.what() + (act.channel() == null ? "" : " " + act.channel().name());
    }

    /** Collects what is written; also the check that drawing never fails. */
    private static String draw(NetworkStage stage) {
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

    @Test public void hbbHoldCueIsIndependentOfShortOkAndOnlyAvailableForVerifiedWatching() {
        NetworkStage stage=stage(3,0,null);
        stage.play(channel(1,"TV1",false));stage.hideInfo();
        stage.hbbHoldCue(true);assertFalse(draw(stage).contains("dlouhý stisk"));
        stage.hbbtv("HbbTV",true);
        assertTrue(stage.hbbHoldAvailable());stage.hbbHoldCue(true);
        assertTrue(draw(stage).contains("dlouhý stisk"));assertEquals(NetworkStage.Over.NONE,stage.over());
        stage.hbbHoldCue(false);assertFalse(draw(stage).contains("dlouhý stisk"));
        press(stage,Key.OK);assertEquals(NetworkStage.Over.INFO,stage.over());
        press(stage,Key.OK);assertEquals(NetworkStage.Over.LIST,stage.over());
        stage.hbbHoldCue(true);assertFalse(draw(stage).contains("dlouhý stisk"));
        stage.play(channel(2,"TV2",false));assertFalse(stage.hbbHoldAvailable());
    }

    @Test
    public void allDefaultThenFiltersAndTabs() {
        NetworkStage stage=stage(20,3,null);
        assertEquals("PLAY TV1",press(stage,Key.OK));
        assertEquals("PLAY TV3",press(stage,Key.DOWN,Key.DOWN,Key.OK));
        assertEquals("MENU TV3",press(stage,Key.HOLD));
        press(stage,Key.UP,Key.UP,Key.UP,Key.RIGHT,Key.OK);
        assertEquals(NetworkStage.View.FAVOURITES,stage.view());
        assertTrue(draw(stage).contains("Zatím žádné oblíbené"));
        assertEquals("NOTHING",press(stage,Key.OK));
        press(stage,Key.UP,Key.LEFT,Key.OK);
        assertEquals("PLAY TV1",press(stage,Key.OK));
        press(stage,Key.UP,Key.UP,Key.RIGHT,Key.RIGHT,Key.DOWN,Key.DOWN);
        assertEquals("PLAY Radio2",press(stage,Key.OK));
    }

    @Test
    public void zappingGoesRoundAmongItsOwnKind() {
        NetworkStage stage = stage(3, 2, null);
        stage.play(channel(3, "TV3", false));
        assertEquals("PLAY TV1", press(stage, Key.UP));
        assertEquals("PLAY TV2", press(stage, Key.PREVIOUS));
        stage.play(channel(102, "Radio2", true));
        assertEquals("PLAY Radio1", press(stage, Key.NEXT));
    }

    @Test
    public void theListOverThePicture() {
        NetworkStage stage = stage(20, 0, Arrays.asList("1:4", "1:9"));
        stage.selection(NetworkStage.View.FAVOURITES,"");stage.play(channel(4, "TV4", false));
        assertEquals("PLAY TV9", press(stage, Key.OK, Key.DOWN, Key.OK));
        // To the side are all of them, still on the same channel; a playing one that is no favourite opens there.
        assertEquals("PLAY TV5", press(stage, Key.BACK, Key.OK, Key.OK, Key.LEFT, Key.DOWN, Key.OK));
        stage.play(channel(15, "TV15", false));
        assertEquals("PLAY TV16", press(stage, Key.OK, Key.DOWN, Key.OK));
        press(stage, Key.BACK);
        assertEquals(NetworkStage.Over.NONE, stage.over());
        assertEquals("TV15", stage.playing().name());
    }

    @Test public void channelKeysNeverLeaveListShowing(){
        NetworkStage stage=stage(6,0,null);stage.play(channel(1,"TV1",false));press(stage,Key.OK);
        assertEquals(NetworkStage.Over.LIST,stage.over());assertEquals("PLAY TV2",press(stage,Key.NEXT));assertEquals(NetworkStage.Over.INFO,stage.over());
        stage.play(channel(2,"TV2",false));press(stage,Key.OK,Key.DOWN);assertEquals("PLAY TV3",press(stage,Key.OK));assertEquals(NetworkStage.Over.INFO,stage.over());
        stage.play(channel(3,"TV3",false));stage.hideInfo();assertEquals("PLAY TV4",press(stage,Key.UP));assertEquals(NetworkStage.Over.NONE,stage.over());
    }
    @Test
    public void backLeavesThePictureStandingOnItsChannel() {
        NetworkStage stage = stage(20, 0, null);
        stage.play(channel(12, "TV12", false));
        press(stage, Key.BACK);
        assertEquals("BROWSE TV12", press(stage, Key.BACK));
        stage.stopped();
        assertEquals("PLAY TV12", press(stage, Key.OK));
    }

    @Test
    public void theInformationStaysOnlyForRadios() {
        NetworkStage stage = stage(2, 1, null);
        stage.play(channel(1, "TV1", false));
        assertEquals("TRACKS TV1", press(stage, Key.RIGHT));
        stage.hideInfo();
        assertEquals("", draw(stage));
        stage.play(channel(101, "Radio1", true));
        stage.hideInfo();
        assertTrue(draw(stage).contains("Radio1"));
        assertEquals("BROWSE Radio1", press(stage, Key.BACK));
    }

    @Test
    public void theGuideMovesByProgrammesAndCrossesGaps() {
        NetworkStage stage = stage(9, 0, null);
        long start = NOW - 20 * NetworkStage.MINUTE, half = NOW + 40 * NetworkStage.MINUTE;
        stage.guides(Map.of("1:1", Arrays.asList(new Programme("News", start, half), new Programme("Film", half, half + 90 * NetworkStage.MINUTE))));
        press(stage, Key.GUIDE);
        assertTrue(draw(stage).contains("|News|"));
        press(stage, Key.RIGHT);
        assertTrue(draw(stage).matches("(?s).*TV1  ·  DNES [0-9:]+–[0-9:]+\\|Film\\|.*"));
        press(stage, Key.RIGHT, Key.RIGHT, Key.RIGHT);
        assertTrue(draw(stage).contains("TV1  ·  "));
        press(stage, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT, Key.LEFT);
        assertTrue(draw(stage).contains("|News|"));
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
        NetworkStage stage = stage(20, 1, null);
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
        NetworkStage stage = stage(10, 0, null);
        press(stage, Key.DOWN, Key.DOWN, Key.DOWN, Key.DOWN);
        List<Channel> after = channels(10, 0);
        after.add(0, channel(50, "New", false));
        stage.channels(after, null);
        assertEquals("PLAY TV5", press(stage, Key.OK));
        stage.play(after.get(4));
        stage.channels(after.subList(0, 3), null);
        assertEquals("PLAY New", press(stage, Key.UP));
    }

    @Test
    public void nothingToShowIsNoCrash() {
        NetworkStage stage = new NetworkStage(WORDS, ZoneOffset.UTC);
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
    private static String names(List<Channel> list){StringBuilder all=new StringBuilder();for(Channel c:list)all.append(c.name()).append(' ');return all.toString().trim();}
    @Test public void cardsGetNumbersAsTheyArePressed(){
        NetworkStage stage=stage(9,2,null);stage.arrange(new Arranging("Order",NetworkStage.Rows.MAIN,Channel.of(channels(9,2),Channel.Kind.TV),List.of()));
        assertEquals("ARRANGED",press(stage,Key.RIGHT,Key.RIGHT,Key.OK));press(stage,Key.LEFT,Key.OK);
        // From the full row down to the shorter one, and to its end.
        press(stage,Key.RIGHT,Key.RIGHT,Key.RIGHT,Key.DOWN,Key.OK);
        assertEquals("TV3 TV2 TV9 TV1 TV4 TV5 TV6 TV7 TV8",names(stage.arranging().order()));
        assertTrue(draw(stage).contains("3 z 9|"));
        press(stage,Key.UP,Key.RIGHT,Key.RIGHT,Key.OK,Key.OK);
        assertEquals("TV3 TV2 TV9",names(stage.arranging().numbered()));
        stage.digit(5);assertNull(stage.typed());
        assertEquals("NOTHING",press(stage,Key.GUIDE));assertTrue(stage.busy());
        assertEquals("VIEW_CHANGED",press(stage,Key.BACK));assertFalse(stage.busy());
        assertEquals("TV1 TV2",names(new Arranging("",NetworkStage.Rows.MAIN,Channel.of(channels(9,0),Channel.Kind.TV),channels(2,0)).numbered()));
        assertEquals("",names(new Arranging("",NetworkStage.Rows.MAIN,List.of(),channels(2,0)).order()));
    }
    @Test public void aChannelIsCarriedThroughTheList(){
        NetworkStage stage=stage(9,2,null);stage.lift(channel(2,"TV2",false));
        assertEquals("NOTHING",press(stage,Key.DOWN,Key.DOWN,Key.RIGHT,Key.RIGHT,Key.LEFT));assertEquals("TV1 TV3 TV4 TV2 TV5 TV6 TV7 TV8 TV9",names(stage.lifted()));
        stage.digit(1);assertNull(stage.typed());assertEquals("TV2 TV1 TV3 TV4 TV5 TV6 TV7 TV8 TV9",names(stage.lifted()));
        assertEquals("MOVED TV2",press(stage,Key.OK));assertEquals(0,stage.liftedAt());assertEquals(1,stage.liftedFrom());
        List<Channel> all=channels(9,2);all.add(0,all.remove(1));stage.channels(all,null);
        assertFalse(stage.busy());assertEquals("PLAY TV2",press(stage,Key.OK));
        // Back puts it where it was, and nothing is said to have moved.
        stage.lift(channel(2,"TV2",false));assertEquals("NOTHING",press(stage,Key.DOWN,Key.BACK));assertEquals("PLAY TV2",press(stage,Key.OK));
        stage.lift(channel(2,"TV2",false));assertEquals("NOTHING",press(stage,Key.DOWN,Key.UP,Key.OK));assertFalse(stage.busy());
        // A number and OK at once: the number counts and does not tune afterwards.
        stage.lift(channel(2,"TV2",false));stage.digit(4);assertEquals("MOVED TV2",press(stage,Key.OK));assertEquals(3,stage.liftedAt());assertNull(stage.typed());
    }
    @Test public void carryingOverThePictureAndAmongFavourites(){
        NetworkStage stage=stage(9,3,List.of("1:7","1:4","1:2"));stage.play(channel(4,"TV4",false));
        press(stage,Key.OK,Key.RIGHT);assertEquals(NetworkStage.Rows.FAVOURITES,stage.listed());
        stage.lift(channel(4,"TV4",false));assertEquals("MOVED TV4",press(stage,Key.UP,Key.OK));assertEquals("TV4 TV7 TV2",names(stage.lifted()));
        stage.play(channel(102,"Radio2",true));assertFalse(stage.busy());assertEquals(NetworkStage.Rows.RADIOS,stage.listed());
        stage.lift(channel(102,"Radio2",true));assertEquals("MOVED Radio2",press(stage,Key.DOWN,Key.OK));assertEquals("Radio1 Radio3 Radio2",names(stage.lifted()));
    }
    @Test public void radiosHaveNumbersOfTheirOwn(){
        NetworkStage stage=stage(9,3,null);stage.digit(2);assertEquals("TV2",stage.typed().name());
        stage.play(channel(101,"Radio1",true));stage.digit(2);assertEquals("Radio2",stage.typed().name());
        stage.digit(7);assertEquals("TV7",stage.typed().name());
    }
    @Test public void theSettingsAreOnePage(){
        NetworkStage stage=stage(10,2,null);StringBuilder done=new StringBuilder();List<Menu.Row> rows=new ArrayList<>();
        for(String one:new String[]{"Picture:Better","Picture:Voice","Channels:Order","Box:Signal","Box:Recordings","Box:Address"}){String[] part=one.split(":");rows.add(new Menu.Row(part[0],part[1],"now",Menu.Mark.NONE,()->done.append(part[1]).append(' ')));}
        stage.settings(rows,"fine");
        assertEquals("NOTHING",press(stage,Key.UP,Key.UP,Key.RIGHT,Key.RIGHT,Key.RIGHT));assertTrue(stage.isSettingsTab());
        press(stage,Key.OK,Key.OK,Key.RIGHT,Key.RIGHT,Key.DOWN,Key.DOWN,Key.DOWN,Key.OK,Key.LEFT,Key.OK,Key.LEFT,Key.OK);
        assertEquals("Better Address Order Better ",done.toString());
        for(String text:new String[]{"Picture|","Voice|now|","fine|"})assertTrue(draw(stage).contains(text));
        press(stage,Key.BACK);assertFalse(stage.isSettingsTab());
        assertEquals("MANAGE",press(stage,Key.MENU));
    }
    @Test public void theRicherRemote(){
        NetworkStage stage=stage(9,2,null);stage.play(channel(3,"TV3",false));stage.play(channel(7,"TV7",false));
        assertEquals("TRACKS TV7",press(stage,Key.MENU));assertEquals("PLAY TV3",press(stage,Key.LAST));
        assertEquals("BROWSE TV7",press(stage,Key.GUIDE));stage.stopped();assertEquals("PLAY TV7",press(stage,Key.DOWN,Key.GUIDE));
    }
    @Test public void twoStepOkResetsWithTimeoutOrBack(){
        NetworkStage stage=stage(3,0,null);stage.play(channel(1,"TV1",false));stage.hideInfo();
        assertEquals("NOTHING",press(stage,Key.OK));assertEquals(NetworkStage.Over.INFO,stage.over());assertEquals("TV1",stage.playing().name());
        stage.hideInfo();assertEquals(NetworkStage.Over.NONE,stage.over());
        assertEquals("NOTHING",press(stage,Key.OK));assertEquals(NetworkStage.Over.INFO,stage.over());
        assertEquals("NOTHING",press(stage,Key.OK));assertEquals(NetworkStage.Over.LIST,stage.over());stage.hideInfo();assertEquals(NetworkStage.Over.LIST,stage.over());
        assertEquals("NOTHING",press(stage,Key.BACK));assertEquals(NetworkStage.Over.NONE,stage.over());
        assertEquals("NOTHING",press(stage,Key.RIGHT));assertEquals(NetworkStage.Over.INFO,stage.over());assertEquals("NOTHING",press(stage,Key.OK));assertEquals(NetworkStage.Over.LIST,stage.over());
        assertEquals("PLAY TV2",press(stage,Key.DOWN,Key.OK));assertEquals(NetworkStage.Over.INFO,stage.over());
        stage.play(channel(2,"TV2",false));stage.hideInfo();assertEquals("HBBTV TV2",press(stage,Key.HOLD));assertFalse(stage.over()==NetworkStage.Over.LIST);
    }
    @Test public void holdingOkBeforeAitNeverOpensList(){
        NetworkStage stage=stage(3,0,null);stage.play(channel(1,"TV1",false));stage.hideInfo();
        assertEquals("HBBTV TV1",press(stage,Key.HOLD));
        assertEquals(NetworkStage.Over.INFO,stage.over());
        assertEquals("NOTHING",press(stage,Key.OK));
        assertEquals(NetworkStage.Over.LIST,stage.over());
        press(stage,Key.BACK);stage.hbbtv("HbbTV",true);
        assertEquals("HBBTV TV1",press(stage,Key.HOLD));
        assertFalse(stage.over()==NetworkStage.Over.LIST);
    }
    @Test public void actualDrawerFiltersNoTuningUntilExplicitStation(){
        NetworkStage stage=stage(4,0,null);
        java.util.List<Channel> all=Stations.all("C1","112","2111", "C2","113","F207");
        stage.channels(all,java.util.List.of(all.get(0).key()));stage.play(all.get(0));
        press(stage,Key.OK);
        assertEquals("NOTHING",press(stage,Key.RIGHT));
        assertEquals(NetworkStage.Over.LIST,stage.over());
        assertEquals("NOTHING",press(stage,Key.RIGHT));
        assertTrue(draw(stage).contains("MUX 21"));assertTrue(draw(stage).contains("MUX 23"));
        assertEquals("NOTHING",press(stage,Key.DOWN,Key.OK));
        assertTrue(draw(stage).contains("C2"));assertEquals(all.get(0).key(),stage.playing().key());
        assertEquals("NOTHING",press(stage,Key.BACK));assertTrue(draw(stage).contains("MUX 21"));
        assertEquals("NOTHING",press(stage,Key.OK));assertEquals("PLAY C2",press(stage,Key.OK));
        assertEquals(NetworkStage.Over.INFO,stage.over());
    }
    @Test public void overlayUsesActualGuideAndFacts(){
        NetworkStage stage=stage(2,0,null);Channel c=channel(1,"TV1",false);stage.play(c);
        stage.guides(Map.of(c.key(),List.of(new Programme("Nynější titul",NOW-60000,NOW+60000),new Programme("Příští titul",NOW+60000,NOW+120000))));
        stage.media("HEVC / H.265 · 1920×1080 · 50.00 fps (měřeno)  |  AC-3 · 6 k. · cs");
        stage.signal("MUX 21 · TSID 2111 · SNR 73 % · BER 0");stage.hbbtv("HbbTV",true);
        String text=draw(stage);assertTrue(text.contains("Nynější titul"));assertTrue(text.contains("Příští titul"));assertTrue(text.contains("1920 × 1080"));assertTrue(text.contains("SNR 73 %"));assertTrue(text.contains("BER 0"));
        press(stage,Key.OK);assertTrue(draw(stage).contains("PRÁVĚ VYSÍLÁME"));
    }
    @Test public void muxFavouriteAndPlayingUseExactlyMainNumbersAfterReorder(){
        var all=Stations.all("CT1 JM HD","112","2111", "CT1 JZČ HD","113","2111", "CT2 HD","114","2111", "Prima sport","115","0404");
        Channel jm=all.get(0),jzc=all.get(1),ct2=all.get(2),sport=all.get(3);
        NetworkStage stage=stage(0,0,null);stage.channels(all,List.of(jm.key(),jzc.key(),ct2.key()));
        assertEquals("1",stage.byKey(jzc.key()).number());assertEquals("2",stage.byKey(ct2.key()).number());assertEquals("",stage.byKey(jm.key()).number());
        stage.selection(NetworkStage.View.FAVOURITES,"");assertEquals("",stage.focused().number());press(stage,Key.DOWN);assertEquals("1",stage.focused().number());
        stage.selection(NetworkStage.View.MULTIPLEXES,NetworkCatalogue.mux(jm));assertEquals("",stage.focused().number());press(stage,Key.DOWN);assertEquals("1",stage.focused().number());press(stage,Key.DOWN);assertEquals("2",stage.focused().number());
        stage.play(ct2);assertEquals("2",stage.playing().number());press(stage,Key.OK);assertEquals("2",stage.focused().number());
        stage.play(jm);assertEquals("",stage.playing().number());assertTrue(draw(stage).contains("REG"));
        stage.regions(picked(jm.key()));stage.channels(all,List.of(jm.key(),jzc.key(),ct2.key()));assertEquals("1",stage.playing().number());assertEquals("",stage.byKey(jzc.key()).number());
        stage.digit(1);assertEquals(jm.key(),stage.typed().key());
        stage.channels(NetworkCatalogue.ordered(all,NetworkCatalogue.Order.CUSTOM,NetworkCatalogue.moveMain(all,picked(jm.key()),sport.key(),0)),List.of(jm.key(),ct2.key()));
        assertEquals("2",stage.playing().number());assertEquals("3",stage.byKey(ct2.key()).number());stage.digit(1);assertEquals(sport.key(),stage.typed().key());
    }

    private static final String STORY = "word ".repeat(400).trim();

    private static NetworkStage telling() {
        NetworkStage stage = stage(9, 2, null);
        long half = NOW + 40 * NetworkStage.MINUTE;
        stage.guides(Map.of("1:1", Arrays.asList(new Programme("News", NOW - NetworkStage.MINUTE, half, "Short.", List.of("Skryté titulky")),
                new Programme("Film", half, half + 90 * NetworkStage.MINUTE, STORY, List.of()))));
        return stage;
    }

    @Test
    public void theArrowTellsAboutTheProgramme() {
        NetworkStage stage = telling();
        stage.play(channel(1, "TV1", false));
        press(stage, Key.LEFT);
        assertTrue(draw(stage).contains("Právě vysílá|News|"));
        assertTrue(draw(stage).contains("Skryté titulky"));
        assertTrue("a station's page must not take the keys", stage.covering());
        press(stage, Key.DOWN);
        assertEquals("Film", stage.about().shown().title());
        assertTrue(draw(stage).contains("OK celý popis"));
        // The whole text: the arrows read it, Back leads to the short one and out.
        press(stage, Key.OK);
        assertFalse(draw(stage).contains("DÁL NA"));
        press(stage, Key.DOWN, Key.BACK);
        assertEquals("Film", stage.about().shown().title());
        press(stage, Key.BACK);
        assertNull(stage.about());
        assertEquals("TV1", stage.playing().name());
        // The key of a TV remote opens it too, and the channel keys still change channels.
        press(stage, Key.INFO);
        assertNotNull(stage.about());
        assertEquals("PLAY TV2", press(stage, Key.NEXT));
        assertNull(stage.about());
    }

    @Test
    public void aChannelWithoutAGuideHasAnEmptyPanel() {
        NetworkStage stage = telling();
        stage.play(channel(3, "TV3", false));
        press(stage, Key.INFO);
        assertTrue(draw(stage).contains("Program není k dispozici"));
        press(stage, Key.UP, Key.DOWN, Key.OK, Key.LEFT);
        assertNull(stage.about());
    }

    @Test
    public void theChannelPlaysOnInTheSmallWindow() {
        NetworkStage stage = telling();
        assertNull(stage.window());
        stage.play(channel(4, "TV4", false));
        assertNull(stage.window());
        stage.hideInfo();
        assertEquals("BROWSE TV4", press(stage, Key.BACK));
        assertNull(stage.playing());
        assertEquals("TV4", stage.behind().name());
        assertEquals(360, stage.window()[2], 0);
        assertTrue(draw(stage).contains("HRAJE  ·  TV4"));
        assertEquals("PLAY TV5", press(stage, Key.DOWN, Key.OK));
        assertFalse(stage.back(channel(5, "TV5", false)));
        // Settings have no place for it; it waits in the corner.
        stage.homeTab();
        assertEquals(4, stage.window()[2], 0);
        assertTrue(stage.back(channel(4, "TV4", false)));
        assertEquals("TV4", stage.playing().name());
        assertNull(stage.window());
    }

    @Test
    public void theGuideOpenedFromThePictureLeadsBackToIt() {
        NetworkStage stage = telling();
        stage.play(channel(1, "TV1", false));
        assertEquals("BROWSE TV1", press(stage, Key.GUIDE));
        assertEquals(338, stage.window()[2], 0);
        assertTrue(draw(stage).contains("Zpět k obrazu"));
        // Whatever is looked at, the small picture says what it shows.
        press(stage, Key.DOWN);
        assertTrue(draw(stage).contains("HRAJE  ·  TV1|News|"));
        press(stage, Key.UP);
        // One that is still to come is told about, not played.
        assertEquals("NOTHING", press(stage, Key.RIGHT, Key.OK));
        assertEquals("Film", stage.about().shown().title());
        press(stage, Key.BACK);
        assertEquals("PLAY TV1", press(stage, Key.BACK));
        assertTrue(stage.back(channel(1, "TV1", false)));
        // From another tab Back goes the usual way.
        press(stage, Key.GUIDE, Key.UP, Key.RIGHT, Key.LEFT, Key.DOWN);
        assertEquals("NOTHING", press(stage, Key.BACK));
    }

    @Test
    public void channelKeysTurnTheGuideByDays() {
        NetworkStage stage = telling();
        press(stage, Key.GUIDE, Key.NEXT);
        assertTrue(draw(stage).contains("ZÍTRA"));
        press(stage, Key.PREVIOUS, Key.PREVIOUS);
        assertTrue(draw(stage).contains("|News|"));
    }

    @Test
    public void aRadioHasItsOwnScreen() {
        NetworkStage stage = telling();
        stage.play(channel(102, "Radio2", true));
        stage.hideInfo();
        String drawn = draw(stage);
        assertTrue(drawn.contains("PRÁVĚ VYSÍLÁ"));
        assertTrue(drawn.contains("Radio1"));
        assertEquals("BROWSE Radio2", press(stage, Key.BACK));
        assertTrue(draw(stage).contains("Živá rádia"));
    }

    @Test
    public void aRadiosPageTakesThePlaceOfItsScreen() {
        NetworkStage stage = telling();
        stage.play(channel(102, "Radio2", true));
        assertFalse(draw(stage).contains("HbbTV"));
        stage.hbbtv("HbbTV", true);
        assertTrue(draw(stage).contains("podrž OK · HbbTV"));
        stage.paged(true);
        assertFalse(draw(stage).contains("PRÁVĚ VYSÍLÁ"));
        stage.paged(false);
        assertTrue(draw(stage).contains("PRÁVĚ VYSÍLÁ"));
    }

    @Test
    public void theArrowOpensTheGuideOfThatChannelAndBackLeadsToTheList() {
        NetworkStage stage = telling();
        press(stage, Key.DOWN, Key.DOWN, Key.RIGHT);
        assertTrue(draw(stage).contains("Zpět na kanály"));
        assertTrue(draw(stage).contains("TV3  ·  DNES"));
        press(stage, Key.DOWN, Key.BACK);
        assertTrue(draw(stage).contains("PRÁVĚ NA TV4"));
        assertEquals("PLAY TV4", press(stage, Key.OK));
    }
    private static Regions picked(String key){return Regions.of(List.of(key),List.of(),List.of());}

    /** From the cards to the list they made; holding OK takes the channel along to be moved. */
    @Test public void afterTheNumbersComesTheList(){
        NetworkStage stage=stage(9,2,null);List<Channel> tv=Channel.of(channels(9,2),Channel.Kind.TV);
        stage.arrange(new Arranging("",NetworkStage.Rows.MAIN,tv,List.of()));
        assertEquals("NOTHING",press(stage,Key.BACK));assertFalse(stage.busy());
        stage.arrange(new Arranging("",NetworkStage.Rows.MAIN,tv,List.of()));
        assertEquals("VIEW_CHANGED",press(stage,Key.OK,Key.BACK));assertFalse(stage.busy());assertEquals(NetworkStage.Rows.MAIN,stage.listed());
        stage=stage(9,3,null);stage.arrange(new Arranging("",NetworkStage.Rows.RADIOS,Channel.of(channels(9,3),Channel.Kind.RADIO),List.of()));
        press(stage,Key.OK,Key.BACK);assertEquals(NetworkStage.Rows.RADIOS,stage.listed());
    }
    /** Held among the cards, a channel is carried there; the numbers go by the places. */
    @Test public void aCardIsCarriedAmongTheOthers(){
        NetworkStage stage=stage(9,2,null);List<Channel> tv=Channel.of(channels(9,2),Channel.Kind.TV);
        stage.arrange(new Arranging("",NetworkStage.Rows.MAIN,tv,List.of(tv.get(4),tv.get(2),tv.get(0))));Arranging cards=stage.arranging();
        // Stands on TV2, the first without a number; the cards are laid out as ordered: 5 3 1 2 4 6 7 8 9.
        assertEquals("TV2",cards.focused().name());assertEquals("NOTHING",press(stage,Key.HOLD));assertTrue(cards.held());
        assertTrue(draw(stage).contains("OK položit"));
        assertEquals("ARRANGED",press(stage,Key.LEFT,Key.LEFT,Key.OK));assertEquals("TV5 TV2 TV3 TV1 TV4 TV6 TV7 TV8 TV9",names(cards.order()));assertEquals("TV5 TV2 TV3 TV1",names(cards.numbered()));
        // Down a row, out of the numbered ones; one place aside among the rest gives nobody a number.
        assertEquals("ARRANGED",press(stage,Key.HOLD,Key.DOWN,Key.OK));assertEquals("TV5 TV3 TV1 TV4 TV6 TV7 TV8 TV9 TV2",names(cards.order()));assertEquals("TV5 TV3 TV1",names(cards.numbered()));
        assertEquals("ARRANGED",press(stage,Key.HOLD,Key.LEFT,Key.OK));assertEquals("TV5 TV3 TV1 TV4 TV6 TV7 TV8 TV2 TV9",names(cards.order()));assertEquals(3,cards.numbered().size());
        // Back returns it and stays among the cards; put where it was it has not moved.
        assertEquals("NOTHING",press(stage,Key.HOLD,Key.UP,Key.BACK));assertTrue(stage.busy());assertEquals("TV5 TV3 TV1 TV4 TV6 TV7 TV8 TV2 TV9",names(cards.order()));
        assertEquals("NOTHING",press(stage,Key.HOLD,Key.OK));assertFalse(cards.held());
        assertEquals("VIEW_CHANGED",press(stage,Key.BACK));assertFalse(stage.busy());
        // Moving alone is enough to be shown the list.
        stage.arrange(new Arranging("",NetworkStage.Rows.MAIN,tv,List.of()));press(stage,Key.HOLD,Key.RIGHT,Key.OK);assertEquals("",names(stage.arranging().numbered()));assertEquals("VIEW_CHANGED",press(stage,Key.BACK));
    }
    /** Numbers given before stay on their channels when the cards are laid out in another order. */
    @Test public void numbersFollowTheirCards(){
        List<Channel> tv=channels(5,0);Arranging cards=new Arranging("",NetworkStage.Rows.MAIN,tv,List.of(tv.get(3),tv.get(0)));
        assertEquals("TV4 TV1",names(cards.numbered()));assertEquals("TV4 TV1 TV2 TV3 TV5",names(cards.order()));assertEquals("TV2",cards.focused().name());
    }
}
