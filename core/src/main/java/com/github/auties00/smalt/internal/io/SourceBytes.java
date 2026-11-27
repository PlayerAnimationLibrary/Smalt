package com.github.auties00.smalt.internal.io;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.internal.limits.LimitChecks;
import com.github.auties00.smalt.io.MediaSource;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;
import java.util.Objects;

/**
 * Reads a whole {@link MediaSource}, or as much of a range as it holds, into memory, as the decoders of formats
 * parsed in memory need.
 */
public final class SourceBytes {
    /**
     * The first capacity of the array that receives a source of unknown size, unless the byte limit is smaller.
     */
    private static final int CHUNK = 1 << 16;

    /**
     * Prevents instantiation.
     */
    private SourceBytes() {
        throw new AssertionError();
    }

    /**
     * Reads up to {@code length} bytes at a position, stopping early only where the source ends.
     *
     * <p>Unlike {@link MediaSource#readFully}, a short source is not an error: the count tells how
     * many bytes were stored. A negative position reads nothing.
     *
     * @param source the input
     * @param position the absolute offset of the first byte
     * @param target the destination
     * @param offset the index in {@code target} of the first byte stored
     * @param length the number of bytes wanted
     * @return the number of bytes stored at {@code target[offset]}, from 0 to {@code length}
     * @throws IndexOutOfBoundsException if the range of {@code target} is out of bounds
     * @throws MediaException.Io if reading fails
     */
    public static int readAvailable(MediaSource source, long position, byte[] target, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, target.length);
        if (position < 0) {
            return 0;
        }
        var done = 0;
        while (done < length) {
            var read = source.read(position + done, target, offset + done, length - done);
            if (read <= 0) {
                break;
            }
            done += read;
        }
        return done;
    }

    /**
     * Reads a whole source into memory.
     *
     * <p>A source of unknown size is read into an array that doubles as it fills. With
     * {@code once}, the bytes are read as {@link ForwardOnlySource#readOnce} reads them, so a
     * source that reads its input once keeps none of them; the source then cannot be read again,
     * so only the last pass over a source passes {@code true}.
     *
     * @param source the input
     * @param limits the bound on the input size
     * @param once whether this is the last read of the source
     * @return the bytes
     * @throws MediaException.Malformed if the source ends before its declared size
     * @throws MediaException.LimitExceeded if the input is larger than {@link MediaLimits#maxBytes()} or too large
     * for an array
     * @throws MediaException.Io if reading fails
     */
    public static byte[] readAll(MediaSource source, MediaLimits limits, boolean once) {
        var bytes = read(source, limits, once);
        var array = (byte[]) bytes.heapBase().orElseThrow();
        return bytes.byteSize() == array.length ? array : bytes.toArray(ValueLayout.JAVA_BYTE);
    }

    /**
     * Reads a whole source into a new array, without copying the bytes read into an array of their exact length.
     *
     * <p>A source of unknown size is read into an array that doubles as it fills, as in
     * {@link #readAll(MediaSource, MediaLimits, boolean)}.
     *
     * @param source the input
     * @param limits the bound on the input size
     * @param once whether this is the last read of the source
     * @return a writable heap segment over the bytes read, from the start of its array
     * @throws MediaException.Malformed if the source ends before its declared size
     * @throws MediaException.LimitExceeded if the input is larger than {@link MediaLimits#maxBytes()} or too large
     * for an array
     * @throws MediaException.Io if reading fails
     */
    public static MemorySegment read(MediaSource source, MediaLimits limits, boolean once) {
        var size = source.size();
        if (size >= 0) {
            LimitChecks.checkAllocation(limits, size);
            var data = new byte[(int) size];
            if (!once) {
                source.readFully(0, data, 0, data.length);
            } else if (ForwardOnlySource.readOnce(source, 0, data, 0, data.length) < data.length) {
                throw new MediaException.Malformed("unexpected end of input while reading " + data.length + " bytes");
            }
            return MemorySegment.ofArray(data);
        }
        var cap = Math.min(limits.maxBytes(), Integer.MAX_VALUE - 16);
        var data = new byte[(int) Math.min(CHUNK, cap)];
        var length = 0;
        while (true) {
            if (length == data.length) {
                if (length == cap && endsAt(source, length, once)) {
                    return MemorySegment.ofArray(data);
                }
                // passes below the cap; at the cap, the source holds more bytes than the limit allows
                LimitChecks.checkAllocation(limits, (long) length + 1);
                data = Arrays.copyOf(data, (int) Math.min((long) length * 2, cap));
            }
            if (once) {
                var read = ForwardOnlySource.readOnce(source, length, data, length, data.length - length);
                length += read;
                if (length < data.length) {
                    return MemorySegment.ofArray(data).asSlice(0, length);
                }
                continue;
            }
            var read = source.read(length, data, length, data.length - length);
            if (read < 0) {
                return MemorySegment.ofArray(data).asSlice(0, length);
            }
            length += read;
        }
    }

    /**
     * {@return whether a source ends at a position}
     *
     * <p>A source that does not end there has its byte at {@code position} read; one read once loses that byte.
     *
     * @param source the input
     * @param position the offset just past the bytes read so far
     * @param once whether the source is read as {@link ForwardOnlySource#readOnce} reads it
     */
    private static boolean endsAt(MediaSource source, long position, boolean once) {
        var probe = new byte[1];
        return (once ? ForwardOnlySource.readOnce(source, position, probe, 0, 1)
                : readAvailable(source, position, probe, 0, 1)) == 0;
    }
}
