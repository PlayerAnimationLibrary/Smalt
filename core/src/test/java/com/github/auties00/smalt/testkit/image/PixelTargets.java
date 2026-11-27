package com.github.auties00.smalt.testkit.image;

import com.github.auties00.smalt.image.DecodedImage;
import com.github.auties00.smalt.image.DecodedPixels;
import com.github.auties00.smalt.image.RgbaPicture;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares what a decoder's {@code decodeInto} wrote into caller memory with the RGBA picture and the description of
 * the image its {@code decode} returns.
 */
public final class PixelTargets {
    private PixelTargets() {
    }

    public static void assertWritten(DecodedImage expected, MemorySegment written, DecodedPixels pixels) {
        var picture = (RgbaPicture) expected.picture();
        assertEquals(picture.width(), pixels.width());
        assertEquals(picture.height(), pixels.height());
        var row = new byte[picture.width() * 4];
        for (var y = 0; y < picture.height(); y++) {
            MemorySegment.copy(written, ValueLayout.JAVA_BYTE, (long) y * row.length, row, 0, row.length);
            var start = y * picture.stride();
            assertEquals(-1, Arrays.mismatch(picture.pixels(), start, start + row.length, row, 0, row.length),
                    "row " + y);
        }
        assertEquals(picture.hasAlpha(), pixels.hasAlpha());
        assertEquals(expected.format(), pixels.format());
        assertEquals(expected.orientation(), pixels.orientation());
        assertEquals(expected.sourceWidth(), pixels.sourceWidth());
        assertEquals(expected.sourceHeight(), pixels.sourceHeight());
        assertArrayEquals(expected.iccProfile().orElse(null), pixels.iccProfile().orElse(null));
        assertEquals(expected.colorProfile(), pixels.colorProfile());
        assertEquals(expected.density(), pixels.density());
    }
}
