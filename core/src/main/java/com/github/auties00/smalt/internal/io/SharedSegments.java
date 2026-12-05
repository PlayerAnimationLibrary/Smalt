package com.github.auties00.smalt.internal.io;

import java.lang.foreign.MemorySegment;
import java.util.Objects;

/**
 * Checks caller memory a codec reads or writes: that the threads using it may access it, that memory holding pixels
 * is large enough, and that memory written is writable.
 */
public final class SharedSegments {
    /**
     * A thread that is never started, through which a segment confined to some thread is told
     * apart: such a segment is not accessible by it, while a global, automatic or shared one is.
     */
    private static final Thread NON_OWNER = Thread.ofPlatform().unstarted(() -> {
    });

    /**
     * Prevents instantiation.
     */
    private SharedSegments() {
        throw new AssertionError();
    }

    /**
     * Checks that every thread may access a segment.
     *
     * <p>Codecs read their sources and write their outputs from worker threads, so a segment of a
     * confined arena would fail with {@link WrongThreadException} at its first access off the owner
     * thread; it is rejected here instead, with the reason.
     *
     * @param segment the segment to check
     * @return {@code segment}
     * @throws NullPointerException if {@code segment} is {@code null}
     * @throws IllegalArgumentException if the segment is confined to one thread
     * @throws IllegalStateException if the segment's arena is already closed
     */
    public static MemorySegment requireShareable(MemorySegment segment) {
        requireAlive(Objects.requireNonNull(segment, "segment"));
        if (!segment.isAccessibleBy(NON_OWNER)) {
            throw new IllegalArgumentException("the segment is confined to one thread, but codecs use it from worker"
                    + " threads: allocate it in a global, automatic or shared arena"
                    + " (Arena.global(), Arena.ofAuto() or Arena.ofShared())");
        }
        return segment;
    }

    /**
     * Checks the memory an encoder reads the 8-bit RGBA pixels of an image from, on the calling thread.
     *
     * @param memory the memory holding the pixels
     * @param width the width of the pixels to read
     * @param height the height of the pixels to read
     * @return {@code memory}
     * @throws NullPointerException if {@code memory} is {@code null}
     * @throws IllegalArgumentException if the memory is shorter than four bytes per pixel or confined to another
     * thread
     * @throws IllegalStateException if the memory's arena is closed
     */
    public static MemorySegment requirePixels(MemorySegment memory, int width, int height) {
        requireAlive(Objects.requireNonNull(memory, "pixels"));
        if (!memory.isAccessibleBy(Thread.currentThread())) {
            throw new IllegalArgumentException("the segment is confined to another thread");
        }
        return requireSize(memory, width, height, "the memory holds ");
    }

    /**
     * Checks the memory an encoder reads the 8-bit RGBA pixels of an image from, on worker threads too.
     *
     * @param memory the memory holding the pixels
     * @param width the width of the pixels to read
     * @param height the height of the pixels to read
     * @return {@code memory}
     * @throws NullPointerException if {@code memory} is {@code null}
     * @throws IllegalArgumentException if the memory is shorter than four bytes per pixel or confined to one thread
     * @throws IllegalStateException if the memory's arena is closed
     */
    public static MemorySegment requireSharedPixels(MemorySegment memory, int width, int height) {
        requireShareable(Objects.requireNonNull(memory, "pixels"));
        return requireSize(memory, width, height, "the memory holds ");
    }

    private static void requireAlive(MemorySegment segment) {
        if (!segment.scope().isAlive()) {
            throw new IllegalStateException("the segment's arena is already closed");
        }
    }

    /**
     * Checks the memory a {@link com.github.auties00.smalt.image.PixelTarget PixelTarget} returned for the 8-bit RGBA
     * pixels of an image.
     *
     * @param memory the memory the target returned
     * @param width the width of the pixels to write
     * @param height the height of the pixels to write
     * @return {@code memory}
     * @throws NullPointerException if {@code memory} is {@code null}
     * @throws IllegalArgumentException if the memory is read-only, shorter than four bytes per pixel or confined to
     * one thread
     * @throws IllegalStateException if the memory's arena is closed
     */
    public static MemorySegment requireTarget(MemorySegment memory, int width, int height) {
        requireShareable(Objects.requireNonNull(memory, "the target returned null"));
        if (memory.isReadOnly()) {
            throw new IllegalArgumentException("the target returned read-only memory");
        }
        return requireSize(memory, width, height, "the target returned ");
    }

    private static MemorySegment requireSize(MemorySegment memory, int width, int height, String holder) {
        var bytes = 4L * width * height;
        if (memory.byteSize() < bytes) {
            throw new IllegalArgumentException(holder + memory.byteSize() + " bytes for " + width + "x" + height
                    + " pixels, which take " + bytes);
        }
        return memory;
    }
}
