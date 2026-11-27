package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import static com.github.auties00.smalt.testkit.image.PixelTargets.assertWritten;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers {@link JxlDecoder#decodeInto}: the pixels and metadata it writes against those {@code decode} returns, on
 * conformance files and the feature vectors, and the checks of the memory a target returns.
 */
@DisplayName("JxlDecoder.decodeInto")
class JxlDecodeIntoTest {
    static byte[] input(String name) {
        if (!name.endsWith(".jxl")) {
            return JxlVectors.read(JxlVectors.find(name).input());
        }
        try (var in = JxlDecodeIntoTest.class.getResourceAsStream("/com/github/auties00/smalt/image/jxl/features/"
                + name)) {
            return in.readAllBytes();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static ImageDecoderOptions options(String mode, int width, int height) {
        var builder = ImageDecoderOptions.builder();
        for (var part : mode.split("\\+")) {
            switch (part) {
                case "whole", "keep" -> {
                }
                case "region" -> builder.region(width / 4, height / 3, width / 2, height / 3);
                case "reduced" -> builder.minSize(Math.max(1, width / 5), Math.max(1, height / 5));
                case "small" -> builder.minSize(Math.max(1, width / 16), Math.max(1, height / 16));
                default -> throw new IllegalArgumentException(part);
            }
        }
        return builder.build();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "grayscale, whole", "alpha_triangles, whole", "alpha_triangles, region", "cmyk_layers, whole",
            "lossless_pfm, whole", "patches, whole", "sunset_logo, whole", "sunset_logo, region",
            "gray-icc.jxl, whole", "gray-icc.jxl, region",
            "spot-xyb.jxl, whole", "progressive.jxl, region", "progressive.jxl, reduced",
            "progressive.jxl, region+small", "preview-vardct.jxl, reduced", "preview-vardct.jxl, region+small",
            "alpha-unsqueezed.jxl, reduced", "spot-xyb.jxl, keep", "cmyk_layers, keep", "lossless_pfm, keep",
            "grayscale, keep"
    })
    @DisplayName("writes into native memory, byte for byte, the RGBA picture decode returns, ignoring the bit depth"
            + " and channel choices")
    void sameAsDecode(String name, String mode) {
        var data = input(name);
        var info = JxlDecoder.probe(MediaSource.of(data));
        var options = options(mode, info.width(), info.height());
        var into = mode.contains("keep") ? options.toBuilder().keepChannels(true).highBitDepth(true).build() : options;
        var expected = JxlDecoder.decode(MediaSource.of(data), options);
        if (mode.contains("small")) {
            // the region is cut out of a reduced rendition, whose rectangle differs from the region's
            assertTrue(expected.picture().width() < expected.sourceWidth() / 2, "the region was decoded at full size");
        }
        try (var arena = Arena.ofShared()) {
            var written = new MemorySegment[1];
            var pixels = JxlDecoder.decodeInto(MediaSource.of(data), into,
                    (width, height) -> written[0] = arena.allocate(4L * width * height));
            assertWritten(expected, written[0], pixels);
        }
    }

    @Test
    @DisplayName("writes into a direct buffer from a direct buffer, asking the target once")
    void directBuffer() {
        var data = input("progressive.jxl");
        var expected = JxlDecoder.decode(MediaSource.of(data));
        var source = ByteBuffer.allocateDirect(data.length).put(data).flip();
        var calls = new AtomicInteger();
        var buffer = new ByteBuffer[1];
        var pixels = JxlDecoder.decodeInto(MediaSource.of(source), (width, height) -> {
            calls.incrementAndGet();
            buffer[0] = ByteBuffer.allocateDirect(4 * width * height);
            return MemorySegment.ofBuffer(buffer[0]);
        });
        assertEquals(1, calls.get());
        assertWritten(expected, MemorySegment.ofBuffer(buffer[0]), pixels);
    }

    @Nested
    @DisplayName("the memory a target returns")
    class Targets {
        final byte[] data = input("progressive.jxl");

        @Test
        @DisplayName("is rejected when it is read-only, too short, confined to one thread or closed")
        void rejected() {
            assertThrows(IllegalArgumentException.class, () -> JxlDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> MemorySegment.ofArray(new byte[4 * width * height]).asReadOnly()));
            assertThrows(IllegalArgumentException.class, () -> JxlDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> MemorySegment.ofArray(new byte[4 * width * height - 1])));
            try (var arena = Arena.ofConfined()) {
                var failure = assertThrows(IllegalArgumentException.class, () -> JxlDecoder.decodeInto(
                        MediaSource.of(data), (width, height) -> arena.allocate(4L * width * height)));
                assertTrue(failure.getMessage().contains("Arena.ofShared()"), failure.getMessage());
            }
            var closed = assertThrows(IllegalStateException.class, () -> JxlDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> {
                        var arena = Arena.ofShared();
                        var memory = arena.allocate(4L * width * height);
                        arena.close();
                        return memory;
                    }));
            assertTrue(closed.getMessage().contains("the segment's arena is already closed"), closed.getMessage());
            assertThrows(NullPointerException.class, () -> JxlDecoder.decodeInto(MediaSource.of(data),
                    (width, height) -> null));
        }

        @Test
        @DisplayName("is not asked for when the options ask for a conversion to sRGB, which decodeInto rejects")
        void srgbRejected() {
            var calls = new AtomicInteger();
            assertThrows(IllegalArgumentException.class, () -> JxlDecoder.decodeInto(MediaSource.of(data),
                    ImageDecoderOptions.builder().convertToSrgb(true).build(), (width, height) -> {
                        calls.incrementAndGet();
                        return MemorySegment.ofArray(new byte[4 * width * height]);
                    }));
            assertEquals(0, calls.get());
        }

        @Test
        @DisplayName("is not asked for when the file is corrupt, and a target's own exception propagates unchanged")
        void failures() {
            var calls = new AtomicInteger();
            assertThrows(MediaException.Malformed.class, () -> JxlDecoder.decodeInto(
                    MediaSource.of(new byte[]{(byte) 0xFF, 0x0A, 0x00}), (width, height) -> {
                        calls.incrementAndGet();
                        return MemorySegment.ofArray(new byte[4 * width * height]);
                    }));
            assertEquals(0, calls.get());
            var own = new IllegalStateException("no texture memory");
            assertSame(own, assertThrows(IllegalStateException.class, () -> JxlDecoder.decodeInto(
                    MediaSource.of(data), (width, height) -> {
                        throw own;
                    })));
        }
    }
}
