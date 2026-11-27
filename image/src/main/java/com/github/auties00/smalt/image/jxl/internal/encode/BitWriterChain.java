package com.github.auties00.smalt.image.jxl.internal.encode;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.io.MediaSink;

import java.util.ArrayList;
import java.util.List;

/**
 * Joins byte-aligned bit writers into one output, a codestream or a file, without copying them until the whole is
 * copied once, into an array or a sink.
 *
 * <p>Fields are written to the {@linkplain #tail() tail}; a finished writer is {@linkplain #link(JxlBitWriter)
 * linked} after it, and the next tail follows. A linked writer must not be written to again. Instances are not
 * thread-safe.
 */
public final class BitWriterChain {
    private final List<JxlBitWriter> parts = new ArrayList<>();

    private JxlBitWriter tail;

    /**
     * Constructs an empty chain.
     *
     * @param capacity the initial capacity of the first tail in bytes
     */
    public BitWriterChain(int capacity) {
        tail = new JxlBitWriter(capacity);
        parts.add(tail);
    }

    /**
     * {@return the writer that fields are written to, after every linked writer}
     */
    public JxlBitWriter tail() {
        if (tail == null) {
            tail = new JxlBitWriter(256);
            parts.add(tail);
        }
        return tail;
    }

    /**
     * Links a finished writer after the tail; the next fields go to a new tail after it.
     *
     * @param part the writer, byte-aligned, never written to again
     * @throws IllegalStateException if the tail or {@code part} is not byte-aligned
     */
    public void link(JxlBitWriter part) {
        requireAligned(part);
        parts.add(part);
        tail = null;
    }

    /**
     * Links every writer of another chain after the tail.
     *
     * @param other the chain, byte-aligned, never written to again
     * @throws IllegalStateException if the tail or a writer of {@code other} is not byte-aligned; nothing is linked
     */
    public void link(BitWriterChain other) {
        for (var part : other.parts) {
            requireAligned(part);
        }
        for (var part : other.parts) {
            link(part);
        }
    }

    private void requireAligned(JxlBitWriter part) {
        if ((tail != null && (tail.bitsWritten() & 7) != 0) || (part.bitsWritten() & 7) != 0) {
            throw new IllegalStateException("writer not byte-aligned");
        }
    }

    /**
     * {@return the number of bytes of the chain}
     *
     * @throws MediaException.LimitExceeded if the chain holds more than {@code Integer.MAX_VALUE - 8} bytes
     */
    public int byteLength() {
        var length = 0L;
        for (var part : parts) {
            length += part.byteLength();
        }
        if (length > Integer.MAX_VALUE - 8) {
            throw new MediaException.LimitExceeded("JPEG XL file of " + length + " bytes exceeds "
                    + (Integer.MAX_VALUE - 8) + " bytes");
        }
        return (int) length;
    }

    /**
     * Returns the bytes of the chain, the last one zero-padded.
     *
     * @return a new array of {@link #byteLength()} bytes
     * @throws MediaException.LimitExceeded if the chain holds more than {@code Integer.MAX_VALUE - 8} bytes
     */
    public byte[] toByteArray() {
        var out = new byte[byteLength()];
        var offset = 0;
        for (var part : parts) {
            part.copyTo(out, offset);
            offset += part.byteLength();
        }
        return out;
    }

    /**
     * Writes the bytes of the chain, the last one zero-padded, to a sink at its position.
     *
     * @param sink the destination
     * @throws MediaException.Io if writing the sink fails
     */
    public void writeTo(MediaSink sink) {
        for (var part : parts) {
            part.writeTo(sink);
        }
    }
}
