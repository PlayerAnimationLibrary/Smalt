package com.github.auties00.smalt.internal.io;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.io.MediaSource;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * Reads a {@link MediaSource} sequentially through a buffer, with seeking, as container parsers
 * need.
 *
 * <p>Every multi-byte read comes in big-endian and little-endian flavors and fails with
 * {@link MediaException.Malformed} when the source ends before the value is complete. A reader is
 * not thread-safe; parsers that read a source concurrently use one reader each.
 *
 * @implNote This implementation reads the array of an {@link ArrayBacked} source in place through a window whose
 * refills only move its bounds, with the positions, short reads and failures of a copied buffer, and copies any other
 * source but a native segment into a buffer of its own. It reads the native segment of a {@link SegmentBacked}
 * source directly, where {@link #readFully(byte[], int, int)} past the end fails before reading any byte and
 * {@link #view(int)} and {@link #buffers(long, long)} span the whole segment. Each read picks one of the two with a
 * branch, and a JVM that reads both kinds compiles both into every caller and leaves some native reads as calls:
 * walking fields of an array and of a native segment there took 36 percent longer than upstream, which reads every
 * source from a byte array, and twice as long through an interface the two implement, while a JVM that reads native
 * segments only walked them 34 percent faster.
 */
public final class SourceReader {
    /**
     * The default buffer size in bytes.
     */
    private static final int DEFAULT_BUFFER_SIZE = 64 * 1024;

    /**
     * The source being read.
     */
    private final MediaSource source;

    /**
     * The window or buffer the reads come from, or {@code null} when {@link #inPlace} is set.
     */
    private final Buffered buffered;

    /**
     * The native segment the reads come from, or {@code null} when {@link #buffered} is set.
     */
    private final InPlace inPlace;

    /**
     * Constructs a reader positioned at offset zero with the default buffer size.
     *
     * @param source the source to read
     * @throws NullPointerException if {@code source} is {@code null}
     */
    public SourceReader(MediaSource source) {
        this(source, DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructs a reader positioned at offset zero.
     *
     * @param source the source to read
     * @param bufferSize the buffer size in bytes; at least 16
     * @throws NullPointerException if {@code source} is {@code null}
     * @throws IllegalArgumentException if {@code bufferSize} is below 16
     */
    public SourceReader(MediaSource source, int bufferSize) {
        this.source = Objects.requireNonNull(source, "source");
        if (bufferSize < 16) {
            throw new IllegalArgumentException("buffer size " + bufferSize + " is below 16");
        }
        var segmentBacked = SegmentBacked.of(source);
        var readsInPlace = segmentBacked != null && segmentBacked.segment().isNative();
        this.inPlace = readsInPlace ? new InPlace(segmentBacked.segment()) : null;
        this.buffered = readsInPlace ? null : new Buffered(source, bufferSize);
    }

    /**
     * Returns the source being read.
     *
     * @return the source
     */
    public MediaSource source() {
        return source;
    }

    /**
     * Returns the total size of the source.
     *
     * @return the size in bytes, or {@code -1} when unknown
     */
    public long size() {
        return source.size();
    }

    /**
     * Returns the offset of the next byte to read.
     *
     * @return the absolute position
     */
    public long position() {
        return inPlace != null ? inPlace.position() : buffered.position();
    }

    /**
     * Returns whether the buffer holds every byte of a range, so that reading the range takes nothing from the
     * source; a parser over a source that reads its input once can still seek back into such a range.
     *
     * @param from the offset of the first byte of the range
     * @param to the offset just past its last byte
     * @return {@code true} when the buffer holds the range
     */
    public boolean buffers(long from, long to) {
        return inPlace != null ? inPlace.buffers(from, to) : buffered.buffers(from, to);
    }

    /**
     * Moves to an absolute offset; moving past the end is allowed and makes the next read fail.
     *
     * @param position the new absolute position; non-negative
     * @throws IllegalArgumentException if {@code position} is negative
     */
    public void seek(long position) {
        if (position < 0) {
            throw new IllegalArgumentException("negative position " + position);
        }
        if (inPlace != null) {
            inPlace.seek(position);
        } else {
            buffered.seek(position);
        }
    }

    /**
     * Advances the position.
     *
     * @param bytes the number of bytes to skip; non-negative
     * @throws IllegalArgumentException if {@code bytes} is negative
     */
    public void skip(long bytes) {
        if (bytes < 0) {
            throw new IllegalArgumentException("negative skip " + bytes);
        }
        seek(position() + bytes);
    }

    /**
     * Returns the number of bytes between the position and the end of the source.
     *
     * @return the remaining bytes, or {@link Long#MAX_VALUE} when the size is unknown
     */
    public long remaining() {
        var size = source.size();
        return size < 0 ? Long.MAX_VALUE : Math.max(0, size - position());
    }

    /**
     * Returns the number of bytes between the position and the end of the source, up to a
     * bound, reading ahead when the size of the source is unknown.
     *
     * <p>For a source of known size the result is exact. For a source of unknown size the bytes
     * are looked for: {@code atMost} is returned when that many remain, and a smaller count, exact
     * when {@code atMost} fits the buffer, when they do not.
     *
     * @param atMost the bound; non-negative
     * @return the remaining bytes, at most {@code atMost}
     */
    public long remaining(long atMost) {
        return inPlace != null ? inPlace.remaining(atMost) : buffered.remaining(atMost);
    }

    /**
     * Returns whether the position is at or past the end of the source.
     *
     * @return {@code true} when no byte can be read
     */
    public boolean atEnd() {
        return inPlace != null ? inPlace.atEnd() : buffered.atEnd();
    }

    /**
     * Reads an unsigned byte.
     *
     * @return the value, from 0 to 255
     * @throws MediaException.Malformed if the source ends first
     */
    public int u8() {
        return inPlace != null ? inPlace.u8() : buffered.u8();
    }

    /**
     * Reads an unsigned big-endian 16-bit value.
     *
     * @return the value
     * @throws MediaException.Malformed if the source ends first
     */
    public int u16be() {
        return inPlace != null ? inPlace.u16be() : buffered.u16be();
    }

    /**
     * Reads an unsigned little-endian 16-bit value.
     *
     * @return the value
     * @throws MediaException.Malformed if the source ends first
     */
    public int u16le() {
        return inPlace != null ? inPlace.u16le() : buffered.u16le();
    }

    /**
     * Reads an unsigned big-endian 24-bit value.
     *
     * @return the value
     * @throws MediaException.Malformed if the source ends first
     */
    public int u24be() {
        return inPlace != null ? inPlace.u24be() : buffered.u24be();
    }

    /**
     * Reads an unsigned little-endian 24-bit value.
     *
     * @return the value
     * @throws MediaException.Malformed if the source ends first
     */
    public int u24le() {
        return inPlace != null ? inPlace.u24le() : buffered.u24le();
    }

    /**
     * Reads an unsigned big-endian 32-bit value.
     *
     * @return the value, from 0 to {@code 2^32 - 1}
     * @throws MediaException.Malformed if the source ends first
     */
    public long u32be() {
        return inPlace != null ? inPlace.u32be() : buffered.u32be();
    }

    /**
     * Reads an unsigned little-endian 32-bit value.
     *
     * @return the value, from 0 to {@code 2^32 - 1}
     * @throws MediaException.Malformed if the source ends first
     */
    public long u32le() {
        return inPlace != null ? inPlace.u32le() : buffered.u32le();
    }

    /**
     * Reads a signed little-endian 32-bit value.
     *
     * @return the value
     * @throws MediaException.Malformed if the source ends first
     */
    public int s32le() {
        return (int) u32le();
    }

    /**
     * Reads a big-endian 64-bit value.
     *
     * @return the value as a two's-complement {@code long}
     * @throws MediaException.Malformed if the source ends first
     */
    public long u64be() {
        return (u32be() << 32) | u32be();
    }

    /**
     * Reads a little-endian 64-bit value.
     *
     * @return the value as a two's-complement {@code long}
     * @throws MediaException.Malformed if the source ends first
     */
    public long u64le() {
        var low = u32le();
        return (u32le() << 32) | low;
    }

    /**
     * Reads a four-character code such as an MP4 box type.
     *
     * @return the code as a big-endian 32-bit value
     * @throws MediaException.Malformed if the source ends first
     */
    public int fourCc() {
        return (int) u32be();
    }

    /**
     * Reads bytes into an array.
     *
     * @param target the destination
     * @param offset the index of the first byte written
     * @param length the number of bytes to read
     * @throws IndexOutOfBoundsException if the range is invalid
     * @throws MediaException.Malformed if the source ends first
     */
    public void readFully(byte[] target, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, target.length);
        if (inPlace != null) {
            inPlace.readFully(target, offset, length);
        } else {
            buffered.readFully(target, offset, length);
        }
    }

    /**
     * Reads up to {@code maxLength} bytes without copying them out of the reader, for a parser that only reads them:
     * the segment returned is a slice of the source's memory when the source is in memory, and of the reader's
     * buffer otherwise.
     *
     * <p>Fewer bytes are returned only when the source ends first or, for a source that is not a native segment, when
     * the buffer holds fewer. The parser must not write into the segment, and must not read it after the next call
     * on this reader, which may refill the buffer.
     *
     * @param maxLength the most bytes to read; positive
     * @return the bytes, at least one
     * @throws IllegalArgumentException if {@code maxLength} is not positive
     * @throws MediaException.Malformed if the position is at or past the end of the source
     */
    public MemorySegment view(int maxLength) {
        if (maxLength <= 0) {
            throw new IllegalArgumentException("view of " + maxLength + " bytes");
        }
        return inPlace != null ? inPlace.view(maxLength) : buffered.view(maxLength);
    }

    /**
     * Reads bytes into a new array after checking the count against a bound.
     *
     * @param length the number of bytes to read; non-negative
     * @param maxBytes the largest length the caller accepts
     * @return the bytes
     * @throws MediaException.Malformed if {@code length} is negative, exceeds the remaining input, or the source ends
     * first
     * @throws MediaException.LimitExceeded if {@code length} exceeds {@code maxBytes}
     */
    public byte[] bytes(long length, long maxBytes) {
        if (length < 0) {
            throw new MediaException.Malformed("negative length " + length);
        }
        if (length > maxBytes || length > Integer.MAX_VALUE - 16) {
            throw new MediaException.LimitExceeded("field of " + length + " bytes exceeds the " + maxBytes + " byte limit");
        }
        if (length > remaining()) {
            throw new MediaException.Malformed("field of " + length + " bytes at offset " + position()
                    + " runs past the end of the input");
        }
        var result = new byte[(int) length];
        readFully(result, 0, result.length);
        return result;
    }

    /**
     * The bytes of an {@link ArrayBacked} source, through a window over its array, or of any source that is not a
     * native segment, through a buffer of the reader's own. Each public method is the {@link SourceReader} method of
     * the same name, called after that method's argument checks.
     */
    private static final class Buffered {
        /**
         * The source being read.
         */
        private final MediaSource source;

        /**
         * The array holding the buffered bytes: the reader's own buffer, or the array of an
         * in-memory source.
         */
        private final byte[] data;

        /**
         * {@link #data} as a memory segment, which {@link #view(int)} slices.
         */
        private final MemorySegment dataSegment;

        /**
         * The index in {@link #data} of buffer index zero; always zero for the reader's own buffer.
         */
        private int base;

        /**
         * The buffer capacity in bytes.
         */
        private final int capacity;

        /**
         * The array behind an in-memory source, or {@code null} when the reader copies into a buffer
         * of its own.
         */
        private final ArrayBacked backing;

        /**
         * The size of an in-memory source.
         */
        private final long backingSize;

        /**
         * The source offset of buffer index zero.
         */
        private long bufferStart;

        /**
         * The number of valid bytes in the buffer.
         */
        private int bufferLength;

        /**
         * The index in the buffer of the next byte to read, which is
         * {@code data[base + index]}.
         */
        private int index;

        /**
         * Constructs the window, positioned at offset zero.
         *
         * @param source the source to read
         * @param bufferSize the buffer size in bytes; at least 16
         */
        Buffered(MediaSource source, int bufferSize) {
            this.source = source;
            this.capacity = bufferSize;
            this.backing = ArrayBacked.of(source);
            if (backing != null) {
                this.data = backing.array();
                this.backingSize = source.size();
                rebase();
            } else {
                this.data = new byte[bufferSize];
                this.backingSize = 0;
            }
            this.dataSegment = MemorySegment.ofArray(data);
        }

        /**
         * Points buffer index zero of an in-memory source at {@link #bufferStart}.
         */
        private void rebase() {
            if (backing != null && bufferStart <= backingSize) {
                base = backing.arrayOffset() + (int) bufferStart;
            }
        }

        /**
         * Refills the buffer from its current length, as a source read of up to {@code length}
         * bytes at {@code bufferStart + bufferLength} would.
         *
         * @param length the free capacity
         * @return the number of bytes added, {@code 0} when {@code length} is {@code 0}, or {@code -1} at the end of
         * the input
         */
        private int refill(int length) {
            var position = bufferStart + bufferLength;
            if (backing == null) {
                return source.read(position, data, bufferLength, length);
            }
            if (position >= backingSize) {
                return length == 0 ? 0 : -1;
            }
            return (int) Math.min(length, backingSize - position);
        }

        public long position() {
            return bufferStart + index;
        }

        public boolean buffers(long from, long to) {
            return from >= bufferStart && to <= bufferStart + bufferLength;
        }

        public void seek(long position) {
            if (position >= bufferStart && position <= bufferStart + bufferLength) {
                index = (int) (position - bufferStart);
                return;
            }
            bufferStart = position;
            bufferLength = 0;
            index = 0;
            rebase();
        }

        public long remaining(long atMost) {
            var size = source.size();
            if (size >= 0) {
                return Math.min(atMost, Math.max(0, size - position()));
            }
            if (atMost <= 0) {
                return 0;
            }
            if (atMost <= capacity) {
                tryFill((int) atMost);
                return Math.max(0, Math.min(atMost, bufferLength - index));
            }
            if (source.read(position() + atMost - 1, new byte[1], 0, 1) > 0) {
                return atMost;
            }
            tryFill(capacity);
            return Math.max(0, Math.min(atMost - 1, bufferLength - index));
        }

        public boolean atEnd() {
            return !tryFill(1);
        }

        /**
         * Buffers at least {@code needed} bytes from the position, reading as much as fits.
         *
         * @param needed the number of bytes required, at most the buffer size
         * @return {@code true} when that many bytes are available, {@code false} at the end of input
         */
        private boolean tryFill(int needed) {
            var available = bufferLength - index;
            if (available >= needed) {
                return true;
            }
            if (available > 0 && index > 0 && backing == null) {
                System.arraycopy(data, index, data, 0, available);
            }
            bufferStart += index;
            index = 0;
            bufferLength = Math.max(available, 0);
            rebase();
            while (bufferLength < needed) {
                var read = refill(capacity - bufferLength);
                if (read <= 0) {
                    return false;
                }
                bufferLength += read;
            }
            return true;
        }

        /**
         * Buffers exactly {@code needed} bytes or fails.
         *
         * @param needed the number of bytes required, at most the buffer size
         * @throws MediaException.Malformed if the source ends first
         */
        private void fill(int needed) {
            if (!tryFill(needed)) {
                throw new MediaException.Malformed("unexpected end of input at offset " + position());
            }
        }

        public int u8() {
            if (index >= bufferLength) {
                fill(1);
            }
            return data[base + index++] & 0xFF;
        }

        public int u16be() {
            fill(2);
            var at = base + index;
            var value = ((data[at] & 0xFF) << 8) | (data[at + 1] & 0xFF);
            index += 2;
            return value;
        }

        public int u16le() {
            fill(2);
            var at = base + index;
            var value = (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8);
            index += 2;
            return value;
        }

        public int u24be() {
            fill(3);
            var at = base + index;
            var value = ((data[at] & 0xFF) << 16) | ((data[at + 1] & 0xFF) << 8) | (data[at + 2] & 0xFF);
            index += 3;
            return value;
        }

        public int u24le() {
            fill(3);
            var at = base + index;
            var value = (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8) | ((data[at + 2] & 0xFF) << 16);
            index += 3;
            return value;
        }

        public long u32be() {
            fill(4);
            var at = base + index;
            var value = ((long) (data[at] & 0xFF) << 24) | ((data[at + 1] & 0xFF) << 16)
                    | ((data[at + 2] & 0xFF) << 8) | (data[at + 3] & 0xFF);
            index += 4;
            return value;
        }

        public long u32le() {
            fill(4);
            var at = base + index;
            var value = (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8)
                    | ((data[at + 2] & 0xFF) << 16) | ((long) (data[at + 3] & 0xFF) << 24);
            index += 4;
            return value;
        }

        public void readFully(byte[] target, int offset, int length) {
            var buffered = Math.min(length, bufferLength - index);
            if (buffered > 0) {
                System.arraycopy(data, base + index, target, offset, buffered);
                index += buffered;
            }
            if (buffered < length) {
                var rest = length - buffered;
                source.readFully(position(), target, offset + buffered, rest);
                seek(position() + rest);
            }
        }

        public MemorySegment view(int maxLength) {
            if (index >= bufferLength) {
                fill(1);
            }
            var count = Math.min(maxLength, bufferLength - index);
            var view = dataSegment.asSlice(base + index, count);
            index += count;
            return view;
        }
    }

    /**
     * The bytes of a {@link SegmentBacked} source whose segment is native, read straight from the segment. Each
     * public method is the {@link SourceReader} method of the same name, called after that method's argument checks.
     */
    private static final class InPlace {
        /**
         * A big-endian 16-bit value at any offset.
         */
        private static final ValueLayout.OfShort U16_BE =
                ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);

        /**
         * A little-endian 16-bit value at any offset.
         */
        private static final ValueLayout.OfShort U16_LE =
                ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

        /**
         * A big-endian 32-bit value at any offset.
         */
        private static final ValueLayout.OfInt U32_BE = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.BIG_ENDIAN);

        /**
         * A little-endian 32-bit value at any offset.
         */
        private static final ValueLayout.OfInt U32_LE =
                ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

        /**
         * The source's segment, whose offset {@code p} is source offset {@code p}.
         */
        private final MemorySegment segment;

        /**
         * The offset of the next byte to read.
         */
        private long position;

        /**
         * Constructs the window, positioned at offset zero.
         *
         * @param segment the source's segment
         */
        InPlace(MemorySegment segment) {
            this.segment = segment;
        }

        /**
         * Takes the next bytes of a value.
         *
         * @param count the number of bytes
         * @return the offset of the first
         * @throws MediaException.Malformed if the source ends first
         */
        private long take(int count) {
            var at = position;
            if (count > segment.byteSize() - at) {
                throw new MediaException.Malformed("unexpected end of input at offset " + at);
            }
            position = at + count;
            return at;
        }

        public long position() {
            return position;
        }

        public boolean buffers(long from, long to) {
            return from >= 0 && to <= segment.byteSize();
        }

        public void seek(long position) {
            this.position = position;
        }

        public long remaining(long atMost) {
            return Math.min(atMost, Math.max(0, segment.byteSize() - position));
        }

        public boolean atEnd() {
            return position >= segment.byteSize();
        }

        public int u8() {
            return segment.get(ValueLayout.JAVA_BYTE, take(1)) & 0xFF;
        }

        public int u16be() {
            return segment.get(U16_BE, take(2)) & 0xFFFF;
        }

        public int u16le() {
            return segment.get(U16_LE, take(2)) & 0xFFFF;
        }

        public int u24be() {
            var at = take(3);
            return (segment.get(U16_BE, at) & 0xFFFF) << 8 | segment.get(ValueLayout.JAVA_BYTE, at + 2) & 0xFF;
        }

        public int u24le() {
            var at = take(3);
            return segment.get(U16_LE, at) & 0xFFFF | (segment.get(ValueLayout.JAVA_BYTE, at + 2) & 0xFF) << 16;
        }

        public long u32be() {
            return segment.get(U32_BE, take(4)) & 0xFFFFFFFFL;
        }

        public long u32le() {
            return segment.get(U32_LE, take(4)) & 0xFFFFFFFFL;
        }

        public void readFully(byte[] target, int offset, int length) {
            if (length > 0 && length > segment.byteSize() - position) {
                throw new MediaException.Malformed("unexpected end of input at offset "
                        + Math.min(segment.byteSize(), position) + " while reading " + length + " bytes");
            }
            MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, position, target, offset, length);
            position += length;
        }

        public MemorySegment view(int maxLength) {
            var count = Math.min(maxLength, segment.byteSize() - position);
            if (count <= 0) {
                throw new MediaException.Malformed("unexpected end of input at offset " + position);
            }
            var view = segment.asSlice(position, count);
            position += count;
            return view;
        }
    }
}
