/* Ports jxl-oxide 0.12.6 (crates/jxl-bitstream: the container parser). Copyright Wonwoo Choi and the jxl-oxide
   contributors; MIT License. Modified for Smalt. */
package com.github.auties00.smalt.image.jxl.internal.bitstream;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.internal.compress.BrotliDecoder;
import com.github.auties00.smalt.internal.io.ByteArrays;
import com.github.auties00.smalt.internal.io.FourCc;
import com.github.auties00.smalt.internal.limits.LimitChecks;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits a JPEG XL file into its codestream and its other boxes (ISO/IEC 18181-2).
 *
 * <p>A file is either a bare codestream, starting {@code FF 0A}, or an ISO-BMFF container
 * starting with the twelve-byte {@code JXL } signature box. In a container the codestream is one
 * {@code jxlc} box or a sequence of {@code jxlp} boxes, whose four-byte indices must count up from
 * zero with the top bit set on the last one. Every other box except {@code ftyp} and {@code jxll} is listed in
 * file order by {@link #boxes()}; a {@code brob} box is listed under the type of the box it compresses and
 * decompressed when read, and one that compresses a {@code jxl*}, {@code jbrd} or {@code brob} box is skipped.
 * The first {@code Exif} and {@code xml } (XMP) boxes, compressed or not, are read when first asked for, so a decode
 * that does not ask for them never decompresses them; one whose Brotli stream is corrupt, or whose payload exceeds
 * 32 MiB or the byte limit, is left out, since metadata never prevents decoding the image. The
 * {@code jxli} frame index is parsed, and left out when it is invalid, since it only speeds up seeking.
 *
 * <p>The file is read in place: the codestream and the payloads of the boxes are slices of it, except a codestream
 * joined from {@code jxlp} boxes, so the file must not change while the parsed view is in use. A {@code jxlc} box
 * excludes {@code jxlp} boxes, out-of-order {@code jxlp} indices are rejected, and a box whose size is zero extends
 * to the end of the file. Instances are not thread-safe.
 */
public final class JxlContainer {
    /**
     * The container signature box, {@code 00 00 00 0C 'J' 'X' 'L' ' ' 0D 0A 87 0A}.
     */
    private static final byte[] CONTAINER_SIGNATURE = {0, 0, 0, 0x0C, 'J', 'X', 'L', ' ', 0x0D, 0x0A, (byte) 0x87, 0x0A};

    /**
     * The unaligned big-endian {@code int} layout of box sizes, box types, {@code jxlp} indices and the {@code jxli}
     * tick duration.
     */
    private static final ValueLayout.OfInt INT_BE = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);

    /**
     * The largest metadata payload kept, the bound the PNG reader puts on its metadata chunks.
     */
    private static final long MAX_METADATA = 32 << 20;

    /**
     * The codestream: a slice of the parsed file, or the joined payloads of its {@code jxlp} boxes.
     */
    private final MemorySegment codestream;

    /**
     * Whether the file is a bare codestream.
     */
    private final boolean bare;

    /**
     * The first {@code Exif} box, or {@code null}.
     */
    private final Box exifSource;

    /**
     * The first {@code xml } box, or {@code null}.
     */
    private final Box xmpSource;

    /**
     * The limits of the parse with a byte limit of at most {@link #MAX_METADATA}, which bound the metadata payloads.
     */
    private final MediaLimits metadataLimits;

    /**
     * Whether the metadata boxes were read.
     */
    private boolean metadataRead;

    /**
     * The payload of the first {@code Exif} box, without its four-byte TIFF header offset, or
     * {@code null}.
     */
    private byte[] exif;

    /**
     * The payload of the first {@code Exif} box after its four-byte TIFF header offset, or
     * {@code null}.
     */
    private byte[] exifBox;

    /**
     * The payload of the first {@code xml } box, or {@code null}.
     */
    private byte[] xmp;

    /**
     * The payload of the {@code jbrd} box, or {@code null}.
     */
    private final byte[] jbrd;

    /**
     * The boxes other than the codestream, in file order.
     */
    private final List<Box> boxes;

    /**
     * The parsed {@code jxli} box, or {@code null}.
     */
    private final FrameIndex frameIndex;

    /**
     * Holds a box of the container other than the codestream.
     *
     * @param type the four-character box type; for a {@code brob} box, the type of the box it compresses
     * @param payload the stored payload, a slice of the parsed file, after the inner type of a {@code brob} box
     * @param compressed whether the payload is a Brotli stream from a {@code brob} box
     */
    public record Box(String type, MemorySegment payload, boolean compressed) {
        /**
         * Returns the payload, decompressed when the box is a {@code brob} box.
         *
         * @param limits the resource bounds, whose byte limit caps the decompressed size
         * @return a new array holding the payload
         * @throws MediaException.Malformed if the Brotli stream is corrupt
         * @throws MediaException.LimitExceeded if the decompressed payload exceeds the byte limit
         */
        public byte[] content(MediaLimits limits) {
            if (!compressed) {
                LimitChecks.checkAllocation(limits, payload.byteSize());
                return payload.toArray(ValueLayout.JAVA_BYTE);
            }
            return BrotliDecoder.decompress(payload, limits.maxBytes());
        }
    }

    /**
     * Holds the {@code jxli} frame index: the codestream offsets of frames a decoder can start from (ISO/IEC
     * 18181-2 section 9.3).
     *
     * @param ticksNumerator the numerator of the duration of a tick in seconds, positive
     * @param ticksDenominator the denominator of the duration of a tick in seconds, positive
     * @param entries the indexed frames, in codestream order, the first one the first frame
     */
    public record FrameIndex(long ticksNumerator, long ticksDenominator, List<Entry> entries) {
        /**
         * Holds one indexed frame.
         *
         * @param offset the byte offset of the frame from the start of the codestream
         * @param ticks the time from the start of this frame to the start of the next indexed one, in ticks
         * @param frames the number of displayed frames from this frame to the next indexed one
         */
        public record Entry(long offset, long ticks, long frames) {
        }
    }

    private JxlContainer(MemorySegment codestream, boolean bare, Box exifSource, Box xmpSource,
                         MediaLimits metadataLimits, byte[] jbrd, List<Box> boxes, FrameIndex frameIndex) {
        this.codestream = codestream;
        this.bare = bare;
        this.exifSource = exifSource;
        this.xmpSource = xmpSource;
        this.metadataLimits = metadataLimits;
        this.jbrd = jbrd;
        this.boxes = boxes;
        this.frameIndex = frameIndex;
    }

    /**
     * {@return whether a file starts with the {@code FF 0A} signature of a bare codestream}
     *
     * @param file the bytes to check, from the start of the file
     */
    private static boolean isBareCodestream(MemorySegment file) {
        return file.byteSize() >= 2 && file.get(ValueLayout.JAVA_BYTE, 0) == (byte) 0xFF
                && file.get(ValueLayout.JAVA_BYTE, 1) == 0x0A;
    }

    /**
     * {@return whether a file starts with the signature box of a container}
     *
     * @param file the bytes to check, from the start of the file
     */
    private static boolean hasContainerSignature(MemorySegment file) {
        if (file.byteSize() < CONTAINER_SIGNATURE.length) {
            return false;
        }
        for (var i = 0; i < CONTAINER_SIGNATURE.length; i++) {
            if (file.get(ValueLayout.JAVA_BYTE, i) != CONTAINER_SIGNATURE[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Parses a whole file in place.
     *
     * @param file the file; it must not change while the parsed view is in use
     * @param limits the resource bounds applied to concatenated partial codestreams
     * @return the parsed view, whose codestream and boxes are slices of {@code file}, except a codestream joined
     * from {@code jxlp} boxes
     * @throws MediaException.Malformed if the signature or the box structure is invalid
     * @throws MediaException.LimitExceeded if the file is 2 GiB or larger, or the codestream exceeds the limits
     */
    public static JxlContainer parse(MemorySegment file, MediaLimits limits) {
        var length = file.byteSize();
        if (length > Integer.MAX_VALUE) {
            throw new MediaException.LimitExceeded("JPEG XL file of " + length + " bytes is 2 GiB or larger");
        }
        if (isBareCodestream(file)) {
            return new JxlContainer(file, true, null, null, null, null, List.of(), null);
        }
        if (!hasContainerSignature(file)) {
            throw new MediaException.Malformed("not a JPEG XL file");
        }
        var offset = (long) CONTAINER_SIGNATURE.length;
        Box exifSource = null;
        Box xmpSource = null;
        byte[] jbrd = null;
        FrameIndex frameIndex = null;
        var boxes = new ArrayList<Box>();
        MemorySegment jxlc = null;
        List<MemorySegment> partials = null;
        var partialBytes = 0L;
        var nextPartialIndex = 0;
        var partialFinished = false;
        while (offset < length) {
            if (length - offset < 8) {
                throw new MediaException.Malformed("truncated JPEG XL box header");
            }
            var size = u32(file, offset);
            var type = FourCc.toString(file.get(INT_BE, offset + 4));
            long headerSize = 8;
            long boxSize;
            if (size == 1) {
                if (length - offset < 16) {
                    throw new MediaException.Malformed("truncated JPEG XL box header");
                }
                boxSize = (u32(file, offset + 8) << 32) | u32(file, offset + 12);
                headerSize = 16;
                if (boxSize < 16) {
                    throw new MediaException.Malformed("invalid JPEG XL box size " + boxSize);
                }
            } else if (size == 0) {
                boxSize = length - offset;
            } else {
                if (size < 8) {
                    throw new MediaException.Malformed("invalid JPEG XL box size " + size);
                }
                boxSize = size;
            }
            var payloadStart = offset + headerSize;
            var payloadEnd = Math.min(offset + boxSize, length);
            if (payloadStart > payloadEnd) {
                throw new MediaException.Malformed("truncated JPEG XL box " + type);
            }
            var payload = file.asSlice(payloadStart, payloadEnd - payloadStart);
            switch (type) {
                case "jxlc" -> {
                    if (jxlc != null || partials != null) {
                        throw new MediaException.Malformed("a JPEG XL container holds more than one codestream");
                    }
                    jxlc = payload;
                }
                case "jxlp" -> {
                    if (jxlc != null) {
                        throw new MediaException.Malformed("jxlp box after a jxlc box");
                    }
                    if (partialFinished) {
                        throw new MediaException.Malformed("jxlp box after the last partial codestream");
                    }
                    if (payload.byteSize() < 4) {
                        throw new MediaException.Malformed("truncated jxlp box");
                    }
                    var index = u32(payload, 0);
                    if ((index & 0x7FFF_FFFFL) != nextPartialIndex) {
                        throw new MediaException.Malformed("out-of-order jxlp box " + (index & 0x7FFF_FFFFL));
                    }
                    nextPartialIndex++;
                    partialFinished = (index & 0x8000_0000L) != 0;
                    if (partials == null) {
                        partials = new ArrayList<>();
                    }
                    partialBytes += payload.byteSize() - 4;
                    LimitChecks.checkAllocation(limits, partialBytes);
                    partials.add(payload.asSlice(4));
                }
                case "ftyp", "jxll" -> {
                }
                case "brob" -> {
                    if (payload.byteSize() >= 4) {
                        var inner = FourCc.toString(payload.get(INT_BE, 0));
                        if (!inner.startsWith("jxl") && !inner.equals("jbrd") && !inner.equals("brob")) {
                            boxes.add(new Box(inner, payload.asSlice(4), true));
                        }
                    }
                }
                default -> boxes.add(new Box(type, payload, false));
            }
            offset += boxSize;
        }
        for (var box : boxes) {
            switch (box.type()) {
                case "Exif" -> {
                    if (exifSource == null) {
                        exifSource = box;
                    }
                }
                case "xml " -> {
                    if (xmpSource == null) {
                        xmpSource = box;
                    }
                }
                case "jbrd" -> {
                    if (jbrd == null) {
                        jbrd = box.content(limits);
                    }
                }
                case "jxli" -> {
                    if (frameIndex == null && !box.compressed()) {
                        frameIndex = readFrameIndex(box.payload());
                    }
                }
                default -> {
                }
            }
        }
        var listed = List.copyOf(boxes);
        var metadataLimits = limits.toBuilder().maxBytes(Math.min(MAX_METADATA, limits.maxBytes())).build();
        if (jxlc != null) {
            return new JxlContainer(jxlc, false, exifSource, xmpSource, metadataLimits, jbrd, listed, frameIndex);
        }
        if (partials == null) {
            throw new MediaException.Malformed("JPEG XL container without a codestream");
        }
        var joined = MemorySegment.ofArray(new byte[(int) partialBytes]);
        var joinedBytes = 0L;
        for (var part : partials) {
            MemorySegment.copy(part, 0, joined, joinedBytes, part.byteSize());
            joinedBytes += part.byteSize();
        }
        return new JxlContainer(joined, false, exifSource, xmpSource, metadataLimits, jbrd, listed, frameIndex);
    }

    /**
     * Reads the first {@code Exif} and {@code xml } boxes, once.
     */
    private void readMetadata() {
        if (metadataRead) {
            return;
        }
        metadataRead = true;
        var payload = exifSource == null ? null : metadataContent(exifSource, metadataLimits);
        if (payload != null && payload.length >= 4) {
            var tiffOffset = ByteArrays.u32be(payload, 0);
            if (tiffOffset < payload.length - 4) {
                exif = Arrays.copyOfRange(payload, 4 + (int) tiffOffset, payload.length);
            }
            exifBox = Arrays.copyOfRange(payload, 4, payload.length);
        }
        if (xmpSource != null) {
            xmp = metadataContent(xmpSource, metadataLimits);
        }
    }

    /**
     * {@return the unsigned big-endian 32-bit integer at an offset}
     *
     * @param data the bytes
     * @param offset the offset of the integer
     */
    private static long u32(MemorySegment data, long offset) {
        return data.get(INT_BE, offset) & 0xFFFF_FFFFL;
    }

    /**
     * Reads the payload of an {@code Exif} or {@code xml } box.
     *
     * @param box an {@code Exif} or {@code xml } box, compressed or not
     * @param limits the resource bounds, whose byte limit caps the output
     * @return the payload, or {@code null} when its Brotli stream is corrupt or the payload exceeds the byte limit
     */
    private static byte[] metadataContent(Box box, MediaLimits limits) {
        try {
            return box.content(limits);
        } catch (MediaException.Malformed | MediaException.LimitExceeded exception) {
            return null;
        }
    }

    /**
     * Parses a {@code jxli} box: a variable-length frame count, the tick duration as two big-endian 32-bit
     * integers, and for every indexed frame its offset from the previous one, its duration in ticks and its
     * frame count, as variable-length integers of seven bits per byte, low bits first.
     *
     * @param payload the payload of the box
     * @return the index, or {@code null} when the payload is invalid
     */
    static FrameIndex readFrameIndex(MemorySegment payload) {
        var cursor = new long[1];
        var length = payload.byteSize();
        var count = readVarint(payload, cursor);
        if (count < 1 || count > length || length - cursor[0] < 8) {
            return null;
        }
        var numerator = u32(payload, cursor[0]);
        var denominator = u32(payload, cursor[0] + 4);
        cursor[0] += 8;
        if (numerator == 0 || denominator == 0) {
            return null;
        }
        var entries = new ArrayList<FrameIndex.Entry>((int) count);
        var position = 0L;
        for (var i = 0; i < count; i++) {
            var delta = readVarint(payload, cursor);
            var ticks = readVarint(payload, cursor);
            var frames = readVarint(payload, cursor);
            if (delta < 0 || ticks < 0 || frames < 0 || (i > 0 && delta == 0)) {
                return null;
            }
            position += delta;
            if (position < 0) {
                return null;
            }
            entries.add(new FrameIndex.Entry(position, ticks, frames));
        }
        return new FrameIndex(numerator, denominator, List.copyOf(entries));
    }

    /**
     * Reads a variable-length integer of at most 63 bits.
     *
     * @param data the bytes, read up to their end
     * @param cursor the read position, advanced past the integer
     * @return the value, or -1 when it is truncated or longer than 63 bits
     */
    private static long readVarint(MemorySegment data, long[] cursor) {
        var value = 0L;
        for (var shift = 0; shift < 63; shift += 7) {
            if (cursor[0] >= data.byteSize()) {
                return -1;
            }
            var b = data.get(ValueLayout.JAVA_BYTE, cursor[0]++) & 0xFF;
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return value < 0 ? -1 : value;
            }
        }
        return -1;
    }

    /**
     * {@return the codestream, shared: a slice of the parsed file, or the joined payloads of its {@code jxlp} boxes;
     * smaller than 2 GiB}
     */
    public MemorySegment codestream() {
        return codestream;
    }

    /**
     * {@return whether the file is a bare codestream rather than a container}
     */
    public boolean bare() {
        return bare;
    }

    /**
     * {@return the EXIF block, a TIFF structure starting with its byte-order mark, or {@code null}
     * when the file has none}
     */
    public byte[] exif() {
        readMetadata();
        return exif;
    }

    /**
     * {@return the payload of the {@code Exif} box after its four-byte TIFF header offset field, or
     * {@code null} when the file has none}
     *
     * <p>This is the form JPEG reconstruction stores in an {@code APP1} segment.
     */
    public byte[] exifBox() {
        readMetadata();
        return exifBox;
    }

    /**
     * {@return the XMP packet, or {@code null} when the file has none}
     */
    public byte[] xmp() {
        readMetadata();
        return xmp;
    }

    /**
     * {@return the JPEG bitstream reconstruction data ({@code jbrd} payload), or {@code null} when
     * the file has none}
     */
    public byte[] jbrd() {
        return jbrd;
    }

    /**
     * {@return the boxes other than the codestream, the signature, {@code ftyp} and {@code jxll}, in file order}
     */
    public List<Box> boxes() {
        return boxes;
    }

    /**
     * {@return the first box of a type, compressed or not, or {@code null} when there is none}
     *
     * @param type the four-character box type
     */
    public Box box(String type) {
        for (var box : boxes) {
            if (box.type().equals(type)) {
                return box;
            }
        }
        return null;
    }

    /**
     * {@return the frame index of the {@code jxli} box, or {@code null} when the file has none or it is invalid}
     */
    public FrameIndex frameIndex() {
        return frameIndex;
    }
}
