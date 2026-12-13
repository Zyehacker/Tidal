/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** Headless self-check for cape atlas validation, portrait cropping and GIF decoding. */
public final class CapeImagesVerifier {
    public static void main(String[] args) throws Exception {
        pngPortraitCrop();
        hdPortraitCrop();
        rejectsInvalidAtlas();
        animatedGif();
        contentHash();
        System.out.println("CapeImagesVerifier: all checks passed");
    }

    private static void pngPortraitCrop() throws Exception {
        byte[] png = png(64, 32, 0xFFFF0000);
        CapeImages.Portrait portrait = CapeImages.decodePortrait(png);
        check(portrait.width() == 10 && portrait.height() == 16, "64x32 portrait is 10x16");
        check(portrait.frames().size() == 1, "static portrait has one frame");
        int[] pixels = portrait.frames().getFirst();
        check(pixels.length == 10 * 16, "portrait pixel count");
        check(pixels[0] == 0xFFFF0000, "portrait starts at atlas (1,1)");
    }

    private static void hdPortraitCrop() throws Exception {
        CapeImages.Portrait portrait = CapeImages.decodePortrait(png(128, 64, 0xFF00FF00));
        check(portrait.width() == 20 && portrait.height() == 32, "128x64 portrait is 20x32");
    }

    private static void rejectsInvalidAtlas() throws Exception {
        check(rejects(png(64, 64, 0xFFFFFFFF)), "rejects non 2:1 atlas");
        check(rejects(png(60, 30, 0xFFFFFFFF)), "rejects undersized atlas");
        check(rejects(new byte[] {1, 2, 3}), "rejects non-image bytes");
    }

    private static boolean rejects(byte[] payload) {
        try {
            CapeImages.decodePortrait(payload);
            return false;
        } catch (Exception expected) {
            return true;
        }
    }

    private static void animatedGif() throws Exception {
        byte[] gif = gif(64, 32, 2, new int[] {80, 120});
        CapeImages.Decoded decoded = CapeImages.decode(List.of(gif), new int[0]);
        check(decoded.frames().size() == 2, "GIF keeps both frames");
        check(decoded.width() == 64 && decoded.height() == 32, "GIF dimensions");
        check(decoded.delaysMs()[0] == 80, "GIF honours first delay");
        check(decoded.delaysMs()[1] == 120, "GIF honours second delay");
        CapeImages.Portrait portrait = CapeImages.decodePortrait(gif);
        check(portrait.frames().size() == 2, "portrait animates GIF");
        check(portrait.width() == 10 && portrait.height() == 16, "GIF portrait is 10x16");
    }

    private static void contentHash() throws Exception {
        byte[] red = png(64, 32, 0xFFFF0000);
        byte[] blue = png(64, 32, 0xFF0000FF);
        CapeImages.Decoded first = CapeImages.decode(List.of(red), new int[] {100});
        CapeImages.Decoded same = CapeImages.decode(List.of(red.clone()), new int[] {100});
        CapeImages.Decoded other = CapeImages.decode(List.of(blue), new int[] {100});
        check(first.contentHash().equals(same.contentHash()), "hash is content stable");
        check(!first.contentHash().equals(other.contentHash()), "hash differs by content");
        check(first.delaysMs()[0] == 100, "server delay is used for PNG frames");
    }

    private static byte[] png(int width, int height, int argb) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setRGB(x, y, argb);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] gif(int width, int height, int frames, int[] delays) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            for (int i = 0; i < frames; i++) {
                BufferedImage image =
                        new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        image.setRGB(x, y, i == 0 ? 0xFFFF0000 : 0xFF0000FF);
                    }
                }
                IIOMetadata metadata = writer.getDefaultImageMetadata(
                        ImageTypeSpecifier.createFromBufferedImageType(image.getType()),
                        writer.getDefaultWriteParam());
                setGifDelay(metadata, delays[i]);
                writer.writeToSequence(new IIOImage(image, null, metadata),
                        writer.getDefaultWriteParam());
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static void setGifDelay(IIOMetadata metadata, int delayMs) throws Exception {
        String format = metadata.getNativeMetadataFormatName();
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
        IIOMetadataNode control = child(root, "GraphicControlExtension");
        control.setAttribute("disposalMethod", "none");
        control.setAttribute("delayTime", Integer.toString(Math.max(1, delayMs / 10)));
        metadata.setFromTree(format, root);
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) {
            if (root.item(i).getNodeName().equalsIgnoreCase(name)) {
                return (IIOMetadataNode) root.item(i);
            }
        }
        IIOMetadataNode node = new IIOMetadataNode(name);
        root.appendChild(node);
        return node;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("CapeImagesVerifier failed: " + message);
    }

    private CapeImagesVerifier() {}
}
