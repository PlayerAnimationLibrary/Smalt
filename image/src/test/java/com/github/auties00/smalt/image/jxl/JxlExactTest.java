package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.image.Channel;
import com.github.auties00.smalt.image.Channel8Picture;
import com.github.auties00.smalt.image.ChannelType;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.image.PixelLayout;
import com.github.auties00.smalt.image.Rgba16Picture;
import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.image.color.ColorProfile;
import com.github.auties00.smalt.image.jxl.internal.bitstream.JxlContainer;
import com.github.auties00.smalt.image.jxl.internal.encode.HeaderWriter;
import com.github.auties00.smalt.image.jxl.internal.header.ExtraChannelInfo;
import com.github.auties00.smalt.image.jxl.internal.header.ImageHeader;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.github.auties00.smalt.image.jxl.JxlTestStreams.codestream;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.header;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.lossless;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.lossy;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.withFrameHeaderEnd;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.withImageHeaderEnd;
import static com.github.auties00.smalt.image.jxl.JxlTestStreams.withSectionTail;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers decoding under {@link ImageDecoderOptions#exact()}: the bare codestreams the encoder writes decode to the
 * pixels a decode without the option writes, and a file that holds more than its image is refused, though it decodes
 * without the option.
 */
@DisplayName("JPEG XL exact decoding")
class JxlExactTest {
    private static final ImageDecoderOptions EXACT = ImageDecoderOptions.builder().exact(true).build();

    private static byte[] into(byte[] file, ImageDecoderOptions options) {
        var pixels = new byte[1][];
        JxlDecoder.decodeInto(MediaSource.of(file), options,
                (width, height) -> MemorySegment.ofArray(pixels[0] = new byte[4 * width * height]));
        return pixels[0];
    }

    private static void assertRefused(byte[] file, String message) {
        into(file, ImageDecoderOptions.defaults());
        var refused = assertThrows(MediaException.Unsupported.class, () -> into(file, EXACT));
        assertTrue(refused.getMessage().contains(message), refused.getMessage());
        assertThrows(MediaException.Unsupported.class, () -> JxlDecoder.decode(MediaSource.of(file), EXACT));
    }

    @Nested
    @DisplayName("accepts")
    class Accepts {
        static Stream<Arguments> encoded() {
            var cases = Stream.<Arguments>builder();
            for (var effort : new int[]{1, 3, 5, 7, 9}) {
                cases.add(Arguments.of("lossless, effort " + effort,
                        lossless(JxlEncoderTest.photo(300, 270, true, effort), effort)));
            }
            var pixels = JxlEncoderTest.photo(64, 48, false, 1);
            var memory = MemorySegment.ofArray(pixels.pixels());
            cases.add(Arguments.of("lossless from memory, effort 9", JxlEncoder.encode(memory, 64, 48, false,
                    JxlEncoderOptions.lossless().toBuilder().effort(9).build())));
            cases.add(Arguments.of("lossless palette image", lossless(JxlEncoderTest.palette(90, 70, 12, 4), 9)));
            cases.add(Arguments.of("lossless 8x8 image", lossless(JxlEncoderTest.photo(8, 8, true, 2), 9)));
            // large enough for its groups to decode on the helper threads, when the run has any
            cases.add(Arguments.of("lossless 1024x1024 image",
                    lossless(JxlEncoderTest.photo(1024, 1024, true, 7), 1)));
            cases.add(Arguments.of("lossy", lossy(JxlEncoderTest.photo(300, 270, true, 5))));
            return cases.build();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("encoded")
        @DisplayName("the 8-bit files the encoder writes, with the pixels a decode without the option writes")
        void encoded(String name, byte[] file) {
            assertArrayEquals(into(file, ImageDecoderOptions.defaults()), into(file, EXACT));
            assertArrayEquals(((RgbaPicture) JxlDecoder.decode(MediaSource.of(file)).picture()).pixels(),
                    ((RgbaPicture) JxlDecoder.decode(MediaSource.of(file), EXACT).picture()).pixels());
        }

        @Test
        @DisplayName("16-bit samples when decode returns them, and refuses them otherwise")
        void deepSamples() {
            // The encoder stores a 16-bit image in a container, for the level box the image needs; the codestream
            // alone holds the image.
            var container = JxlEncoder.encode(JxlEncoderTest.deep(40, 30, true), JxlEncoderOptions.lossless());
            var file = JxlContainer.parse(MemorySegment.ofArray(container), MediaLimits.DEFAULT).codestream()
                    .toArray(ValueLayout.JAVA_BYTE);
            var wide = ImageDecoderOptions.builder().exact(true).highBitDepth(true).build();
            assertTrue(JxlDecoder.decode(MediaSource.of(file), wide).picture() instanceof Rgba16Picture);
            assertRefused(file, "deeper than the 8 bits decoded");
        }

        @Test
        @DisplayName("the whole image under a reduced-size hint")
        void reducedSizeHint() {
            var file = lossy(JxlEncoderTest.photo(300, 270, false, 6));
            var hint = ImageDecoderOptions.builder().minSize(30, 30).build();
            assertEquals(38, JxlDecoder.decode(MediaSource.of(file), hint).picture().width(), "reduced without it");
            var exact = hint.toBuilder().exact(true).build();
            assertEquals(300, JxlDecoder.decode(MediaSource.of(file), exact).picture().width());
        }
    }

    @Nested
    @DisplayName("refuses")
    class Refuses {
        @Test
        @DisplayName("a container")
        void container() {
            var picture = JxlEncoderTest.photo(20, 10, true, 1);
            assertRefused(JxlEncoder.encode(picture, JxlEncoderOptions.lossless().toBuilder().container(true).build()),
                    "is a container");
        }

        @Test
        @DisplayName("an ICC profile")
        void iccProfile() {
            var picture = JxlEncoderTest.photo(20, 10, false, 1);
            assertRefused(JxlEncoder.encode(picture, JxlEncoderOptions.lossless().toBuilder()
                    .colorProfile(ColorProfile.adobeRgb()).build()), "has an ICC profile");
        }

        @Test
        @DisplayName("a preview frame")
        void preview() {
            var picture = JxlEncoderTest.photo(64, 64, true, 1);
            assertRefused(codestream(picture, h -> header(h, 0, 16, null, h.extraChannels()),
                    new HeaderWriter.Frame()), "has a preview frame");
        }

        @Test
        @DisplayName("an animation header")
        void animation() {
            var picture = JxlEncoderTest.photo(20, 10, true, 1);
            var animation = new ImageHeader.Animation(1000, 1, 0, false);
            assertRefused(codestream(picture, h -> header(h, 0, 0, animation, h.extraChannels()),
                    new HeaderWriter.Frame()), "has an animation header");
        }

        @Test
        @DisplayName("an intrinsic size")
        void intrinsicSize() {
            var picture = JxlEncoderTest.photo(20, 10, true, 1);
            assertRefused(codestream(picture, h -> header(h, 40, 0, null, h.extraChannels()),
                    new HeaderWriter.Frame()), "has an intrinsic size");
        }

        @Test
        @DisplayName("upsampling weights of its own")
        void upsamplingWeights() {
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            assertRefused(withImageHeaderEnd(file, 1, out -> {
                out.writeBool(false);
                // the weights of the 2x upsampling follow, 15 of them
                out.write(3, 1);
                for (var i = 0; i < 15; i++) {
                    out.writeF16(0.25f);
                }
            }), "has upsampling weights of its own");
        }

        @Test
        @DisplayName("extensions of the image header")
        void imageHeaderExtensions() {
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            assertRefused(withImageHeaderEnd(file, 3, out -> {
                out.writeU64(1);
                out.writeU64(0);
                out.writeBool(true);
            }), "image header has extensions");
        }

        @Test
        @DisplayName("an extra channel other than alpha")
        void extraChannel() {
            var layout = PixelLayout.of(Channel.of(ChannelType.RED), Channel.of(ChannelType.GREEN),
                    Channel.of(ChannelType.BLUE), Channel.of(ChannelType.ALPHA), Channel.of(ChannelType.DEPTH));
            var pixels = new byte[20 * 10 * 5];
            Arrays.fill(pixels, (byte) 0x40);
            var picture = Channel8Picture.of(20, 10, 20 * 5, pixels, layout);
            assertRefused(JxlEncoder.encode(picture, JxlEncoderOptions.lossless()), "extra channels other than");
        }

        @Test
        @DisplayName("a named alpha channel")
        void namedAlpha() {
            var picture = JxlEncoderTest.photo(20, 10, true, 1);
            assertRefused(codestream(picture, h -> {
                var alpha = h.extraChannels().getFirst();
                return header(h, 0, 0, null, List.of(new ExtraChannelInfo(alpha.type(), alpha.bitDepth(),
                        alpha.dimShift(), "alpha", alpha.alphaAssociated(), alpha.spotColor(), alpha.cfaChannel())));
            }, new HeaderWriter.Frame()), "extra channels other than");
        }

        @Test
        @DisplayName("a second frame")
        void secondFrame() {
            var first = new HeaderWriter.Frame();
            first.isLast = false;
            assertRefused(codestream(JxlEncoderTest.photo(20, 10, true, 1), UnaryOperator.identity(), first,
                    new HeaderWriter.Frame()), "more than one frame");
        }

        @Test
        @DisplayName("a cropped frame")
        void croppedFrame() {
            var frame = new HeaderWriter.Frame();
            frame.haveCrop = true;
            frame.width = 20;
            frame.height = 10;
            assertRefused(codestream(JxlEncoderTest.photo(20, 10, true, 1), UnaryOperator.identity(), frame),
                    "frame is cropped");
        }

        @Test
        @DisplayName("a named frame")
        void namedFrame() {
            var frame = new HeaderWriter.Frame();
            frame.name = "frame";
            assertRefused(codestream(JxlEncoderTest.photo(20, 10, true, 1), UnaryOperator.identity(), frame),
                    "frame is named");
        }

        @ParameterizedTest(name = "of its restoration filter: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("extensions of the frame header")
        void frameHeaderExtensions(boolean filter) {
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            // an extension of no bits goes in place of the extensions of the filter, or of those of the frame
            assertRefused(withFrameHeaderEnd(file, filter ? 4 : 2, out -> {
                out.writeU64(1);
                out.writeU64(0);
                if (filter) {
                    out.writeU64(0);
                }
            }), "frame header has extensions");
        }

        @Test
        @DisplayName("a byte after the frame")
        void trailingByte() {
            var file = lossless(JxlEncoderTest.photo(20, 10, true, 1), 9);
            assertRefused(Arrays.copyOf(file, file.length + 1), "goes on after its frame");
        }

        @Test
        @DisplayName("a byte after the data of the only section of a frame")
        void singleSectionTail() {
            var file = lossless(JxlEncoderTest.photo(8, 8, true, 2), 9);
            assertEquals(1, JxlTestStreams.Layout.of(file).sizes().length);
            assertRefused(withSectionTail(file, 0), "section 0 holds data");
        }

        @ParameterizedTest(name = "section {0}")
        @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
        @DisplayName("a byte after the data of a section, or in a section the decode does not read")
        void sectionTail(int section) {
            var file = lossless(JxlEncoderTest.photo(300, 270, true, 1), 9);
            assertEquals(7, JxlTestStreams.Layout.of(file).sizes().length, "the sections of 4 groups in one LF group");
            assertRefused(withSectionTail(file, section), "section " + section + " holds data");
        }
    }
}
