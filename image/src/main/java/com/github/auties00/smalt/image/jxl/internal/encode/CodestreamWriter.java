/* Ports libjxl 0.11.2 (lib/jxl/enc_frame.cc: the section layout and the merged single-section case; enc_toc.cc:
   WriteGroupOffsets; encode.cc: the container box layout). Copyright the JPEG XL Project Authors; BSD 3-Clause
   License. Modified for Smalt. */
package com.github.auties00.smalt.image.jxl.internal.encode;

import com.github.auties00.smalt.image.jxl.internal.header.ExtraChannelInfo;
import com.github.auties00.smalt.image.jxl.internal.header.ImageHeader;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Assembles frames into a codestream and codestreams into ISO-BMFF containers.
 */
public final class CodestreamWriter {
    private static final byte[] SIGNATURE_BOX = {0, 0, 0, 12, 'J', 'X', 'L', ' ', 0x0D, 0x0A, (byte) 0x87, 0x0A};

    private CodestreamWriter() {
        throw new AssertionError();
    }

    /**
     * Writes a frame: its header and its table of contents to the tail of the codestream, then its sections, linked.
     *
     * @param out the codestream, its tail byte-aligned
     * @param frame the frame header fields
     * @param image the image header
     * @param sections the sections in TOC order: LF global, the LF groups, HF global and the pass groups; when
     * the frame has one group and one pass they are merged into one section
     * @param numGroups the number of groups
     * @param numPasses the number of passes
     */
    public static void writeFrame(BitWriterChain out, HeaderWriter.Frame frame, ImageHeader image,
                                  List<JxlBitWriter> sections, int numGroups, int numPasses) {
        var header = out.tail();
        HeaderWriter.writeFrameHeader(header, frame, image);
        List<JxlBitWriter> data;
        if (numGroups == 1 && numPasses == 1) {
            var merged = new JxlBitWriter(1024);
            for (var s : sections) {
                merged.append(s);
            }
            merged.zeroPadToByte();
            data = List.of(merged);
        } else {
            for (var s : sections) {
                s.zeroPadToByte();
            }
            data = sections;
        }
        var sizes = new int[data.size()];
        for (var i = 0; i < sizes.length; i++) {
            sizes[i] = data.get(i).byteLength();
        }
        HeaderWriter.writeToc(header, sizes);
        for (var d : data) {
            out.link(d);
        }
    }

    /**
     * Returns the conformance level (ISO/IEC 18181-2 clause 6) a codestream needs: 10 when its modular samples need
     * more than 16-bit buffers, a side exceeds 2^18 pixels or the area 2^28, the ICC profile exceeds 4 MiB, it has
     * more than 4 extra channels or a black ink channel; 5 otherwise.
     *
     * @param header the image header of the codestream
     * @param iccSize the size of its ICC profile in bytes, or 0 for none
     * @return 5 or 10
     */
    public static int level(ImageHeader header, int iccSize) {
        var width = header.width();
        var height = header.height();
        var level10 = !header.modular16Bit() || width > 1 << 18 || height > 1 << 18
                || (long) width * height > 1L << 28 || iccSize > 1 << 22 || header.extraChannels().size() > 4;
        for (var info : header.extraChannels()) {
            level10 |= info.type() == ExtraChannelInfo.TYPE_BLACK;
        }
        return level10 ? 10 : 5;
    }

    /**
     * Wraps a codestream in a container, linking the codestream into it.
     *
     * @param codestream the bare codestream, byte-aligned, never written to again
     * @param exif the EXIF block (a TIFF header and its directories), or {@code null} for none
     * @param xmp the XMP packet, or {@code null} for none
     * @param level the conformance level, 5 or 10; 10 adds a {@code jxll} box
     * @param frameIndex the payload of a {@code jxli} box, or {@code null} for none
     * @param jbrd the payload of a {@code jbrd} box, or {@code null} for none
     * @return the file
     */
    public static BitWriterChain container(BitWriterChain codestream, byte[] exif, byte[] xmp, int level,
                                           byte[] frameIndex, byte[] jbrd) {
        var file = new BitWriterChain(256);
        var out = file.tail();
        out.appendBytes(SIGNATURE_BOX, 0, SIGNATURE_BOX.length);
        box(out, "ftyp", new byte[]{'j', 'x', 'l', ' ', 0, 0, 0, 0, 'j', 'x', 'l', ' '});
        if (level == 10) {
            box(out, "jxll", new byte[]{10});
        }
        if (jbrd != null) {
            box(out, "jbrd", jbrd);
        }
        if (exif != null) {
            // The payload starts with a 4-byte offset to the TIFF header, here 0.
            boxHeader(out, "Exif", 4L + exif.length);
            writeInt(out, 0);
            out.appendBytes(exif, 0, exif.length);
        }
        if (xmp != null) {
            box(out, "xml ", xmp);
        }
        if (frameIndex != null) {
            box(out, "jxli", frameIndex);
        }
        boxHeader(out, "jxlc", codestream.byteLength());
        file.link(codestream);
        return file;
    }

    private static void box(JxlBitWriter out, String type, byte[] payload) {
        boxHeader(out, type, payload.length);
        out.appendBytes(payload, 0, payload.length);
    }

    private static void boxHeader(JxlBitWriter out, String type, long payloadSize) {
        var size = 8L + payloadSize;
        var name = type.getBytes(StandardCharsets.US_ASCII);
        if (size > 0xFFFF_FFFFL) {
            writeInt(out, 1);
            out.appendBytes(name, 0, name.length);
            writeInt(out, (int) ((size + 8) >>> 32));
            writeInt(out, (int) (size + 8));
        } else {
            writeInt(out, (int) size);
            out.appendBytes(name, 0, name.length);
        }
    }

    private static void writeInt(JxlBitWriter out, int v) {
        out.appendBytes(new byte[]{(byte) (v >>> 24), (byte) (v >>> 16), (byte) (v >>> 8), (byte) v}, 0, 4);
    }
}
