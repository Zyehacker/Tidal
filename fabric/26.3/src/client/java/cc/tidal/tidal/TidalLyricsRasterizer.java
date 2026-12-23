/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 */

package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/** Worker-thread Java2D text rasterizer used for lyrics and media metadata. */
final class TidalLyricsRasterizer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Lyrics");
    private static final int CACHE_LIMIT = 24;
    private static final AtomicLong IDS = new AtomicLong();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Tidal-Lyrics-Raster");
        thread.setDaemon(true);
        return thread;
    });
    private static final LinkedHashMap<Key, Entry> CACHE = new LinkedHashMap<>(32, .75f, true);
    private static volatile List<Font> fonts = List.of();
    private static long drawCount;
    private static long drawNanos;
    private static long maxDrawNanos;
    private static long nextMetricsLogNanos;

    private TidalLyricsRasterizer() {}

    static void prewarm(String text, int maxGuiWidth, int fontPx,
                        double scaleX, double scaleY) {
        Key key = key(text, maxGuiWidth, fontPx, scaleX, scaleY);
        synchronized (CACHE) {
            Entry existing = CACHE.get(key);
            if (existing != null) return;
            Entry entry = new Entry(Identifier.fromNamespaceAndPath("tidal",
                    "lyrics/text_" + IDS.incrementAndGet()));
            CACHE.put(key, entry);
            evict();
            entry.work = WORKER.submit(() -> {
                BufferedImage image = rasterize(key, entry);
                synchronized (CACHE) {
                    if (CACHE.get(key) == entry) entry.image = image;
                    else image.flush();
                }
            });
        }
    }

    static void draw(GuiGraphicsExtractor graphics, String text, int centerX, int topY,
                     int maxGuiWidth, int fontPx, int color) {
        long startedAt = System.nanoTime();
        try {
            double scaleX = LiquidGlassAssets.deviceScaleX();
            double scaleY = LiquidGlassAssets.deviceScaleY();
            Key key = key(text, maxGuiWidth, fontPx, scaleX, scaleY);
            prewarm(text, maxGuiWidth, fontPx, scaleX, scaleY);
            Entry entry;
            synchronized (CACHE) {
                entry = CACHE.get(key);
            }
            if (entry == null || entry.vanillaFallback
                    || entry.image == null && entry.texture == null) return;
            if (entry.texture == null) {
                synchronized (entry) {
                    if (!entry.uploadQueued) {
                        entry.uploadQueued = true;
                        Minecraft.getInstance().execute(() -> upload(entry));
                    }
                }
                if (entry.texture == null) return;
            }
            int pixelWidth = entry.pixelWidth;
            int pixelHeight = entry.pixelHeight;
            int width = Math.max(1, (int) Math.ceil(pixelWidth / scaleX));
            int height = Math.max(1, (int) Math.ceil(pixelHeight / scaleY));
            graphics.blit(RenderPipelines.GUI_TEXTURED, entry.id,
                    centerX - width / 2, topY, 0, 0, width, height,
                    pixelWidth, pixelHeight, pixelWidth, pixelHeight, color);
        } finally {
            recordDrawTime(System.nanoTime() - startedAt);
        }
    }

    static void clear() {
        List<Entry> entries;
        synchronized (CACHE) {
            entries = new ArrayList<>(CACHE.values());
            CACHE.clear();
        }
        if (!entries.isEmpty()) {
            Minecraft.getInstance().execute(() -> entries.forEach(TidalLyricsRasterizer::release));
        }
    }

    static boolean verifyTextCoverage(String text) {
        try {
            List<Font> available = fonts();
            for (int offset = 0; offset < text.length();) {
                int codePoint = text.codePointAt(offset);
                boolean covered = false;
                for (Font font : available) {
                    if (font.canDisplay(codePoint)) {
                        covered = true;
                        break;
                    }
                }
                if (!covered) return false;
                offset += Character.charCount(codePoint);
            }
            BufferedImage rendered = rasterize(
                    new Key(text, 720, 36, 1, 1), new Entry(null));
            try {
                for (int y = 0; y < rendered.getHeight(); y++) {
                    for (int x = 0; x < rendered.getWidth(); x++) {
                        if ((rendered.getRGB(x, y) >>> 24) != 0) return true;
                    }
                }
                return false;
            } finally {
                rendered.flush();
            }
        } catch (IOException | FontFormatException exception) {
            throw new IllegalStateException("Could not verify lyric font coverage", exception);
        }
    }

    private static Key key(String text, int maxGuiWidth, int fontPx,
                           double scaleX, double scaleY) {
        return new Key(text, Math.max(1, (int) Math.ceil(maxGuiWidth * scaleX)),
                Math.max(1, (int) Math.ceil(fontPx * scaleY)), scaleX, scaleY);
    }

    private static void upload(Entry entry) {
        if (!RenderSystem.isOnRenderThread()) {
            Minecraft.getInstance().execute(() -> upload(entry));
            return;
        }
        synchronized (CACHE) {
            if (!CACHE.containsValue(entry)) return;
        }
        if (entry.texture != null || entry.image == null) return;
        BufferedImage image = entry.image;
        entry.pixelWidth = image.getWidth();
        entry.pixelHeight = image.getHeight();
        NativeImage nativeImage = new NativeImage(NativeImage.Format.RGBA,
                image.getWidth(), image.getHeight(), false);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                nativeImage.setPixel(x, y, ARGB.toABGR(image.getRGB(x, y)));
            }
        }
        entry.texture = new LyricsTexture(nativeImage);
        Minecraft.getInstance().getTextureManager().register(entry.id, entry.texture);
        image.flush();
        entry.image = null;
    }

    private static void release(Entry entry) {
        if (entry.texture != null) {
            Minecraft.getInstance().getTextureManager().release(entry.id);
            entry.texture = null;
        }
        if (entry.work != null && !entry.work.isDone()) entry.work.cancel(true);
        if (entry.image != null) entry.image.flush();
        entry.image = null;
    }

    private static void evict() {
        while (CACHE.size() > CACHE_LIMIT) {
            Map.Entry<Key, Entry> eldest = CACHE.entrySet().iterator().next();
            CACHE.remove(eldest.getKey());
            Minecraft.getInstance().execute(() -> release(eldest.getValue()));
        }
    }

    private static BufferedImage rasterize(Key key, Entry entry) {
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D probeGraphics = probe.createGraphics();
        try {
            configure(probeGraphics);
            FontRenderContext context = probeGraphics.getFontRenderContext();
            List<Font> available = fonts();
            AttributedString attributed = attributedText(key.text, key.pixelHeight, available);
            AttributedCharacterIterator iterator = attributed.getIterator();
            LineBreakMeasurer measurer = new LineBreakMeasurer(iterator, context);
            List<TextLayout> layouts = new ArrayList<>(2);
            int pad = Math.max(2, key.pixelHeight / 5);
            while (measurer.getPosition() < iterator.getEndIndex() && layouts.size() < 2) {
                layouts.add(measurer.nextLayout(Math.max(1, key.pixelWidth - pad * 2)));
            }
            if (layouts.isEmpty()) return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Font metricFont = available.getFirst().deriveFont((float) key.pixelHeight);
            float lineHeight = Math.max(key.pixelHeight * 1.24f,
                    (float) metricFont.createGlyphVector(context, "Ag")
                            .getVisualBounds().getHeight() * 1.5f);
            int height = (int) Math.ceil(layouts.size() * lineHeight + pad * 2);
            float widestLine = 0;
            for (TextLayout layout : layouts) {
                widestLine = Math.max(widestLine, layout.getAdvance());
            }
            int width = Math.min(key.pixelWidth,
                    Math.max(1, (int) Math.ceil(widestLine + pad * 2)));
            BufferedImage image = new BufferedImage(
                    width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            try {
                configure(graphics);
                float y = pad + key.pixelHeight;
                for (TextLayout layout : layouts) {
                    layout.draw(graphics, pad, y);
                    y += lineHeight;
                }
                return image;
            } finally {
                graphics.dispose();
            }
        } catch (IOException | FontFormatException | RuntimeException exception) {
            LOGGER.warn("Could not rasterize lyrics for the active font set", exception);
            entry.vanillaFallback = true;
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        } finally {
            probeGraphics.dispose();
            probe.flush();
        }
    }

    private static AttributedString attributedText(String text, int pixelHeight,
                                                   List<Font> available) {
        AttributedString attributed = new AttributedString(text);
        Map<Font, Font> sizedFonts = new HashMap<>();
        int runStart = 0;
        Font runFont = fontFor(text.codePointAt(0), available);
        for (int offset = Character.charCount(text.codePointAt(0));
             offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            Font selected = fontFor(codePoint, available);
            if (!selected.equals(runFont)) {
                attributed.addAttribute(java.awt.font.TextAttribute.FONT,
                        sizedFonts.computeIfAbsent(runFont,
                                font -> font.deriveFont((float) pixelHeight)),
                        runStart, offset);
                runStart = offset;
                runFont = selected;
            }
            offset += Character.charCount(codePoint);
        }
        attributed.addAttribute(java.awt.font.TextAttribute.FONT,
                sizedFonts.computeIfAbsent(runFont,
                        font -> font.deriveFont((float) pixelHeight)),
                runStart, text.length());
        return attributed;
    }

    private static Font fontFor(int codePoint, List<Font> available) {
        for (Font font : available) {
            if (font.canDisplay(codePoint)) return font;
        }
        return available.getLast();
    }

    private static void configure(Graphics2D graphics) {
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setColor(java.awt.Color.WHITE);
    }

    private static List<Font> fonts() throws IOException, FontFormatException {
        if (!fonts.isEmpty()) return fonts;
        List<Font> result = new ArrayList<>();
        try (var stream = TidalLyricsRasterizer.class.getResourceAsStream(
                "/assets/tidal/font/noto_sans.ttf")) {
            if (stream != null) result.add(Font.createFont(Font.TRUETYPE_FONT, stream));
        }
        String[] names = {"Segoe UI", "Microsoft YaHei", "Yu Gothic", "Malgun Gothic",
                "Nirmala UI", "Leelawadee UI", "Segoe UI Emoji", "Tahoma", "Arial",
                "Dialog"};
        for (String name : names) {
            Font font = new Font(name, Font.PLAIN, 12);
            if (font.getFamily(java.util.Locale.ROOT).equalsIgnoreCase(name)) result.add(font);
        }
        try (var stream = TidalLyricsRasterizer.class.getResourceAsStream(
                "/assets/minecraft/font/unifont.ttf")) {
            if (stream != null) result.add(Font.createFont(Font.TRUETYPE_FONT, stream));
        }
        if (result.isEmpty()) throw new IOException("No Java2D lyric fonts are available");
        fonts = List.copyOf(result);
        return fonts;
    }

    private static void recordDrawTime(long elapsedNanos) {
        synchronized (CACHE) {
            drawCount++;
            drawNanos += elapsedNanos;
            maxDrawNanos = Math.max(maxDrawNanos, elapsedNanos);
            long now = System.nanoTime();
            if (nextMetricsLogNanos == 0) {
                nextMetricsLogNanos = now + 10_000_000_000L;
            } else if (now >= nextMetricsLogNanos) {
                LOGGER.debug("Lyrics blit submission timing: samples={}, averageUs={}, maxUs={}",
                        drawCount, drawNanos / drawCount / 1000, maxDrawNanos / 1000);
                drawCount = 0;
                drawNanos = 0;
                maxDrawNanos = 0;
                nextMetricsLogNanos = now + 10_000_000_000L;
            }
        }
    }

    private record Key(String text, int pixelWidth, int pixelHeight,
                       double scaleX, double scaleY) {}

    private static final class Entry {
        final Identifier id;
        volatile BufferedImage image;
        volatile DynamicTexture texture;
        volatile Future<?> work;
        volatile int pixelWidth;
        volatile int pixelHeight;
        volatile boolean vanillaFallback;
        boolean uploadQueued;

        Entry(Identifier id) {
            this.id = id;
        }
    }

    private static final class LyricsTexture extends DynamicTexture {
        LyricsTexture(NativeImage image) {
            super(() -> "Tidal Java2D lyrics", image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
