package com.github.auties00.smalt.image.jxl;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.MediaLimits;
import com.github.auties00.smalt.image.ImageDecoderOptions;
import com.github.auties00.smalt.image.RgbaPicture;
import com.github.auties00.smalt.image.jxl.internal.encode.BitWriterChain;
import com.github.auties00.smalt.image.jxl.internal.encode.HeaderWriter;
import com.github.auties00.smalt.image.jxl.internal.encode.JxlImageEncoder;
import com.github.auties00.smalt.image.jxl.internal.encode.PictureSource;
import com.github.auties00.smalt.image.jxl.internal.header.ImageHeader;
import com.github.auties00.smalt.io.MediaSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Covers the limits on the frames of a codestream whose image header is within them: a frame that a crop makes larger
 * than the image, and frames that are never displayed.
 */
@DisplayName("JPEG XL frame limits")
class JxlFrameLimitsTest {
    private static JxlImageEncoder.Source black(int width, int height) {
        return PictureSource.of(RgbaPicture.of(width, height, width * 4, new byte[width * height * 4], false), null, 1,
                true);
    }

    // A 1x1 image whose frames, the last one displayed, have the given size.
    private static byte[] codestream(int frames, int frameWidth, int frameHeight) {
        var image = black(1, 1);
        var header = JxlImageEncoder.header(image, false, null, ImageHeader.ToneMapping.DEFAULT);
        var out = new BitWriterChain(256);
        JxlImageEncoder.writeHeaders(out, image, header);
        for (var i = 0; i < frames; i++) {
            var frame = new HeaderWriter.Frame();
            frame.haveCrop = frameWidth != 1 || frameHeight != 1;
            frame.width = frameWidth;
            frame.height = frameHeight;
            frame.isLast = i == frames - 1;
            JxlImageEncoder.writeLosslessFrame(out, black(frameWidth, frameHeight), header, frame, 1);
        }
        return out.toByteArray();
    }

    private static ImageDecoderOptions limits(MediaLimits limits) {
        return ImageDecoderOptions.builder().limits(limits).build();
    }

    @Test
    @DisplayName("refuses a frame that a crop makes larger than the pixels allowed, by the frame's size")
    void croppedFrame() {
        var file = codestream(1, 64, 64);
        assertEquals(1, JxlDecoder.decode(MediaSource.of(file)).picture().width(), "within the default limits");
        var options = limits(MediaLimits.builder().maxPixels(64 * 64 - 1).build());
        var into = assertThrows(MediaException.LimitExceeded.class, () -> JxlDecoder.decodeInto(MediaSource.of(file),
                options, (width, height) -> fail("the target is asked for memory")));
        assertTrue(into.getMessage().contains("64x64 exceeds the 4095 pixel area limit"), into.getMessage());
        assertThrows(MediaException.LimitExceeded.class, () -> JxlDecoder.decode(MediaSource.of(file), options));
        assertThrows(MediaException.LimitExceeded.class, () -> {
            try (var reader = JxlDecoder.openAnimation(MediaSource.of(file), options)) {
                reader.read();
            }
        });
    }

    @Test
    @DisplayName("refuses more frames than the frame count allowed bounds")
    void frameCount() {
        assertEquals(1, JxlDecoder.decode(MediaSource.of(codestream(30, 1, 1))).picture().width(),
                "within the default limits");
        // One displayed frame bounds the codestream to 4 * 1 + 16 frames.
        var options = limits(MediaLimits.builder().maxFrames(1).build());
        var file = codestream(21, 1, 1);
        var into = assertThrows(MediaException.LimitExceeded.class, () -> JxlDecoder.decodeInto(MediaSource.of(file),
                options, (width, height) -> fail("the target is asked for memory")));
        assertTrue(into.getMessage().contains("too many JPEG XL frames"), into.getMessage());
        assertThrows(MediaException.LimitExceeded.class, () -> JxlDecoder.decode(MediaSource.of(file), options));
        assertEquals(1, JxlDecoder.decode(MediaSource.of(codestream(20, 1, 1)), options).picture().width(),
                "20 frames are within the bound");
    }
}
