package online.soovee.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SharpPictureTest {
    @Test
    public void onlyAVisibleLossTurnsItOff() {
        assertFalse(SharpPicture.tooSlow(500, 0));
        assertFalse(SharpPicture.tooSlow(490, 10));
        assertTrue(SharpPicture.tooSlow(489, 11));
        assertFalse("nothing playing", SharpPicture.tooSlow(0, 0));
    }

    @Test
    public void fullHdIsLeftAlone() {
        assertTrue(SharpPicture.helps(960, 540));
        assertFalse("only twice as large has been learnt", SharpPicture.helps(1280, 720));
        assertFalse(SharpPicture.helps(1920, 1080));
        assertFalse("not known yet", SharpPicture.helps(0, 0));
    }

    @Test
    public void overwrittenPicturesCount() {
        org.junit.Assert.assertEquals(0, SharpPicture.lost(20_000_000));
        org.junit.Assert.assertEquals(1, SharpPicture.lost(40_000_000));
        org.junit.Assert.assertEquals(3, SharpPicture.lost(80_100_000));
        org.junit.Assert.assertEquals(0, SharpPicture.lost(2_000_000_000));
    }

    /** The last layer looks at a cross only: what the shader leaves out must be nothing. */
    @Test
    public void theNetworkFitsTheShader() {
        org.junit.Assert.assertEquals(36, SharpNet.W1.length);
        org.junit.Assert.assertEquals(144, SharpNet.W2.length);
        org.junit.Assert.assertEquals(144, SharpNet.W3.length);
        for (float[] base : new float[][]{SharpNet.B1, SharpNet.B2, SharpNet.B3}) org.junit.Assert.assertEquals(4, base.length);
        for (String place : new String[]{"a", "b", "c", "d", "uv", "e", "f", "g", "h"}) org.junit.Assert.assertTrue(SharpPicture.again().contains("(tex," + place + ")"));
        for (int place : new int[]{0, 2, 6, 8}) for (int i = 0; i < 16; i++) org.junit.Assert.assertEquals(0, SharpNet.W3[place * 16 + i], 0);
        for (String place : new String[]{"b", "d", "uv", "e", "g"}) org.junit.Assert.assertTrue(SharpPicture.missing().contains("(tex," + place + ")"));
        for (String place : new String[]{"a", "c", "f", "h"}) org.junit.Assert.assertFalse(SharpPicture.missing().contains("(tex," + place + ")"));
    }
}
