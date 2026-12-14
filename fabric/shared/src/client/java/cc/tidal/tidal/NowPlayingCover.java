/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

public record NowPlayingCover(int width, int height, int[] pixels) {
    private static final int MAX_SOURCE_SIZE = 4096;
    private static final long MAX_SOURCE_PIXELS = 16_777_216L;
    private static final int TARGET_SIZE = 96;

    public static NowPlayingCover decode(byte[] encoded) throws IOException {
        if (encoded == null || encoded.length == 0 || encoded.length > 2 * 1024 * 1024) {
            throw new IOException("Artwork data is empty or too large");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(
                new ByteArrayInputStream(encoded))) {
            if (input == null) throw new IOException("Artwork format is not supported");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Artwork format is not supported");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int sourceWidth = reader.getWidth(0);
                int sourceHeight = reader.getHeight(0);
                if (sourceWidth < 1 || sourceHeight < 1 || sourceWidth > MAX_SOURCE_SIZE
                        || sourceHeight > MAX_SOURCE_SIZE
                        || (long) sourceWidth * sourceHeight > MAX_SOURCE_PIXELS) {
                    throw new IOException("Artwork dimensions exceed their limit");
                }
                BufferedImage source = reader.read(0);
                if (source == null) throw new IOException("Artwork decoder returned no image");
                try {
                    return resize(source);
                } finally {
                    source.flush();
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private static NowPlayingCover resize(BufferedImage source) {
        BufferedImage scaled = new BufferedImage(TARGET_SIZE, TARGET_SIZE,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double scale = Math.min(TARGET_SIZE / (double) source.getWidth(),
                    TARGET_SIZE / (double) source.getHeight());
            int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
            int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
            graphics.drawImage(source, (TARGET_SIZE - width) / 2,
                    (TARGET_SIZE - height) / 2, width, height, null);
        } finally {
            graphics.dispose();
        }
        try {
            int[] pixels = scaled.getRGB(0, 0, TARGET_SIZE, TARGET_SIZE,
                    null, 0, TARGET_SIZE);
            return new NowPlayingCover(TARGET_SIZE, TARGET_SIZE, pixels);
        } finally {
            scaled.flush();
        }
    }
}
