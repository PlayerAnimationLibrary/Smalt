package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.image.color.ColorProfile;
import com.github.auties00.smalt.image.jpeg.JpegEncoder;
import com.github.auties00.smalt.image.jxl.internal.bitstream.JxlBitReader;
import com.github.auties00.smalt.image.jxl.internal.encode.BitWriterChain;
import com.github.auties00.smalt.image.jxl.internal.encode.HeaderWriter;
import com.github.auties00.smalt.image.jxl.internal.encode.JxlBitWriter;
import com.github.auties00.smalt.image.jxl.internal.encode.JxlImageEncoder;
import com.github.auties00.smalt.image.jxl.internal.header.ExtraChannelInfo;
import com.github.auties00.smalt.image.jxl.internal.header.ImageHeader;
import com.github.auties00.smalt.image.jxl.internal.modular.MaTree;
import com.github.auties00.smalt.internal.task.ParallelBands;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.foreign.MemorySegment;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.github.auties00.smalt.image.jxl.JxlTestStreams.codestream;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.copyBits;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.header;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.lossless;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.lossy;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.withFrameHeaderEnd;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.withModularHeader;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers decoding under {@link ImageDecoderOptions#boundedWork()}: the lossless files the encoder writes at every
 * effort decode to the pixels a decode without the option writes, and an image, a frame, a modular stream or a tree
 * coded otherwise is refused.
 */
@DisplayName("JPEG XL bounded-work decoding")
class JxlBoundedWorkTest {
    private static final ImageDecoderOptions BOUNDED = ImageDecoderOptions.builder().boundedWork(true).build();

    private static byte[] into(byte[] file, ImageDecoderOptions options) {
        var pixels = new byte[1][];
        JxlDecoder.decodeInto(MediaSource.of(file), options,
                (width, height) -> MemorySegment.ofArray(pixels[0] = new byte[4 * width * height]));
        return pixels[0];
    }

    // Refused under the option by decodeInto and by decode. The rest of such a file need not be decodable: the
    // refusal comes from a header, before what follows it is read.
    private static void assertRefused(byte[] file, ImageDecoderOptions options, String message) {
        var refused = assertThrows(MediaException.Unsupported.class, () -> into(file, options));
        assertTrue(refused.getMessage().contains(message), refused.getMessage());
        assertThrows(MediaException.Unsupported.class, () -> JxlDecoder.decode(MediaSource.of(file), options));
    }

    // Refused under the option, though it decodes without it.
    private static void assertDecodableRefused(byte[] file, String message) {
        into(file, ImageDecoderOptions.defaults());
        assertRefused(file, BOUNDED, message);
    }

    // The bytes every live thread has allocated so far.
    private static long allocatedByAllThreads() throws ReflectiveOperationException {
        // the management modules are not read by the patched test module at run time, hence reflection
        var threads = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean")
                .invoke(null);
        var ids = Class.forName("java.lang.management.ThreadMXBean").getMethod("getAllThreadIds").invoke(threads);
        var allocated = (long[]) Class.forName("com.sun.management.ThreadMXBean")
                .getMethod("getThreadAllocatedBytes", long[].class).invoke(threads, ids);
        var total = 0L;
        for (var bytes : allocated) {
            total += Math.max(bytes, 0);
        }
        return total;
    }

    private static RgbaPicture gray(int width, int height) {
        var picture = JxlEncoderTest.photo(width, height, true, 8);
        var pixels = picture.pixels();
        for (var i = 0; i < pixels.length; i += 4) {
            pixels[i + 1] = pixels[i];
            pixels[i + 2] = pixels[i];
        }
        return picture;
    }

    @Nested
    @DisplayName("accepts")
    class Accepts {
        static Stream<Arguments> encoded() {
            var cases = Stream.<Arguments>builder();
            for (var effort = 1; effort <= 10; effort++) {
                cases.add(Arguments.of("300x270 of four groups, effort " + effort,
                        lossless(JxlEncoderTest.photo(300, 270, true, effort), effort)));
                cases.add(Arguments.of("palette image, effort " + effort,
                        lossless(JxlEncoderTest.palette(90, 70, 12, 4), effort)));
                cases.add(Arguments.of("gray image, effort " + effort, lossless(gray(40, 30), effort)));
                cases.add(Arguments.of("8x8 image, effort " + effort,
                        lossless(JxlEncoderTest.photo(8, 8, true, 2), effort)));
                cases.add(Arguments.of("1x1 image, effort " + effort,
                        lossless(JxlEncoderTest.photo(1, 1, true, 2), effort)));
            }
            return cases.build();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("encoded")
        @DisplayName("the lossless files the encoder writes, also as exact ones")
        void encoded(String name, byte[] file) {
            var pixels = into(file, ImageDecoderOptions.defaults());
            assertArrayEquals(pixels, into(file, BOUNDED));
            assertArrayEquals(pixels, into(file, BOUNDED.toBuilder().exact(true).build()));
            assertArrayEquals(pixels, ((RgbaPicture) JxlDecoder.decode(MediaSource.of(file), BOUNDED).picture())
                    .pixels());
        }

        @Test
        @DisplayName("a lossless image in a container, which only an exact decode refuses")
        void container() {
            var file = JxlEncoder.encode(JxlEncoderTest.photo(20, 10, true, 1), JxlEncoderOptions.lossless()
                    .toBuilder().container(true).build());
            assertArrayEquals(into(file, ImageDecoderOptions.defaults()), into(file, BOUNDED));
        }

        @Test
        @DisplayName("a frame of 64 groups under the largest tree it may have, pruned in the memory of a few trees")
        void largestTree() throws ReflectiveOperationException {
            // 16384x16 pixels are 1048576 samples in 64 groups, read by 65 streams of 9 channels at most:
            // 16 * 1048576 / 585 is 28679 nodes, and 14339 decisions with their 14340 leaves are that many
            var width = 16384;
            var height = 16;
            var nodes = 28679;
            var file = Trees.frame(width, height, nodes / 2);
            assertRefused(Trees.frame(width, height, nodes / 2 + 1), BOUNDED, "holds a tree of more than 28679 nodes");
            assertArrayEquals(new byte[4 * width * height], into(file, BOUNDED));
            var before = allocatedByAllThreads();
            into(file, BOUNDED);
            var allocated = allocatedByAllThreads() - before;
            // the samples, and a pruned tree for every thread that decodes groups, of 24 bytes a node: far from one
            // for each of the 256 channels of the groups, and from one for each of the 64 groups
            var budget = 32L * 4 * width * height + 24L * nodes * (ParallelBands.THREADS + 1);
            assertTrue(allocated <= budget, allocated + " bytes allocated, more than " + budget);
        }
    }

    @Nested
    @DisplayName("refuses an image or a frame with")
    class RefusesFrames {
        private static byte[] frame(Consumer<HeaderWriter.Frame> change) {
            var frame = new HeaderWriter.Frame();
            change.accept(frame);
            return codestream(JxlEncoderTest.photo(20, 10, true, 1), UnaryOperator.identity(), frame);
        }

        // A lossless codestream cut after the header of its frame, for a change the frame writer would undo.
        private static byte[] headers(Consumer<HeaderWriter.Frame> change) {
            var source = JxlTestStreams.source(JxlEncoderTest.photo(20, 10, true, 1));
            var header = JxlImageEncoder.header(source, false, null, ImageHeader.ToneMapping.DEFAULT);
            var out = new BitWriterChain(256);
            JxlImageEncoder.writeHeaders(out, source, header);
            var frame = new HeaderWriter.Frame();
            frame.modular = true;
            frame.gaborish = false;
            frame.epfIterations = 0;
            change.accept(frame);
            var bits = new JxlBitWriter();
            HeaderWriter.writeFrameHeader(bits, frame, header);
            bits.zeroPadToByte();
            out.link(bits);
            return out.toByteArray();
        }

        @Test
        @DisplayName("an ICC profile")
        void iccProfile() {
            assertDecodableRefused(JxlEncoder.encode(JxlEncoderTest.photo(20, 10, false, 1), JxlEncoderOptions
                    .lossless().toBuilder().colorProfile(ColorProfile.adobeRgb()).build()), "has an ICC profile");
        }

        @Test
        @DisplayName("a preview frame")
        void preview() {
            assertDecodableRefused(codestream(JxlEncoderTest.photo(64, 64, true, 1),
                    h -> header(h, 0, 16, null, h.extraChannels()), new HeaderWriter.Frame()), "has a preview frame");
        }

        @Test
        @DisplayName("XYB color")
        void xyb() {
            assertDecodableRefused(lossy(JxlEncoderTest.photo(64, 48, true, 5)), "is XYB encoded");
        }

        @Test
        @DisplayName("a subsampled extra channel")
        void subsampledChannel() {
            assertRefused(codestream(JxlEncoderTest.photo(20, 10, true, 1), h -> {
                var alpha = h.extraChannels().getFirst();
                return header(h, 0, 0, null, List.of(new ExtraChannelInfo(alpha.type(), alpha.bitDepth(), 1, "",
                        alpha.alphaAssociated(), alpha.spotColor(), alpha.cfaChannel())));
            }, new HeaderWriter.Frame()), BOUNDED, "has a subsampled extra channel");
        }

        @Test
        @DisplayName("VarDCT coding")
        void varDct() {
            var jpeg = JpegEncoder.encode(JxlEncoderTest.photo(64, 48, false, 3));
            assertDecodableRefused(JxlEncoder.recompressJpeg(MediaSource.of(jpeg)), "is coded with VarDCT");
        }

        @Test
        @DisplayName("YCbCr coding")
        void yCbCr() {
            assertRefused(frame(frame -> frame.doYCbCr = true), BOUNDED, "is coded in YCbCr");
        }

        @Test
        @DisplayName("noise")
        void synthesis() {
            assertRefused(frame(frame -> frame.flags = 1), BOUNDED,
                    "has noise, splines or patches, or uses an LF frame");
        }

        @Test
        @DisplayName("an LF frame")
        void lfFrame() {
            assertRefused(frame(frame -> frame.frameType = 1), BOUNDED, "is an LF frame");
        }

        @Test
        @DisplayName("upsampling, of the color channels or of an extra channel")
        void upsampling() {
            var color = new HeaderWriter.Frame();
            color.upsampling = 2;
            assertRefused(codestream(JxlEncoderTest.photo(20, 10, false, 1), UnaryOperator.identity(), color),
                    BOUNDED, "is upsampled");
            assertRefused(frame(frame -> frame.ecUpsampling = new int[]{2}), BOUNDED, "is upsampled");
        }

        @Test
        @DisplayName("a restoration filter")
        void restorationFilter() {
            // the default filter goes in place of the filter that is off and of the extensions after it
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            assertDecodableRefused(withFrameHeaderEnd(file, 8, out -> {
                out.writeBool(true);
                out.writeU64(0);
            }), "has a restoration filter");
        }

        @Test
        @DisplayName("more than one pass")
        void passes() {
            assertRefused(frame(frame -> {
                frame.numPasses = 2;
                frame.passShift = new int[]{0};
            }), BOUNDED, "has more than one pass");
        }

        @Test
        @DisplayName("groups of another size than the 256 pixels of the encoder")
        void groupSize() {
            assertRefused(headers(frame -> frame.groupSizeShift = 0), BOUNDED, "has groups of 128 pixels");
            assertRefused(headers(frame -> frame.groupSizeShift = 2), BOUNDED, "has groups of 512 pixels");
        }

        @Test
        @DisplayName("a permuted table of contents")
        void permutedToc() {
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            var out = new JxlBitWriter();
            copyBits(out, file, 0, JxlTestStreams.Layout.of(file).frameHeaderEnd());
            out.writeBool(true);
            out.zeroPadToByte();
            assertRefused(out.toByteArray(), BOUNDED, "stored in a permuted order");
        }
    }

    @Nested
    @DisplayName("refuses a modular stream with")
    class RefusesStreams {
        // An 8x8 image of four channels whose global modular header is the given one.
        private static byte[] stream(Consumer<JxlBitWriter> header) {
            return withModularHeader(lossless(JxlEncoderTest.photo(8, 8, true, 2), 1), header);
        }

        // The start of a header that uses the global tree and the default weighted predictor.
        private static void transforms(JxlBitWriter out, int count) {
            out.writeBool(true);
            out.writeBool(true);
            out.writeU32(count, 0, 0, 1, 0, 2, 4, 18, 8);
        }

        private static void palette(JxlBitWriter out, int begin, int colors, int deltas) {
            out.write(2, 1);
            out.writeU32(begin, 0, 3, 8, 6, 72, 10, 1096, 13);
            out.writeU32(1, 1, 0, 3, 0, 4, 0, 1, 13);
            out.writeU32(colors, 0, 8, 256, 10, 1280, 12, 5376, 16);
            out.writeU32(deltas, 0, 0, 1, 8, 257, 10, 1281, 16);
            out.write(4, 0);
        }

        @Test
        @DisplayName("a tree of its own")
        void localTree() {
            assertRefused(stream(out -> out.writeBool(false)), BOUNDED, "holds a tree of its own");
        }

        @Test
        @DisplayName("more transforms than one per channel and one more")
        void transformCount() {
            assertRefused(stream(out -> transforms(out, 6)), BOUNDED, "holds 6 transforms of 4 channels");
        }

        @Test
        @DisplayName("a squeeze transform")
        void squeeze() {
            assertRefused(stream(out -> {
                transforms(out, 1);
                out.write(2, 2);
                out.writeU32(0, 0, 0, 1, 4, 9, 6, 41, 8);
            }), BOUNDED, "holds a squeeze transform");
        }

        @Test
        @DisplayName("a palette of meta channels")
        void metaPalette() {
            assertRefused(stream(out -> {
                transforms(out, 2);
                palette(out, 0, 1, 0);
                palette(out, 0, 1, 0);
            }), BOUNDED, "holds a palette of meta channels");
        }

        @Test
        @DisplayName("a palette with delta entries")
        void deltaPalette() {
            assertRefused(stream(out -> {
                transforms(out, 1);
                palette(out, 0, 1, 1);
            }), BOUNDED, "holds a palette with delta entries");
        }

        @Test
        @DisplayName("a palette with more colors than its channels have pixels")
        void largePalette() {
            assertRefused(stream(out -> {
                transforms(out, 1);
                palette(out, 0, 65, 0);
            }), BOUNDED, "holds a palette with more colors than its channels have pixels");
        }

        @Test
        @DisplayName("a tree of its own, in the stream of a group")
        void groupTree() {
            // the fourth of the seven sections of a frame of four groups is the stream of the first group
            var file = lossless(JxlEncoderTest.photo(300, 270, true, 1), 1);
            assertRefused(JxlTestStreams.withSection(file, 3, out -> out.writeBool(false)), BOUNDED,
                    "holds a tree of its own");
        }

        @Test
        @DisplayName("a global tree deeper than 64 decisions")
        void deepGlobalTree() {
            // the only section starts with the default LF dequantization and the flag of the global tree
            var file = lossless(JxlEncoderTest.photo(8, 8, true, 2), 1);
            assertRefused(JxlTestStreams.withSection(file, 0, out -> {
                out.write(2, 3);
                Trees.chain(out, 65, 0, 2, 1);
            }), BOUNDED, "holds a tree deeper than 64 decisions");
        }

        @Test
        @DisplayName("a global tree whose nodes, for every stream and every channel one can hold, exceed 16 per sample")
        void largeGlobalTree() {
            // a pixel is 4 samples, read by 2 streams of 9 channels at most: 16 * 4 / 18 is 3 nodes, and 2 decisions
            // with their 3 leaves are 5
            var pixel = RgbaPicture.of(1, 1, 4, new byte[]{10, 20, 30, (byte) 200}, true);
            assertRefused(JxlTestStreams.withSection(lossless(pixel, 1), 0, out -> {
                out.write(2, 3);
                Trees.chain(out, 2, 0, 2, 1);
            }), BOUNDED, "holds a tree of more than 3 nodes");
            // 7424 pixels in a row are 29696 samples, read by 30 streams: 16 * 29696 / 270 is 1759 nodes, fewer than
            // the 2880 any tree of the frame may have, and 1023 decisions with their 1024 leaves are 2047
            var row = lossless(JxlEncoderTest.photo(7424, 1, true, 4), 1);
            assertRefused(JxlTestStreams.withSection(row, 0, out -> {
                out.write(2, 3);
                Trees.full(out, 10);
            }), BOUNDED, "holds a tree of more than 1759 nodes");
        }

        @Test
        @DisplayName("any of these under a reduced-size hint, which a bounded decode does not follow")
        void reducedSizeHint() {
            var hint = BOUNDED.toBuilder().minSize(1, 1).build();
            assertRefused(stream(out -> out.writeBool(false)), hint, "holds a tree of its own");
        }
    }

    @Nested
    @DisplayName("holds a tree to")
    class Trees {
        private static void alphabet(JxlBitWriter out, int symbols) {
            out.writeBool(symbols > 1);
            if (symbols > 1) {
                var bits = 31 - Integer.numberOfLeadingZeros(symbols - 1);
                out.write(4, bits);
                out.write(bits, symbols - 1 - (1 << bits));
            }
        }

        // The start of a decoder of prefix codes, all contexts in one cluster, whose tokens are the values.
        private static void decoder(JxlBitWriter out) {
            out.writeBool(false);
            out.writeBool(true);
            out.write(2, 0);
            out.writeBool(true);
            out.write(4, 15);
        }

        private static JxlBitReader chain(int decisions, int property, int treeSymbols, int leafSymbols) {
            var out = new JxlBitWriter();
            chain(out, decisions, property, treeSymbols, leafSymbols);
            out.zeroPadToByte();
            var bits = out.toByteArray();
            return new JxlBitReader(bits, 0, bits.length);
        }

        // A tree that is a chain of decisions on one property, a leaf beside each, and the decoder of its leaves; its
        // prefix codes and that of the leaves have the given numbers of symbols.
        static void chain(JxlBitWriter out, int decisions, int property, int treeSymbols, int leafSymbols) {
            decoder(out);
            alphabet(out, treeSymbols);
            // a code of two symbols, one bit each: 0 for token 0, 1 for the token of the property
            var treeBits = 32 - Integer.numberOfLeadingZeros(treeSymbols - 1);
            out.write(2, 1);
            out.write(2, 1);
            out.write(treeBits, 0);
            out.write(treeBits, property + 1);
            // a decision is its property and the value 0; a leaf is five tokens 0
            out.write(2, 1);
            for (var i = 1; i < decisions; i++) {
                out.write(2, 1);
                out.write(5, 0);
            }
            out.write(10, 0);
            decoder(out);
            alphabet(out, leafSymbols);
            if (leafSymbols > 1) {
                // a code of one symbol, token 0
                out.write(2, 1);
                out.write(2, 0);
                out.write(32 - Integer.numberOfLeadingZeros(leafSymbols - 1), 0);
            }
        }

        // A tree whose decisions, on the row of the sample, fill the given number of levels, and the decoder of its
        // leaves; every sample decodes to 0 from no bits.
        static void full(JxlBitWriter out, int levels) {
            rows(out, (1 << levels) - 1);
        }

        // A tree of the given number of decisions, on the row of the sample, listed before their leaves, one more,
        // and the decoder of its leaves; every sample decodes to 0 from no bits.
        static void rows(JxlBitWriter out, int decisions) {
            decoder(out);
            alphabet(out, 4);
            // a code of two symbols, one bit each: 0 for token 0, 1 for token 3, the row
            out.write(2, 1);
            out.write(2, 1);
            out.write(2, 0);
            out.write(2, 3);
            for (var i = 0; i < decisions; i++) {
                out.write(2, 1);
            }
            for (var i = 0; i <= decisions; i++) {
                out.write(5, 0);
            }
            decoder(out);
            alphabet(out, 1);
        }

        // A frame of the given size, of three colors and alpha, under a global tree of the given number of decisions,
        // as rows() writes it, whose groups hold no transform: every sample decodes to 0 from no bits. The sections of
        // the groups are the last.
        static byte[] frame(int width, int height, int decisions) {
            var encoded = lossless(JxlEncoderTest.photo(width, height, true, 1), 1);
            var layout = JxlTestStreams.Layout.of(encoded);
            // the default LF dequantization and the flag of the global tree, the tree, then a modular header that
            // uses it with the default weighted predictor and no transform
            var global = new JxlBitWriter();
            global.write(2, 3);
            rows(global, decisions);
            global.write(2, 3);
            global.writeU32(0, 0, 0, 1, 0, 2, 4, 18, 8);
            global.zeroPadToByte();
            var group = new JxlBitWriter();
            group.write(2, 3);
            group.writeU32(0, 0, 0, 1, 0, 2, 4, 18, 8);
            group.zeroPadToByte();
            var groups = ((width + 255) / 256) * ((height + 255) / 256);
            var sizes = new int[layout.sizes().length];
            sizes[0] = global.byteLength();
            for (var i = sizes.length - groups; i < sizes.length; i++) {
                sizes[i] = group.byteLength();
            }
            var out = new JxlBitWriter();
            copyBits(out, encoded, 0, layout.frameHeaderEnd());
            JxlTestStreams.writeToc(out, sizes);
            out.append(global);
            for (var i = 0; i < groups; i++) {
                out.append(group);
            }
            return out.toByteArray();
        }

        private static void assertBounded(int decisions, int property, int treeSymbols, int leafSymbols) {
            assertDoesNotThrow(() -> MaTree.read(chain(decisions, property, treeSymbols, leafSymbols), 1 << 20, true));
        }

        private static void assertRefused(int decisions, int property, int treeSymbols, int leafSymbols,
                                          String message) {
            assertDoesNotThrow(() -> MaTree.read(chain(decisions, property, treeSymbols, leafSymbols), 1 << 20));
            var refused = assertThrows(MediaException.Unsupported.class,
                    () -> MaTree.read(chain(decisions, property, treeSymbols, leafSymbols), 1 << 20, true));
            assertTrue(refused.getMessage().contains(message), refused.getMessage());
        }

        @Test
        @DisplayName("64 decisions deep")
        void depth() {
            assertBounded(64, 0, 2, 1);
            assertRefused(65, 0, 2, 1, "holds a tree deeper than 64 decisions");
        }

        @Test
        @DisplayName("the properties that read no previous channel")
        void properties() {
            assertBounded(1, 15, 17, 1);
            assertRefused(1, 16, 18, 1, "holds a tree that reads the previous channels");
        }

        @Test
        @DisplayName("prefix codes of 256 symbols, for the tree and for its leaves")
        void alphabets() {
            assertBounded(1, 0, 256, 256);
            assertRefused(1, 0, 257, 1, "prefix code of 257 symbols");
            assertRefused(1, 0, 2, 257, "prefix code of 257 symbols");
        }
    }
}
