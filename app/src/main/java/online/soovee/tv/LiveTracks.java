package online.soovee.tv;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The sounds and subtitles of what our own player plays, as rows of a menu. */
@UnstableApi
final class LiveTracks {
    private static final int SOUND = C.TRACK_TYPE_AUDIO, TEXT = C.TRACK_TYPE_TEXT;

    private LiveTracks() { }

    private static Menu.Mark mark(boolean chosen) {
        return chosen ? Menu.Mark.CHOSEN : Menu.Mark.OTHER;
    }

    /** @param describe keeps the description for the blind on or off, for the next channels too */
    static void rows(List<Menu.Row> rows, LivePlayer live, Consumer<Boolean> describe) {
        Player player = live.player;
        String sounds = Say.it("ZVUK", "SOUND"), texts = Say.it("TITULKY", "SUBTITLES");
        boolean describes = live.describes(), described = live.described();
        if (describes || described) rows.add(new Menu.Row(sounds, Say.it("Popis pro nevidomé", "Audio description"), describes ? Say.it("komentář přes hlavní zvuk", "a commentary over the main sound")
                : Say.it("tenhle pořad ho teď nemá", "this programme has none now"), described ? Menu.Mark.ON : Menu.Mark.OFF, () -> describe.accept(!described)));
        for (int type : new int[]{SOUND, TEXT}) {
            List<TrackSelectionOverride> picks = new ArrayList<>();
            List<Tracks.Track> facts = new ArrayList<>();
            List<String> details = new ArrayList<>();
            List<Boolean> on = new ArrayList<>();
            for (var group : player.getCurrentTracks().getGroups()) if (group.getType() == type) for (int i = 0; i < group.length; i++) {
                var f = group.getTrackFormat(i);
                // The voice alone is of no use to anybody; it is in the first line, mixed.
                if (!group.isTrackSupported(i) || type == SOUND && live.kind(f) != TransportAudio.Kind.MAIN && (describes || !live.standalone(f))) continue;
                picks.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
                on.add(group.isTrackSelected(i));
                facts.add(new Tracks.Track(f.language == null ? "" : f.language, 0, type == SOUND && live.kind(f) != TransportAudio.Kind.MAIN,
                        (f.roleFlags & C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0, false, f.label == null ? "" : f.label));
                String speakers = f.channelCount == 1 ? "mono" : f.channelCount == 2 ? "stereo" : f.channelCount == 6 ? "5.1" : f.channelCount > 0 ? f.channelCount + Say.it(" kanálů", " channels") : "";
                details.add(type == TEXT ? "" : PlaybackFacts.codec(f.sampleMimeType).replace("E-AC-3", "Dolby Digital Plus").replace("AC-3", "Dolby Digital") + (speakers.isEmpty() ? "" : " · " + speakers));
            }
            if (picks.isEmpty()) continue;
            if (type == TEXT) rows.add(new Menu.Row(texts, Say.it("Bez titulků", "No subtitles"), "", mark(!on.contains(true)), () ->
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(TEXT, true).build())));
            List<String> names = Tracks.names(facts, words(type == SOUND), Locale.forLanguageTag(Say.it("cs-CZ", "en-GB")));
            for (int i = 0; i < picks.size(); i++) {
                TrackSelectionOverride pick = picks.get(i);
                String[] name = names.get(i).split(", ", 2);
                String more = name.length > 1 ? name[1] : "";
                rows.add(new Menu.Row(type == SOUND ? sounds : texts, name[0], more + (more.isEmpty() || details.get(i).isEmpty() ? "" : " · ") + details.get(i), mark(on.get(i)), () -> {
                    if (type == SOUND) describe.accept(false);
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, false).setOverrideForType(pick).build());
                }));
            }
        }
    }

    static Tracks.Words words(boolean sound) {
        return new Tracks.Words(sound ? Say.it("Zvuk %1$d", "Sound %1$d") : Say.it("Titulky %1$d", "Subtitles %1$d"), Say.it("Původní znění", "Original sound"), Say.it("Více jazyků", "Several languages"),
                Say.it("popis pro nevidomé", "audio description"), Say.it("pro neslyšící", "for the hard of hearing"));
    }
}
