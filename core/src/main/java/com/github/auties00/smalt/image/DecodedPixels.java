package com.github.auties00.smalt.image;

import com.github.auties00.smalt.image.color.ColorProfile;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * Describes the pixels a decoder wrote into the memory of a {@link PixelTarget} and the image they come from, with
 * every component of a {@link DecodedImage} except its picture and its EXIF and XMP metadata, which such a decode does
 * not return.
 *
 * <p>Two descriptions are equal when they hold the same components and ICC bytes of equal content.
 *
 * <p>Instances are not thread-safe. The byte array is shared, not copied: the caller owns it, and threads that share
 * an instance while one of them modifies it must synchronize externally.
 *
 * @param width the width of the pixels written, positive
 * @param height the height of the pixels written, positive
 * @param hasAlpha whether the image has an alpha channel; without one every alpha sample written is 255
 * @param format the format decoded
 * @param orientation the display orientation, which the pixels are not turned to
 * @param sourceWidth the stored width of the full-size image, positive
 * @param sourceHeight the stored height of the full-size image, positive
 * @param iccProfile the ICC profile describing the pixels, as {@link DecodedImage#iccProfile()} holds it
 * @param colorProfile the color space of the pixels, or empty (sRGB), as {@link DecodedImage#colorProfile()} holds it
 * @param density the pixel density or pixel aspect ratio the file declares, or empty when it declares none
 */
public record DecodedPixels(int width, int height, boolean hasAlpha, ImageFormat format, Orientation orientation,
                            int sourceWidth, int sourceHeight, Optional<byte[]> iccProfile,
                            Optional<ColorProfile> colorProfile, Optional<PixelDensity> density) {
    /**
     * Validates the description.
     *
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public DecodedPixels {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(orientation, "orientation");
        Objects.requireNonNull(iccProfile, "iccProfile");
        Objects.requireNonNull(colorProfile, "colorProfile");
        Objects.requireNonNull(density, "density");
        if (width <= 0 || height <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
            throw new IllegalArgumentException("invalid size " + width + "x" + height + " of a " + sourceWidth + "x"
                    + sourceHeight + " image");
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DecodedPixels that
                && width == that.width
                && height == that.height
                && hasAlpha == that.hasAlpha
                && format == that.format
                && orientation == that.orientation
                && sourceWidth == that.sourceWidth
                && sourceHeight == that.sourceHeight
                && DecodedImage.sameBytes(iccProfile, that.iccProfile)
                && colorProfile.equals(that.colorProfile)
                && density.equals(that.density);
    }

    @Override
    public int hashCode() {
        return Objects.hash(width, height, hasAlpha, format, orientation, sourceWidth, sourceHeight,
                iccProfile.map(Arrays::hashCode), colorProfile, density);
    }
}
