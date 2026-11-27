package com.github.auties00.smalt.image;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("DecodedPixels")
class DecodedPixelsTest {
    static DecodedPixels pixels(int width, byte[] icc) {
        return new DecodedPixels(width, 3, true, ImageFormat.PNG, Orientation.NORMAL, 4, 6, Optional.of(icc),
                Optional.empty(), Optional.empty());
    }

    @Test
    @DisplayName("is equal to a description of equal components and ICC bytes")
    void values() {
        assertEquals(pixels(2, new byte[]{1, 2}), pixels(2, new byte[]{1, 2}));
        assertEquals(pixels(2, new byte[]{1, 2}).hashCode(), pixels(2, new byte[]{1, 2}).hashCode());
        assertNotEquals(pixels(2, new byte[]{1, 2}), pixels(2, new byte[]{1, 9}));
        assertThrows(IllegalArgumentException.class, () -> pixels(0, new byte[0]));
    }
}
