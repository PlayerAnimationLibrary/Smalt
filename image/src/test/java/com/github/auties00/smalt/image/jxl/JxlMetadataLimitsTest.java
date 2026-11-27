package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the Brotli-compressed {@code Exif} and {@code xml } boxes of a container: read only when the metadata is asked
 * for, and left out when they expand past 32 MiB.
 */
@DisplayName("JPEG XL metadata boxes")
class JxlMetadataLimitsTest {
    // 46 bytes of Brotli (brotli -q 11) expanding to 33 MiB and 12 bytes: a zero TIFF offset, a little-endian TIFF
    // header and zeros.
    private static final byte[] EXIF_BOMB = HexFormat.of().parseHex(
            "cfffff7ff8a701925410c6818100b0f7ff5037fcffff877f02200e0b0074efff73010002ff04401c160118df3f00");

    // The Brotli stream of a zero TIFF offset followed by a little-endian TIFF header with an empty directory.
    private static final byte[] EXIF = HexFormat.of().parseHex("a18800c03f0d90a482300c0a0480ba01");

    private static final byte[] TIFF = HexFormat.of().parseHex("49492a0008000000000000000000");

    // The Brotli stream of the XMP packet below.
    private static final byte[] XMP = HexFormat.of().parseHex(
            "219000043c783a786d706d65746120786d6c6e733a783d2261646f62653a6e733a6d6574612f222f3e03");

    private static final String XMP_PACKET = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"/>";

    private static byte[] container(String type, byte[] compressed) {
        var codestream = JxlEncoder.encode(RgbaPicture.allocate(8, 8, true), JxlEncoderOptions.lossless());
        var out = new ByteArrayOutputStream();
        out.writeBytes(HexFormat.of().parseHex("0000000c4a584c200d0a870a"));
        box(out, "ftyp", "jxl \0\0\0\0jxl ".getBytes(StandardCharsets.ISO_8859_1));
        var brob = new ByteArrayOutputStream();
        brob.writeBytes(type.getBytes(StandardCharsets.ISO_8859_1));
        brob.writeBytes(compressed);
        box(out, "brob", brob.toByteArray());
        box(out, "jxlc", codestream);
        return out.toByteArray();
    }

    private static void box(ByteArrayOutputStream out, String type, byte[] payload) {
        var size = 8 + payload.length;
        out.write(size >>> 24);
        out.write(size >>> 16);
        out.write(size >>> 8);
        out.write(size);
        out.writeBytes(type.getBytes(StandardCharsets.ISO_8859_1));
        out.writeBytes(payload);
    }

    private static long allocated(Runnable body) throws ReflectiveOperationException {
        var threads = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean")
                .invoke(null);
        var meter = Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes");
        var before = (long) meter.invoke(threads);
        body.run();
        return (long) meter.invoke(threads) - before;
    }

    @Test
    @DisplayName("probe and decodeInto never decompress it, and decode leaves out one that expands past 32 MiB")
    void bomb() throws ReflectiveOperationException {
        var file = container("Exif", EXIF_BOMB);
        var decoded = JxlDecoder.decode(MediaSource.of(file));
        assertEquals(8, decoded.picture().width());
        assertTrue(decoded.exif().isEmpty(), "the payload past 32 MiB is left out");
        var probe = allocated(() -> JxlDecoder.probe(MediaSource.of(file)));
        assertTrue(probe < 8 << 20, "probe allocated " + probe + " bytes");
        var into = allocated(() -> JxlDecoder.decodeInto(MediaSource.of(file),
                (width, height) -> MemorySegment.ofArray(new byte[4 * width * height])));
        assertTrue(into < 8 << 20, "decodeInto allocated " + into + " bytes");
    }

    @Test
    @DisplayName("decode decompresses it, and a compressed xml box, when it returns the metadata")
    void compressed() {
        assertArrayEquals(TIFF, JxlDecoder.decode(MediaSource.of(container("Exif", EXIF))).exif().orElseThrow());
        assertArrayEquals(XMP_PACKET.getBytes(StandardCharsets.UTF_8),
                JxlDecoder.decode(MediaSource.of(container("xml ", XMP))).xmp().orElseThrow());
    }
}
