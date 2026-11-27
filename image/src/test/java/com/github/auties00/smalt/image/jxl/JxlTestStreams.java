package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.image.jxl.internal.bitstream.JxlBitReader;
import com.github.auties00.smalt.image.jxl.internal.encode.BitWriterChain;
import com.github.auties00.smalt.image.jxl.internal.encode.HeaderWriter;
import com.github.auties00.smalt.image.jxl.internal.encode.JxlBitWriter;
import com.github.auties00.smalt.image.jxl.internal.encode.JxlImageEncoder;
import com.github.auties00.smalt.image.jxl.internal.encode.PictureSource;
import com.github.auties00.smalt.image.jxl.internal.header.ExtraChannelInfo;
import com.github.auties00.smalt.image.jxl.internal.header.FrameHeader;
import com.github.auties00.smalt.image.jxl.internal.header.ImageHeader;
import com.github.auties00.smalt.image.jxl.internal.header.Toc;
import com.github.auties00.smalt.image.jxl.internal.modular.MaTree;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Builds JPEG XL codestreams for tests that need a structure the encoder does not write: lossless frames under a
 * changed image header or frame header, and encoder output with the end of a header, its table of contents, a section
 * or its global modular header rewritten.
 */
final class JxlTestStreams {
    private JxlTestStreams() {
    }

    static byte[] lossless(RgbaPicture picture, int effort) {
        return JxlEncoder.encode(picture, JxlEncoderOptions.lossless().toBuilder().effort(effort).build());
    }

    static byte[] lossy(RgbaPicture picture) {
        return JxlEncoder.encode(picture, JxlEncoderOptions.lossless().toBuilder().lossless(false).distance(1).build());
    }

    static JxlImageEncoder.Source source(RgbaPicture picture) {
        return PictureSource.of(picture, null, 1, true);
    }

    // A lossless codestream of the picture under the image header the change makes of the encoder's, with a preview
    // frame of the preview size the header declares, and with the frames given, the last one displayed.
    static byte[] codestream(RgbaPicture picture, UnaryOperator<ImageHeader> change, HeaderWriter.Frame... frames) {
        var source = source(picture);
        var header = change.apply(JxlImageEncoder.header(source, false, null, ImageHeader.ToneMapping.DEFAULT));
        var out = new BitWriterChain(256);
        JxlImageEncoder.writeHeaders(out, source, header);
        if (header.previewWidth() > 0) {
            var preview = JxlEncoderTest.photo(header.previewWidth(), header.previewHeight(), picture.hasAlpha(), 3);
            JxlImageEncoder.writeLosslessFrame(out, source(preview), header, new HeaderWriter.Frame(), 1);
        }
        for (var frame : frames) {
            JxlImageEncoder.writeLosslessFrame(out, source, header, frame, 1);
        }
        return out.toByteArray();
    }

    // The header with an intrinsic size and a preview size of the given side, 0 for none, an animation and extra
    // channels.
    static ImageHeader header(ImageHeader h, int intrinsic, int preview, ImageHeader.Animation animation,
                              List<ExtraChannelInfo> channels) {
        return new ImageHeader(h.width(), h.height(), h.orientation(), intrinsic, intrinsic, preview, preview,
                animation, h.bitDepth(), h.modular16Bit(), channels, h.xybEncoded(), h.colorEncoding(),
                h.toneMapping(), h.opsinInverse(), h.upsampling2(), h.upsampling4(), h.upsampling8(), h.extended());
    }

    // Where the image header and the frame header of a codestream of one frame end, in bits, and the sizes of its
    // sections and the byte where they start; the encoder writes no ICC profile, preview or TOC permutation there.
    record Layout(long imageHeaderEnd, long frameHeaderEnd, int[] sizes, int sections) {
        static Layout of(byte[] codestream) {
            var br = new JxlBitReader(codestream, 0, codestream.length);
            var image = ImageHeader.read(br);
            var imageHeaderEnd = br.bitPosition();
            br.zeroPadToByte();
            var frame = FrameHeader.read(br, image, false);
            var frameHeaderEnd = br.bitPosition();
            var toc = Toc.read(br, frame, 0);
            return new Layout(imageHeaderEnd, frameHeaderEnd, toc.sizes(), (int) toc.offsets()[0]);
        }
    }

    static void copyBits(JxlBitWriter out, byte[] data, int offset, long count) {
        var br = new JxlBitReader(data, offset, data.length - offset);
        for (var left = count; left > 0; left -= 32) {
            var bits = (int) Math.min(left, 32);
            out.write(bits, Integer.toUnsignedLong(br.readBits(bits)));
        }
    }

    static void writeToc(JxlBitWriter out, int[] sizes) {
        out.writeBool(false);
        out.zeroPadToByte();
        for (var size : sizes) {
            out.writeU32(size, 0, 10, 1024, 14, 17408, 22, 4211712, 30);
        }
        out.zeroPadToByte();
    }

    // The image header of a lossless image with alpha ends with its extensions, none, in two bits, and the flag of
    // the default transforms: the given end goes in place of its last bits.
    static byte[] withImageHeaderEnd(byte[] codestream, int bits, Consumer<JxlBitWriter> end) {
        var layout = Layout.of(codestream);
        var out = new JxlBitWriter();
        copyBits(out, codestream, 0, layout.imageHeaderEnd() - bits);
        end.accept(out);
        out.zeroPadToByte();
        var frame = (int) ((layout.imageHeaderEnd() + 7) / 8);
        out.appendBytes(codestream, frame, codestream.length - frame);
        return out.toByteArray();
    }

    // The frame header of a lossless frame ends with its restoration filter, off, in four bits, the extensions of
    // that filter, none, in two, and its own extensions, none, in two: the given end goes in place of its last bits.
    static byte[] withFrameHeaderEnd(byte[] codestream, int bits, Consumer<JxlBitWriter> end) {
        var layout = Layout.of(codestream);
        var out = new JxlBitWriter();
        copyBits(out, codestream, 0, layout.frameHeaderEnd() - bits);
        end.accept(out);
        writeToc(out, layout.sizes());
        out.appendBytes(codestream, layout.sections(), codestream.length - layout.sections());
        return out.toByteArray();
    }

    static byte[] withSectionTail(byte[] codestream, int section) {
        var layout = Layout.of(codestream);
        var sizes = layout.sizes().clone();
        sizes[section]++;
        var out = new JxlBitWriter();
        copyBits(out, codestream, 0, layout.frameHeaderEnd());
        writeToc(out, sizes);
        var offset = layout.sections();
        for (var i = 0; i < sizes.length; i++) {
            out.appendBytes(codestream, offset, layout.sizes()[i]);
            offset += layout.sizes()[i];
            if (i == section) {
                out.appendBytes(new byte[]{0x5A}, 0, 1);
            }
        }
        return out.toByteArray();
    }

    // The codestream with one section replaced by the given content.
    static byte[] withSection(byte[] codestream, int section, Consumer<JxlBitWriter> content) {
        var layout = Layout.of(codestream);
        var body = new JxlBitWriter();
        content.accept(body);
        body.zeroPadToByte();
        var sizes = layout.sizes().clone();
        sizes[section] = body.byteLength();
        var out = new JxlBitWriter();
        copyBits(out, codestream, 0, layout.frameHeaderEnd());
        writeToc(out, sizes);
        var offset = layout.sections();
        for (var i = 0; i < sizes.length; i++) {
            if (i == section) {
                out.append(body);
            } else {
                out.appendBytes(codestream, offset, layout.sizes()[i]);
            }
            offset += layout.sizes()[i];
        }
        return out.toByteArray();
    }

    // A codestream of one section that ends with the given global modular header: the section of a lossless frame
    // starts with the default LF dequantization, in one bit, the flag of the global tree and that tree, which are
    // kept, and the header follows them.
    static byte[] withModularHeader(byte[] codestream, Consumer<JxlBitWriter> header) {
        var layout = Layout.of(codestream);
        var section = new JxlBitReader(codestream, layout.sections(), layout.sizes()[0]);
        section.readBits(2);
        MaTree.read(section, 1 << 20);
        var body = new JxlBitWriter();
        copyBits(body, codestream, layout.sections(), section.bitPosition());
        header.accept(body);
        body.zeroPadToByte();
        var out = new JxlBitWriter();
        copyBits(out, codestream, 0, layout.frameHeaderEnd());
        writeToc(out, new int[]{body.byteLength()});
        out.append(body);
        return out.toByteArray();
    }
}
