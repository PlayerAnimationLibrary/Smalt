package com.github.auties00.smalt.image.png;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.image.Rgba16Picture;
import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers decoding under {@link ImageDecoderOptions#exact()}: the datastreams the encoder writes, and others that hold
 * nothing but their image, decode to the pixels a decode without the option writes, and a datastream that holds more
 * than its image is refused, though it decodes without the option.
 */
@DisplayName("PNG exact decoding")
class PngExactTest {
    private static final ImageDecoderOptions EXACT = ImageDecoderOptions.builder().exact(true).build();

    // The zlib stream of a 1x1 RGBA8 image.
    private static final byte[] PIXEL = PngFiles.zlib(new byte[]{0, 1, 2, 3, 4});

    private static byte[] into(byte[] file, ImageDecoderOptions options) {
        var pixels = new byte[1][];
        PngDecoder.decodeInto(MediaSource.of(file), options,
                (width, height) -> MemorySegment.ofArray(pixels[0] = new byte[4 * width * height]));
        return pixels[0];
    }

    private static void assertRefused(byte[] file, String message) {
        into(file, ImageDecoderOptions.defaults());
        var refused = assertThrows(MediaException.Unsupported.class, () -> into(file, EXACT));
        assertTrue(refused.getMessage().contains(message), refused.getMessage());
        assertThrows(MediaException.Unsupported.class, () -> PngDecoder.decode(MediaSource.of(file), EXACT));
    }

    private static PngFiles pixel() {
        return PngFiles.create().ihdr(1, 1, 8, 6, 0);
    }

    private static RgbaPicture picture(int width, int height, boolean alpha) {
        var pixels = new byte[width * height * 4];
        new Random(width * 31L + height).nextBytes(pixels);
        if (!alpha) {
            for (var i = 3; i < pixels.length; i += 4) {
                pixels[i] = (byte) 255;
            }
        }
        return RgbaPicture.of(width, height, width * 4, pixels, alpha);
    }

    @Nested
    @DisplayName("accepts")
    class Accepts {
        static Stream<Arguments> exact() {
            return Stream.of(
                    Arguments.of("the encoder's RGBA", PngEncoder.encode(picture(300, 200, true))),
                    Arguments.of("the encoder's RGB", PngEncoder.encode(picture(64, 48, false))),
                    Arguments.of("a 1-bit gray image", PngFiles.create().ihdr(8, 1, 1, 0, 0)
                            .idat(PngFiles.zlib(new byte[]{0, (byte) 0xA5})).iend().bytes()),
                    Arguments.of("an indexed-color image with transparency", PngFiles.create().ihdr(2, 1, 8, 3, 0)
                            .chunk("PLTE", new byte[]{1, 2, 3, 4, 5, 6}).chunk("tRNS", new byte[]{(byte) 0x80})
                            .idat(PngFiles.zlib(new byte[]{0, 0, 1})).iend().bytes()),
                    Arguments.of("image data split over chunks", pixel().idat(Arrays.copyOf(PIXEL, 3))
                            .idat(Arrays.copyOfRange(PIXEL, 3, PIXEL.length)).iend().bytes()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("exact")
        @DisplayName("a datastream of nothing but its image, with the pixels a decode without the option writes")
        void exact(String name, byte[] file) {
            assertArrayEquals(into(file, ImageDecoderOptions.defaults()), into(file, EXACT));
            assertArrayEquals(((RgbaPicture) PngDecoder.decode(MediaSource.of(file)).picture()).pixels(),
                    ((RgbaPicture) PngDecoder.decode(MediaSource.of(file), EXACT).picture()).pixels());
        }

        @Test
        @DisplayName("the indexed-color datastream the encoder writes for a picture of few colors")
        void encodedPalette() {
            int[] rgba = {0x102030FF, 0x405060FF, 0x70809080, 0xA0B0C000};
            var pixels = new byte[40 * 30 * 4];
            for (var i = 0; i < 40 * 30; i++) {
                PngFiles.put32(pixels, i * 4, rgba[(i / 7 + i / 40) % rgba.length]);
            }
            var file = PngEncoder.encode(RgbaPicture.of(40, 30, 40 * 4, pixels, true));
            assertEquals(3, file[25], "the color type of an indexed-color image");
            assertArrayEquals(into(file, ImageDecoderOptions.defaults()), into(file, EXACT));
        }

        @Test
        @DisplayName("16-bit samples when decode returns them, and refuses them otherwise")
        void deepSamples() {
            var file = PngFiles.create().ihdr(1, 1, 16, 6, 0).idat(PngFiles.zlib(new byte[9])).iend().bytes();
            var wide = ImageDecoderOptions.builder().exact(true).highBitDepth(true).build();
            assertTrue(PngDecoder.decode(MediaSource.of(file), wide).picture() instanceof Rgba16Picture);
            assertRefused(file, "deeper than the 8 bits decoded");
        }
    }

    @Nested
    @DisplayName("refuses")
    class Refuses {
        @Test
        @DisplayName("an ancillary chunk before the image data")
        void chunkBefore() {
            assertRefused(PngFiles.rgbaWithChunk("tEXt", PngFiles.ascii("Comment\0text")),
                    "PNG chunk tEXt holds data the image does not use");
        }

        @Test
        @DisplayName("an ancillary chunk after the image data")
        void chunkAfter() {
            assertRefused(pixel().idat(PIXEL).chunk("tEXt", PngFiles.ascii("Comment\0text")).iend().bytes(),
                    "PNG chunk tEXt holds data the image does not use");
        }

        @Test
        @DisplayName("a PLTE chunk in a truecolor image")
        void suggestedPalette() {
            assertRefused(pixel().chunk("PLTE", new byte[]{1, 2, 3}).idat(PIXEL).iend().bytes(),
                    "PNG chunk PLTE holds data");
        }

        @Test
        @DisplayName("palette entries the bit depth cannot index")
        void longPalette() {
            assertRefused(PngFiles.create().ihdr(1, 1, 1, 3, 0).chunk("PLTE", new byte[9])
                    .idat(PngFiles.zlib(new byte[]{0, 0})).iend().bytes(), "PNG chunk PLTE holds data");
        }

        @Test
        @DisplayName("a palette color no pixel has")
        void unusedColor() {
            assertRefused(PngFiles.create().ihdr(2, 1, 8, 3, 0).chunk("PLTE", new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9})
                    .idat(PngFiles.zlib(new byte[]{0, 0, 2})).iend().bytes(), "PNG chunk PLTE holds data");
        }

        @Test
        @DisplayName("a palette color held twice")
        void repeatedColor() {
            assertRefused(PngFiles.create().ihdr(2, 1, 8, 3, 0).chunk("PLTE", new byte[]{1, 2, 3, 1, 2, 3})
                    .idat(PngFiles.zlib(new byte[]{0, 0, 1})).iend().bytes(), "PNG chunk PLTE holds data");
        }

        @Test
        @DisplayName("an empty IDAT chunk, before or after the image data")
        void emptyData() {
            assertRefused(pixel().idat(new byte[0]).idat(PIXEL).iend().bytes(), "has an empty IDAT chunk");
            assertRefused(pixel().idat(PIXEL).idat(new byte[0]).iend().bytes(), "has an empty IDAT chunk");
        }

        @Test
        @DisplayName("a tRNS chunk the image does not apply")
        void ignoredTransparency() {
            assertRefused(pixel().chunk("tRNS", new byte[6]).idat(PIXEL).iend().bytes(), "PNG chunk tRNS holds data");
        }

        @Test
        @DisplayName("a second tRNS chunk")
        void secondTransparency() {
            assertRefused(PngFiles.create().ihdr(1, 1, 8, 3, 0).chunk("PLTE", new byte[]{1, 2, 3})
                    .chunk("tRNS", new byte[]{1}).chunk("tRNS", new byte[]{2}).idat(PngFiles.zlib(new byte[]{0, 0}))
                    .iend().bytes(), "PNG chunk tRNS holds data");
        }

        @Test
        @DisplayName("image data after the zlib stream, in its chunk")
        void dataAfterStream() {
            var data = Arrays.copyOf(PIXEL, PIXEL.length + 1);
            assertRefused(pixel().idat(data).iend().bytes(), "goes on after its zlib stream");
        }

        @Test
        @DisplayName("an IDAT chunk after the zlib stream")
        void chunkAfterStream() {
            assertRefused(pixel().idat(PIXEL).idat(new byte[]{0}).iend().bytes(), "goes on after its zlib stream");
        }

        @Test
        @DisplayName("image data that ends before its zlib stream")
        void streamWithoutEnd() {
            assertRefused(pixel().idat(Arrays.copyOf(PIXEL, PIXEL.length - 4)).iend().bytes(),
                    "ends before its zlib stream");
        }

        @Test
        @DisplayName("a datastream without IEND")
        void missingEnd() {
            assertRefused(pixel().idat(PIXEL).bytes(), "ends without IEND");
        }

        @Test
        @DisplayName("an IEND chunk with data")
        void endWithData() {
            assertRefused(pixel().idat(PIXEL).chunk("IEND", new byte[]{1}).bytes(), "PNG chunk IEND holds data");
        }

        @Test
        @DisplayName("bytes after IEND")
        void bytesAfterEnd() {
            assertRefused(pixel().idat(PIXEL).iend().raw(new byte[]{0}).bytes(), "goes on after IEND");
        }
    }
}
