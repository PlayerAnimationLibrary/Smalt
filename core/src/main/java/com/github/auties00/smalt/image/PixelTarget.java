package com.github.auties00.smalt.image;

import java.lang.foreign.MemorySegment;

/**
 * Supplies the caller memory a decoder writes an image into, once the size of the image is known.
 *
 * <p>A decoder writes the pixels at the start of the segment as packed 8-bit R, G, B, A samples in that order, with
 * straight alpha, row after row without padding: pixel {@code (x, y)} starts at byte {@code 4 * (y * width + x)}.
 * Implementations must return a non-null, writable segment of at least {@code 4 * width * height} bytes that every
 * thread may access, since a decoder may write from its worker threads: a direct buffer's segment, or one of a
 * global, automatic or shared arena. The memory must not overlap the source being decoded, and must stay accessible
 * until the decoding call returns; it is written only before then, and the decoder keeps no reference to it.
 */
@FunctionalInterface
public interface PixelTarget {
    /**
     * Returns the memory for the pixels of an image.
     *
     * @param width the width of the pixels written, positive
     * @param height the height of the pixels written, positive
     * @return the memory the pixels are written into
     */
    MemorySegment pixels(int width, int height);
}
