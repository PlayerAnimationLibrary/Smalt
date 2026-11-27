/* Ports jxl-oxide 0.12.6 (crates/jxl-frame: the section readers). Copyright Wonwoo Choi and the jxl-oxide
   contributors; MIT License. Modified for Smalt. */
package com.github.auties00.smalt.image.jxl.internal.frame;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.image.jxl.internal.bitstream.JxlBitReader;
import com.github.auties00.smalt.image.jxl.internal.header.FrameHeader;
import com.github.auties00.smalt.image.jxl.internal.header.Toc;

import java.lang.foreign.MemorySegment;

/**
 * Gives access to the sections of a frame's data through its table of contents.
 *
 * <p>A frame with a single section stores everything in it, read in order from one shared
 * reader; otherwise every section gets its own reader over its byte range, so sections can be
 * decoded concurrently.
 */
public final class Sections {
    /**
     * The codestream, smaller than 2 GiB.
     */
    private final MemorySegment codestream;

    /**
     * The table of contents.
     */
    private final Toc toc;

    /**
     * The number of LF groups.
     */
    private final int numLfGroups;

    /**
     * The number of groups.
     */
    private final int numGroups;

    /**
     * The last reader created over each section, in logical order, or {@code null} for a section none was created
     * over; each entry is written by the thread that decodes its section.
     */
    private final JxlBitReader[] readers;

    /**
     * The shared reader of a single-section frame, or {@code null}.
     */
    private final JxlBitReader single;

    /**
     * Constructs the accessor.
     *
     * @param codestream the codestream, smaller than 2 GiB, read in place
     * @param toc the table of contents
     * @param frame the frame header
     * @throws MediaException.Malformed if a section lies outside the codestream
     */
    public Sections(MemorySegment codestream, Toc toc, FrameHeader frame) {
        this.codestream = codestream;
        this.toc = toc;
        this.numLfGroups = frame.numLfGroups();
        this.numGroups = frame.numGroups();
        if (toc.end() > codestream.byteSize()) {
            throw new MediaException.Malformed("truncated JPEG XL frame");
        }
        this.readers = new JxlBitReader[toc.sizes().length];
        this.single = toc.single() ? reader(0) : null;
    }

    /**
     * Creates a reader over one section.
     *
     * @param index the section index in logical order
     * @return the reader
     */
    private JxlBitReader reader(int index) {
        var offset = toc.offsets()[index];
        var size = toc.sizes()[index];
        if (offset < 0 || offset + size > codestream.byteSize()) {
            throw new MediaException.Malformed("truncated JPEG XL frame section");
        }
        var reader = new JxlBitReader(codestream, (int) offset, size);
        readers[index] = reader;
        return reader;
    }

    /**
     * Returns the reader of the LF global section.
     *
     * @return the reader
     */
    public JxlBitReader lfGlobal() {
        return single != null ? single : reader(0);
    }

    /**
     * Returns the reader of an LF group section.
     *
     * @param lfGroup the LF group index
     * @return the reader
     */
    public JxlBitReader lfGroup(int lfGroup) {
        return single != null ? single : reader(1 + lfGroup);
    }

    /**
     * Returns the reader of the HF global section.
     *
     * @return the reader
     */
    public JxlBitReader hfGlobal() {
        return single != null ? single : reader(1 + numLfGroups);
    }

    /**
     * Returns the reader of a pass group section.
     *
     * @param pass the pass index
     * @param group the group index
     * @return the reader
     */
    public JxlBitReader passGroup(int pass, int group) {
        return single != null ? single : reader(2 + numLfGroups + pass * numGroups + group);
    }

    /**
     * Returns whether the frame has a single section, which must be decoded in order.
     *
     * @return whether sections share one reader
     */
    public boolean isSingle() {
        return single != null;
    }

    /**
     * Checks, after the frame is decoded, that the decode read every section to its end: that no section was left
     * unread unless it is empty, and that past the bits read each one holds less than a byte, the padding of its last
     * byte.
     *
     * @throws MediaException.Unsupported if a section holds more than the decode read
     */
    public void requireRead() {
        var sizes = toc.sizes();
        for (var i = 0; i < readers.length; i++) {
            var reader = readers[i];
            if (reader == null ? sizes[i] != 0 : reader.remainingBits() >= 8) {
                throw new MediaException.Unsupported("jpeg xl section data",
                        "JPEG XL frame section " + i + " holds data the decode does not read");
            }
        }
    }
}
