package online.soovee.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public class XmlGuideTest {
    private static final long NOW = XmlGuide.time("20261230120000 +0100"), HOUR = 3600_000L;

    private static Map<String, List<Programme>> read(XmlGuide.Wanted wanted, String inside) throws IOException {
        return XmlGuide.read(new ByteArrayInputStream(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv>" + inside + "</tv>").getBytes(StandardCharsets.UTF_8)), wanted, NOW);
    }

    @Test
    public void channelsAreFoundByIdAndByName() throws IOException {
        XmlGuide.Wanted wanted = new XmlGuide.Wanted();
        wanted.add("iptv:1", "Whatever", "A-One.cz");
        wanted.add("tuner:2", "ČT2 HD", "");
        wanted.add("tuner:3", "CT1 JZC T2", "");
        wanted.add("tuner:4", "Nova", "");
        wanted.add("tuner:5", "NOVA", "");
        String on = " start=\"20261230110000 +0100\" stop=\"20261230130000 +0100\"";
        Map<String, List<Programme>> guide = read(wanted, "<channel id=\"77\"><display-name lang=\"cs\">Česká dvojka</display-name><display-name>CT2</display-name></channel><channel id=\"x\"><display-name>ČT1</display-name></channel>"
                + "<programme channel=\"a-one.CZ\"" + on + "><title>A</title></programme><programme channel=\"77\"" + on + "><title lang=\"cs\">Dvě &amp; půl</title><title>Two</title><sub-title>Díl 3</sub-title>"
                + "<desc>O čem\n   to je.</desc><category>Seriál</category><category>Drama</category></programme><programme channel=\"x\"" + on + "><title>B</title></programme>"
                + "<programme channel=\"Nova.cz\"" + on + "><title>C</title></programme><programme channel=\"other\"" + on + "><title>D</title></programme>");
        assertEquals(List.of(new Programme("Dvě & půl", NOW - HOUR, NOW + HOUR, "Díl 3. O čem to je.", List.of("Seriál"))), guide.get("tuner:2"));
        assertEquals("A", guide.get("iptv:1").get(0).title());
        assertEquals("B", guide.get("tuner:3").get(0).title());
        assertEquals("C", guide.get("tuner:4").get(0).title() + (guide.get("tuner:5").size() == 1 ? "" : "?"));
        assertEquals(5, guide.size());
    }

    @Test
    public void timesAreWrittenInManyWays() {
        assertEquals(NOW, XmlGuide.time("20261230110000"));
        assertEquals(NOW, XmlGuide.time("20261230110000 UTC"));
        assertEquals(NOW, XmlGuide.time("202612301200+0100"));
        assertEquals(NOW, XmlGuide.time("20261230130000 +02:00"));
        assertThrows(IllegalArgumentException.class, () -> XmlGuide.time("soon"));
    }

    @Test
    public void theEndIsWhereTheNextBegins() throws IOException {
        XmlGuide.Wanted wanted = new XmlGuide.Wanted();
        wanted.add("k", "One", "");
        List<Programme> guide = read(wanted, "<programme channel=\"One\" start=\"20261230140000 +0100\"><title>B</title></programme><programme channel=\"One\" start=\"20261230113000 +0100\"><title>A</title></programme>"
                + "<programme channel=\"One\" start=\"20261230060000 +0100\" stop=\"20261230070000 +0100\"><title>Gone</title></programme><programme channel=\"One\" start=\"20270130060000 +0100\"><title>Far</title></programme>"
                + "<programme channel=\"One\" start=\"odd\"><title>Odd</title></programme>").get("k");
        assertEquals(2, guide.size());
        assertEquals(new Programme("A", NOW - HOUR / 2, NOW + 2 * HOUR), guide.get(0));
        assertEquals(NOW + 3 * HOUR, guide.get(1).end());
    }

    @Test
    public void halfAGuideAndAPageAreRefused() {
        assertThrows(IOException.class, () -> XmlGuide.read(new ByteArrayInputStream("<tv><programme".getBytes()), new XmlGuide.Wanted(), NOW));
        assertThrows(IOException.class, () -> XmlGuide.read(new ByteArrayInputStream("<html></html>".getBytes()), new XmlGuide.Wanted(), NOW));
    }

    @Test
    public void whatItIsAboutIsKeptBetweenStarts() {
        GuideMemory memory = new GuideMemory();
        List<Programme> guide = List.of(new Programme("A", NOW, NOW + HOUR, "O\tčem", List.of("Film", "HD")), new Programme("B", NOW + HOUR, NOW + 2 * HOUR));
        memory.learn("k", guide, NOW);
        List<Programme> back = GuideMemory.from(memory.lines(), NOW).of("k");
        assertEquals(new Programme("A", NOW, NOW + HOUR, "O čem", List.of("Film", "HD")), back.get(0));
        assertEquals(guide.get(1), back.get(1));
    }
}
