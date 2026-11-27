package com.github.auties00.smalt.io;

import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.internal.io.LocalSource;
import com.github.auties00.smalt.internal.io.SegmentBacked;
import com.github.auties00.smalt.internal.io.SharedSegments;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Objects;

/**
 * Implements {@link MediaSource} over a memory segment, native or on the heap.
 *
 * <p>The segment is shared, not copied, and reads never block, so concurrent readers need no
 * synchronization; offsets are {@code long}, so a segment larger than 2 GiB is read whole. The
 * module's own parsers see the segment through {@link SegmentBacked}: they read a native one in
 * place and copy each payload they return out of it with one bulk copy, and {@link #readAll}
 * returns the segment itself. The segment belongs to the caller: {@link #close()} leaves its arena
 * open.
 */
final class SegmentMediaSource implements MediaSource, SegmentBacked, LocalSource {
    /**
     * The backing segment.
     */
    private final MemorySegment segment;

    /**
     * The segment size in bytes.
     */
    private final long size;

    /**
     * Constructs a source over {@code segment}.
     *
     * @param segment the segment to read
     * @throws NullPointerException     if {@code segment} is {@code null}
     * @throws IllegalArgumentException if the segment is confined to one thread
     * @throws IllegalStateException    if the segment's arena is already closed
     */
    SegmentMediaSource(MemorySegment segment) {
        this.segment = SharedSegments.requireShareable(segment);
        this.size = segment.byteSize();
    }

    @Override
    public long size() {
        return size;
    }

    @Override
    public int read(long position, byte[] buffer, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (position < 0) {
            throw new IndexOutOfBoundsException("negative position " + position);
        }
        if (position >= size) {
            return length == 0 ? 0 : -1;
        }
        var count = (int) Math.min(length, size - position);
        MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, position, buffer, offset, count);
        return count;
    }

    @Override
    public MemorySegment readAll(MediaLimits limits, boolean once) {
        return segment.asReadOnly();
    }

    @Override
    public MemorySegment segment() {
        return segment;
    }

    /**
     * Returns {@code true}: the bytes are in memory or in a mapped local file.
     *
     * @return {@code true}
     */
    @Override
    public boolean isLocal() {
        return true;
    }

    @Override
    public void close() {
    }
}
