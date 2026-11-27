package com.github.auties00.smalt.image.png;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.image.PixelDensity;
import com.github.auties00.smalt.image.Rgba16Picture;
import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static com.github.auties00.smalt.testkit.image.PixelTargets.assertWritten;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers {@link PngDecoder#decodeInto}: the pixels and description it returns against those {@code decode} returns, on
 * 8-bit truecolor with alpha images under every filter, with and without interlacing, on large 8-bit truecolor
 * images converted over several batches, on a 16-bit image, an APNG and metadata, and the checks of the options and
 * of the memory a target returns. {@code PngSuiteTest} covers every color type, bit depth and color profile chunk.
 */
@DisplayName("PngDecoder.decodeInto")
class PngDecodeIntoTest {
    static RgbaPicture picture(int width, int height, long seed) {
        var picture = RgbaPicture.allocate(width, height, true);
        new Random(seed).nextBytes(picture.pixels());
        return picture;
    }

    static Stream<Arguments> rgba() {
        // 700x500 inflates to more than one staging buffer, so the image data is inflated one batch ahead
        var sizes = List.of(new int[]{1, 1}, new int[]{7, 5}, new int[]{64, 64}, new int[]{700, 500});
        return Arrays.stream(PngEncoderOptions.Filter.values()).flatMap(filter -> sizes.stream().flatMap(size ->
                Stream.of(false, true).map(interlaced -> Arguments.of(filter, size[0], size[1], interlaced))));
    }

    @ParameterizedTest(name = "{0} {1}x{2} interlaced {3}")
    @MethodSource("rgba")
    @DisplayName("writes 8-bit truecolor with alpha into native memory, byte for byte as decode")
    void sameAsDecode(PngEncoderOptions.Filter filter, int width, int height, boolean interlaced) {
        var data = PngEncoder.encode(picture(width, height, 31L * width + height),
                PngEncoderOptions.builder().filter(filter).interlaced(interlaced).build());
        assertEquals(8, data[24]);
        assertEquals(PngHeader.RGBA, data[25]);
        assertDecodedInto(data, ImageDecoderOptions.defaults());
    }

    static Stream<Arguments> converted() {
        return Stream.of(PngEncoderOptions.Filter.AVERAGE, PngEncoderOptions.Filter.PAETH)
                .flatMap(filter -> Stream.of(false, true).map(interlaced -> Arguments.of(filter, interlaced)));
    }

    @ParameterizedTest(name = "{0} interlaced {1}")
    @MethodSource("converted")
    @DisplayName("converts 8-bit truecolor into native memory over several batches, byte for byte as decode")
    void convertedSameAsDecode(PngEncoderOptions.Filter filter, boolean interlaced) {
        // 1200x800 RGB inflates to more than one staging buffer, and so does each of its last two passes, so the
        // batches are inflated ahead and pairs of scanlines of one filter meet the batch edges
        var picture = picture(1200, 800, 11);
        for (var i = 3; i < picture.pixels().length; i += 4) {
            picture.pixels()[i] = (byte) 0xFF;
        }
        var options = PngEncoderOptions.builder().filter(filter).interlaced(interlaced).build();
        var data = PngEncoder.encode(picture, options);
        assertEquals(8, data[24]);
        assertEquals(PngHeader.RGB, data[25]);
        assertDecodedInto(data, ImageDecoderOptions.defaults());
    }

    @Test
    @DisplayName("ignores the bit depth choice, writing a 16-bit image as the 8-bit picture decode returns")
    void highBitDepthIgnored() {
        var wide = Rgba16Picture.allocate(9, 7, true);
        var random = new Random(3);
        for (var i = 0; i < wide.pixels().length; i++) {
            wide.pixels()[i] = (short) random.nextInt(65536);
        }
        var data = PngEncoder.encode(wide);
        assertEquals(16, data[24]);
        assertDecodedInto(data, ImageDecoderOptions.builder().highBitDepth(true).build());
    }

    // decodes into native memory under the options and compares with what decode returns under the defaults
    static void assertDecodedInto(byte[] data, ImageDecoderOptions options) {
        var expected = PngDecoder.decode(MediaSource.of(data));
        try (var arena = Arena.ofShared()) {
            var written = new MemorySegment[1];
            var pixels = PngDecoder.decodeInto(MediaSource.of(data), options,
                    (w, h) -> written[0] = arena.allocate(4L * w * h));
            assertWritten(expected, written[0], pixels);
        }
    }

    @Test
    @DisplayName("writes into a direct buffer from a direct buffer, asking the target once and writing nothing past"
            + " the pixels")
    void directBuffer() {
        var data = PngEncoder.encode(picture(33, 17, 7), PngEncoderOptions.builder()
                .filter(PngEncoderOptions.Filter.PAETH).build());
        var expected = PngDecoder.decode(MediaSource.of(data));
        var source = ByteBuffer.allocateDirect(data.length).put(data).flip();
        var calls = new AtomicInteger();
        var buffer = new ByteBuffer[1];
        var pixels = PngDecoder.decodeInto(MediaSource.of(source), (width, height) -> {
            calls.incrementAndGet();
            buffer[0] = ByteBuffer.allocateDirect(4 * width * height + 8);
            for (var i = 0; i < buffer[0].capacity(); i++) {
                buffer[0].put(i, (byte) 0x5A);
            }
            return MemorySegment.ofBuffer(buffer[0]);
        });
        assertEquals(1, calls.get());
        var memory = MemorySegment.ofBuffer(buffer[0]);
        assertWritten(expected, memory, pixels);
        for (var i = 4L * 33 * 17; i < memory.byteSize(); i++) {
            assertEquals((byte) 0x5A, memory.get(ValueLayout.JAVA_BYTE, i), "byte " + i);
        }
    }

    @Test
    @DisplayName("decodes from a heap segment over an int array and from a read-only one, as from an array")
    void heapSegmentSources() {
        var data = PngEncoder.encode(picture(33, 17, 13));
        var ints = MemorySegment.ofArray(new int[(data.length + 3) / 4]).asSlice(0, data.length);
        MemorySegment.copy(data, 0, ints, ValueLayout.JAVA_BYTE, 0, data.length);
        var expected = PngDecoder.decode(MediaSource.of(data));
        for (var source : List.of(ints, MemorySegment.ofArray(data).asReadOnly())) {
            var picture = (RgbaPicture) PngDecoder.decode(MediaSource.of(source)).picture();
            assertArrayEquals(((RgbaPicture) expected.picture()).pixels(), picture.pixels());
            var written = new byte[4 * 33 * 17];
            var pixels = PngDecoder.decodeInto(MediaSource.of(source), (width, height) -> MemorySegment.ofArray(written));
            assertWritten(expected, MemorySegment.ofArray(written), pixels);
        }
    }

    @Test
    @DisplayName("decodes the default image of an APNG, as decode does")
    void animation() {
        var fallback = picture(16, 8, 1);
        for (var i = 3; i < fallback.pixels().length; i += 4) {
            fallback.pixels()[i] = (byte) 0xFF;
        }
        var encoder = new ApngEncoder(16, 8);
        encoder.setFallbackImage(fallback);
        encoder.addFrame(picture(16, 8, 2), 1, 10);
        encoder.addFrame(picture(16, 8, 3), 1, 10);
        var data = encoder.finish();
        var expected = PngDecoder.decode(MediaSource.of(data));
        var written = new byte[4 * 16 * 8];
        var pixels = PngDecoder.decodeInto(MediaSource.of(data), (width, height) -> MemorySegment.ofArray(written));
        assertWritten(expected, MemorySegment.ofArray(written), pixels);
        assertArrayEquals(fallback.pixels(), written);
    }

    @Test
    @DisplayName("returns the density decode returns from an image with an XMP packet, which it does not read")
    void metadata() {
        var data = PngEncoder.encode(picture(5, 3, 9), PngEncoderOptions.builder()
                .density(PixelDensity.ofDotsPerMeter(3780, 2835))
                .xmp("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"/>".getBytes(StandardCharsets.UTF_8))
                .build());
        var expected = PngDecoder.decode(MediaSource.of(data));
        assertTrue(expected.density().isPresent(), "density");
        assertTrue(expected.xmp().isPresent(), "xmp");
        var written = new byte[4 * 5 * 3];
        var pixels = PngDecoder.decodeInto(MediaSource.of(data), (width, height) -> MemorySegment.ofArray(written));
        assertWritten(expected, MemorySegment.ofArray(written), pixels);
    }

    @Nested
    @DisplayName("the memory a target returns")
    class Targets {
        final byte[] data = PngEncoder.encode(picture(9, 4, 5));

        @Test
        @DisplayName("is rejected when it is read-only, too short, confined to one thread or closed")
        void rejected() {
            assertThrows(IllegalArgumentException.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> MemorySegment.ofArray(new byte[4 * width * height]).asReadOnly()));
            assertThrows(IllegalArgumentException.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> MemorySegment.ofArray(new byte[4 * width * height - 1])));
            try (var arena = Arena.ofConfined()) {
                var failure = assertThrows(IllegalArgumentException.class, () -> PngDecoder.decodeInto(
                        MediaSource.of(data), (width, height) -> arena.allocate(4L * width * height)));
                assertTrue(failure.getMessage().contains("Arena.ofShared()"), failure.getMessage());
            }
            var closed = assertThrows(IllegalStateException.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> {
                        var arena = Arena.ofShared();
                        var memory = arena.allocate(4L * width * height);
                        arena.close();
                        return memory;
                    }));
            assertTrue(closed.getMessage().contains("the segment's arena is already closed"), closed.getMessage());
            assertThrows(NullPointerException.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> null));
        }

        @Test
        @DisplayName("is not asked for when the header is corrupt or exceeds the limits, and a target's own exception"
                + " propagates unchanged")
        void failures() {
            var calls = new AtomicInteger();
            var corrupt = Arrays.copyOf(data, 20);
            assertThrows(MediaException.Malformed.class, () -> PngDecoder.decodeInto(MediaSource.of(corrupt),
                    (width, height) -> {
                        calls.incrementAndGet();
                        return MemorySegment.ofArray(new byte[4 * width * height]);
                    }));
            var limited = ImageDecoderOptions.builder()
                    .limits(MediaLimits.builder().maxPixels(9 * 4 - 1).build())
                    .build();
            assertThrows(MediaException.LimitExceeded.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                    limited, (width, height) -> {
                        calls.incrementAndGet();
                        return MemorySegment.ofArray(new byte[4 * width * height]);
                    }));
            assertEquals(0, calls.get());
            var own = new IllegalStateException("no texture memory");
            assertSame(own, assertThrows(IllegalStateException.class, () -> PngDecoder.decodeInto(
                    MediaSource.of(data), (width, height) -> {
                        throw own;
                    })));
        }

        @Test
        @DisplayName("is not asked for when the options ask for a region or a conversion to sRGB, which decodeInto"
                + " rejects")
        void optionsRejected() {
            var calls = new AtomicInteger();
            var region = ImageDecoderOptions.builder().region(0, 0, 2, 2).build();
            var srgb = ImageDecoderOptions.builder().convertToSrgb(true).build();
            for (var options : List.of(region, srgb)) {
                assertThrows(IllegalArgumentException.class, () -> PngDecoder.decodeInto(MediaSource.of(data),
                        options, (width, height) -> {
                            calls.incrementAndGet();
                            return MemorySegment.ofArray(new byte[4 * width * height]);
                        }));
            }
            assertEquals(0, calls.get());
        }
    }
}
