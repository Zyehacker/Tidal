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
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.GlyphVector;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

/** Worker-thread Java2D text rasterizer used for lyrics and media metadata. */
final class TidalLyricsRasterizer {
    private static final int CACHE_LIMIT = 24;
    private static final AtomicLong IDS = new AtomicLong();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Tidal-Lyrics-Raster");
        thread.setDaemon(true);
        return thread;
    });
    private static final LinkedHashMap<Key, Entry> CACHE = new LinkedHashMap<>(32, .75f, true);
    private static volatile List<Font> fonts = List.of();

    private TidalLyricsRasterizer() {}

    static void prewarm(String text, int maxGuiWidth, int fontPx, double scaleX, double scaleY) {
        Key key = new Key(text, Math.max(1, (int) Math.ceil(maxGuiWidth * scaleX)),
                Math.max(1, (int) Math.ceil(fontPx * scaleY)), scaleX, scaleY);
        synchronized (CACHE) {
            Entry existing = CACHE.get(key);
            if (existing != null) return;
            Entry entry = new Entry(Identifier.fromNamespaceAndPath("tidal",
                    "lyrics/text_" + IDS.incrementAndGet()));
            CACHE.put(key, entry);
            evict();
            entry.work = WORKER.submit(() -> entry.image = rasterize(key, entry));
        }
    }

    static void draw(GuiGraphics graphics, String text, int centerX, int topY,
                     int maxGuiWidth, int fontPx, int color) {
        double scaleX = LiquidGlassAssets.deviceScaleX();
        double scaleY = LiquidGlassAssets.deviceScaleY();
        Key key = new Key(text, Math.max(1, (int) Math.ceil(maxGuiWidth * scaleX)),
                Math.max(1, (int) Math.ceil(fontPx * scaleY)), scaleX, scaleY);
        prewarm(text, maxGuiWidth, fontPx, scaleX, scaleY);
        Entry entry;
        synchronized (CACHE) { entry = CACHE.get(key); }
        if (entry != null && entry.vanillaFallback) {
            var font = Minecraft.getInstance().font;
            String fitted = TidalUi.fitText(font, text, maxGuiWidth);
            graphics.drawString(font, fitted, centerX - font.width(fitted) / 2,
                    topY, color, false);
            return;
        }
        if (entry == null || entry.image == null && entry.texture == null) return;
        if (entry.texture == null) {
            synchronized (entry) {
                if (!entry.uploadQueued) {
                    entry.uploadQueued = true;
                    Minecraft.getInstance().execute(() -> upload(entry));
                }
            }
            if (entry.texture == null) return;
        }
        int pixelWidth = entry.image == null ? entry.pixelWidth : entry.image.getWidth();
        int pixelHeight = entry.image == null ? entry.pixelHeight : entry.image.getHeight();
        int width = Math.max(1, (int) Math.ceil(pixelWidth / scaleX));
        int height = Math.max(1, (int) Math.ceil(pixelHeight / scaleY));
        graphics.blit(RenderPipelines.GUI_TEXTURED, entry.id,
                centerX - width / 2, topY, 0, 0, width, height,
                pixelWidth, pixelHeight, color);
    }

    static void clear() {
        Minecraft client = Minecraft.getInstance();
        List<Entry> entries;
        synchronized (CACHE) {
            entries = new ArrayList<>(CACHE.values());
            CACHE.clear();
        }
        if (entries.isEmpty()) return;
        client.execute(() -> entries.forEach(TidalLyricsRasterizer::release));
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
        entry.image = null;
    }

    private static void release(Entry entry) {
        if (entry.texture != null) {
            Minecraft.getInstance().getTextureManager().release(entry.id);
            entry.texture = null;
        }
        if (entry.work != null && !entry.work.isDone()) entry.work.cancel(true);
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
        try {
            List<Font> chain = fonts();
            Font selected = null;
            for (Font candidate : chain) {
                if (candidate.canDisplayUpTo(key.text) < 0) { selected = candidate; break; }
            }
            if (selected == null) {
                entry.vanillaFallback = true;
                TidalLyricsHud.logRasterFailure(key.text,
                        new IllegalArgumentException("No configured Java2D font supports this text"));
                return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            }
            Font sized = selected.deriveFont((float) key.pixelHeight);
            BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D pg = probe.createGraphics();
            configure(pg);
            FontRenderContext frc = pg.getFontRenderContext();
            AttributedString attributed = new AttributedString(key.text);
            attributed.addAttribute(java.awt.font.TextAttribute.FONT, sized);
            AttributedCharacterIterator iterator = attributed.getIterator();
            LineBreakMeasurer measurer = new LineBreakMeasurer(iterator, frc);
            List<TextLayout> layouts = new ArrayList<>(2);
            int pad = Math.max(2, key.pixelHeight / 5);
            while (measurer.getPosition() < iterator.getEndIndex() && layouts.size() < 2) {
                layouts.add(measurer.nextLayout(Math.max(1, key.pixelWidth - pad * 2)));
            }
            if (layouts.isEmpty()) { pg.dispose(); return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB); }
            GlyphVector metricGlyphs = sized.createGlyphVector(frc, "Ag");
            float lineHeight = Math.max(key.pixelHeight * 1.24f,
                    (float) metricGlyphs.getVisualBounds().getHeight() * 1.5f);
            int height = (int) Math.ceil(layouts.size() * lineHeight + pad * 2);
            BufferedImage image = new BufferedImage(key.pixelWidth, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            configure(g);
            float y = pad + key.pixelHeight;
            for (TextLayout layout : layouts) {
                layout.draw(g, pad, y);
                y += lineHeight;
            }
            g.dispose();
            pg.dispose();
            return image;
        } catch (Throwable failure) {
            TidalLyricsHud.logRasterFailure(key.text, failure);
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        }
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
        try (var stream = TidalLyricsRasterizer.class.getResourceAsStream("/assets/tidal/font/noto_sans.ttf")) {
            if (stream != null) result.add(Font.createFont(Font.TRUETYPE_FONT, stream));
        }
        String[] names = {"Segoe UI", "Microsoft YaHei", "Yu Gothic", "Malgun Gothic",
                "Nirmala UI", "Leelawadee UI", "Segoe UI Emoji", "Tahoma", "Arial"};
        for (String name : names) {
            Font font = new Font(name, Font.PLAIN, 12);
            if (font.getFamily(java.util.Locale.ROOT).equalsIgnoreCase(name)) result.add(font);
        }
        try (var stream = TidalLyricsRasterizer.class.getResourceAsStream(
                "/assets/minecraft/font/unifont.ttf")) {
            if (stream != null) result.add(Font.createFont(Font.TRUETYPE_FONT, stream));
        }
        fonts = List.copyOf(result);
        return fonts;
    }

    private record Key(String text, int pixelWidth, int pixelHeight, double scaleX, double scaleY) {}
    private static final class Entry {
        final Identifier id;
        volatile BufferedImage image;
        volatile DynamicTexture texture;
        volatile Future<?> work;
        volatile int pixelWidth;
        volatile int pixelHeight;
        volatile boolean vanillaFallback;
        boolean uploadQueued;
        Entry(Identifier id) { this.id = id; }
    }

    private static final class LyricsTexture extends DynamicTexture {
        LyricsTexture(NativeImage image) {
            super(() -> "Tidal Java2D lyrics", image);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }
}
