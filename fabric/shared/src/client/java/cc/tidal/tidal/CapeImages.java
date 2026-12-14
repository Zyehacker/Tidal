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

import com.mojang.blaze3d.platform.NativeImage;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/** Cape atlas decoding, validation and portrait cropping. Never called on the render thread. */
final class CapeImages {
    static final int MAX_FRAMES = 64;
    static final int MAX_IMAGE_DIMENSION = 4096;
    static final long MAX_FRAME_BYTES = 8L * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 32L * 1024 * 1024;

    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Tidal-Cape-Images");
        thread.setDaemon(true);
        return thread;
    });

    /** A full cape atlas: the cape model samples the whole image, so it is never cropped. */
    record Decoded(int width, int height, List<int[]> frames, int[] delaysMs,
                   String contentHash) {}

    /** The worn outer cape face only, used by the cosmetics card preview. */
    record Portrait(int width, int height, List<int[]> frames, int[] delaysMs) {}

    private CapeImages() {}

    static CompletableFuture<Portrait> loadPortrait(byte[] payload) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return decodePortrait(payload);
            } catch (IOException exception) {
                throw new CompletionException(exception);
            }
        }, DECODER);
    }

    static Decoded decode(List<byte[]> payloads, int[] serverDelays) throws IOException {
        if (payloads == null || payloads.isEmpty()) {
            throw new IOException("cape has no image frames");
        }
        if (payloads.size() > MAX_FRAMES) throw new IOException("cape has too many frames");
        long total = 0;
        for (byte[] payload : payloads) {
            if (payload == null || payload.length == 0) throw new IOException("cape frame is empty");
            if (payload.length > MAX_FRAME_BYTES) throw new IOException("cape frame is too large");
            total += payload.length;
            if (total > MAX_TOTAL_BYTES) throw new IOException("cape asset is too large");
        }
        String hash = hash(payloads);
        if (payloads.size() == 1 && isGif(payloads.getFirst())) {
            Gif gif = decodeGif(payloads.getFirst());
            return new Decoded(gif.width, gif.height, gif.frames, gif.delaysMs, hash);
        }
        List<int[]> frames = new ArrayList<>(payloads.size());
        int width = 0;
        int height = 0;
        for (byte[] payload : payloads) {
            BufferedImage image = readImage(payload);
            validateAtlas(image.getWidth(), image.getHeight());
            if (frames.isEmpty()) {
                width = image.getWidth();
                height = image.getHeight();
            } else if (image.getWidth() != width || image.getHeight() != height) {
                throw new IOException("cape frame dimensions differ");
            }
            frames.add(image.getRGB(0, 0, width, height, null, 0, width));
        }
        int[] delays = new int[frames.size()];
        for (int i = 0; i < delays.length; i++) {
            delays[i] = clampDelay(serverDelays != null && i < serverDelays.length
                    ? serverDelays[i] : 0);
        }
        return new Decoded(width, height, List.copyOf(frames), delays, hash);
    }

    static Portrait decodePortrait(byte[] payload) throws IOException {
        if (payload == null || payload.length == 0) throw new IOException("empty cape image");
        if (payload.length > MAX_FRAME_BYTES) throw new IOException("cape image is too large");
        int width;
        int height;
        List<int[]> atlasFrames;
        int[] delays;
        if (isGif(payload)) {
            Gif gif = decodeGif(payload);
            width = gif.width;
            height = gif.height;
            atlasFrames = gif.frames;
            delays = gif.delaysMs;
        } else {
            BufferedImage image = readImage(payload);
            width = image.getWidth();
            height = image.getHeight();
            validateAtlas(width, height);
            atlasFrames = List.of(image.getRGB(0, 0, width, height, null, 0, width));
            delays = new int[] {100};
        }
        int scale = width / 64;
        List<int[]> portraits = new ArrayList<>(atlasFrames.size());
        for (int[] frame : atlasFrames) portraits.add(cropPortrait(frame, width, scale));
        return new Portrait(10 * scale, 16 * scale, List.copyOf(portraits), delays);
    }

    static NativeImage toNativeImage(int[] argb, int width, int height) {
        NativeImage image = new NativeImage(width, height, true);
        copyInto(image, argb);
        return image;
    }

    static void copyInto(NativeImage destination, int[] argb) {
        int width = destination.getWidth();
        int height = destination.getHeight();
        if (argb.length != width * height) {
            throw new IllegalArgumentException("Cape frame dimensions do not match.");
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                // NativeImage.setPixel converts ARGB to the internal ABGR layout itself.
                destination.setPixel(x, y, argb[y * width + x]);
            }
        }
    }

    private static int[] cropPortrait(int[] atlas, int atlasWidth, int scale) {
        int width = 10 * scale;
        int height = 16 * scale;
        int originX = scale;
        int originY = scale;
        int[] portrait = new int[width * height];
        for (int y = 0; y < height; y++) {
            System.arraycopy(atlas, (originY + y) * atlasWidth + originX,
                    portrait, y * width, width);
        }
        return portrait;
    }

    private static BufferedImage readImage(byte[] payload) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(payload));
        if (image == null) throw new IOException("unsupported cape image format");
        return image;
    }

    private static void validateAtlas(int width, int height) throws IOException {
        if (width < 64 || height < 32 || width > MAX_IMAGE_DIMENSION
                || height > MAX_IMAGE_DIMENSION || width % 64 != 0 || height % 32 != 0
                || width / 2 != height || (long) width * height > 16_777_216L) {
            throw new IOException("invalid cape atlas size " + width + "x" + height);
        }
    }

    private static boolean isGif(byte[] payload) {
        return payload.length >= 6 && payload[0] == 'G' && payload[1] == 'I'
                && payload[2] == 'F' && payload[3] == '8'
                && (payload[4] == '7' || payload[4] == '9') && payload[5] == 'a';
    }

    private record Gif(int width, int height, List<int[]> frames, int[] delaysMs) {}

    private static Gif decodeGif(byte[] payload) throws IOException {
        try (ImageInputStream input =
                     ImageIO.createImageInputStream(new ByteArrayInputStream(payload))) {
            if (input == null) throw new IOException("cape GIF could not be read");
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) throw new IOException("GIF decoder unavailable");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, false, false);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                validateAtlas(width, height);
                int count;
                try {
                    count = reader.getNumImages(true);
                } catch (IOException exception) {
                    count = 1;
                }
                if (count <= 0) throw new IOException("cape GIF has no frames");
                count = Math.min(count, MAX_FRAMES);
                BufferedImage canvas =
                        new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                List<int[]> frames = new ArrayList<>();
                List<Integer> delays = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    BufferedImage frame;
                    try {
                        frame = reader.read(i);
                    } catch (IndexOutOfBoundsException exception) {
                        break;
                    }
                    if (frame == null) break;
                    GifFrameMeta meta = gifMeta(reader.getImageMetadata(i));
                    BufferedImage snapshot = "restoreToPrevious".equals(meta.disposal)
                            ? copyImage(canvas) : null;
                    Graphics2D graphics = canvas.createGraphics();
                    try {
                        graphics.setComposite(AlphaComposite.SrcOver);
                        graphics.drawImage(frame, meta.x, meta.y, null);
                    } finally {
                        graphics.dispose();
                    }
                    frames.add(canvas.getRGB(0, 0, width, height, null, 0, width));
                    delays.add(clampDelay(meta.delayMs <= 0 ? 100 : meta.delayMs));
                    if (snapshot != null) {
                        canvas = snapshot;
                    } else if ("restoreToBackgroundColor".equals(meta.disposal)) {
                        Graphics2D clear = canvas.createGraphics();
                        try {
                            clear.setComposite(AlphaComposite.Clear);
                            clear.fillRect(meta.x, meta.y, frame.getWidth(), frame.getHeight());
                        } finally {
                            clear.dispose();
                        }
                    }
                }
                if (frames.isEmpty()) throw new IOException("cape GIF has no frames");
                int[] delayArray = delays.stream().mapToInt(Integer::intValue).toArray();
                return new Gif(width, height, List.copyOf(frames), delayArray);
            } finally {
                reader.dispose();
            }
        }
    }

    private record GifFrameMeta(int x, int y, int delayMs, String disposal) {}

    private static GifFrameMeta gifMeta(IIOMetadata metadata) {
        int x = 0;
        int y = 0;
        int delayMs = 100;
        String disposal = "none";
        if (metadata == null) return new GifFrameMeta(x, y, delayMs, disposal);
        Node root;
        try {
            root = metadata.getAsTree("javax_imageio_gif_image_1.0");
        } catch (Exception exception) {
            return new GifFrameMeta(x, y, delayMs, disposal);
        }
        for (Node node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
            String name = node.getNodeName();
            if ("ImageDescriptor".equals(name)) {
                NamedNodeMap attributes = node.getAttributes();
                x = intAttribute(attributes, "imageLeftPosition", 0);
                y = intAttribute(attributes, "imageTopPosition", 0);
            } else if ("GraphicControlExtension".equals(name)) {
                NamedNodeMap attributes = node.getAttributes();
                String value = stringAttribute(attributes, "disposalMethod", "none");
                if (!value.isBlank()) disposal = value;
                delayMs = intAttribute(attributes, "delayTime", 10) * 10;
            }
        }
        return new GifFrameMeta(x, y, delayMs, disposal);
    }

    private static int intAttribute(NamedNodeMap attributes, String name, int fallback) {
        if (attributes == null) return fallback;
        Node node = attributes.getNamedItem(name);
        if (node == null) return fallback;
        try {
            return Integer.parseInt(node.getNodeValue());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static String stringAttribute(NamedNodeMap attributes, String name, String fallback) {
        if (attributes == null) return fallback;
        Node node = attributes.getNamedItem(name);
        return node == null ? fallback : node.getNodeValue();
    }

    private static BufferedImage copyImage(BufferedImage source) {
        BufferedImage copy = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return copy;
    }

    private static int clampDelay(int millis) {
        return Math.max(20, Math.min(10_000, millis));
    }

    private static String hash(List<byte[]> payloads) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (byte[] payload : payloads) digest.update(payload);
            return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
        } catch (Exception exception) {
            return Integer.toHexString(payloads.size() * 31 + payloads.getFirst().length);
        }
    }
}
