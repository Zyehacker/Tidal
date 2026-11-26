package cc.tidal.tidal;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.tidal.graphine.draw.DrawList;
import dev.tidal.graphine.draw.DrawListVisitor;
import dev.tidal.graphine.draw.GlyphLayout;
import dev.tidal.graphine.draw.GraphineRenderBackend;
import dev.tidal.graphine.draw.ImageLayout;
import dev.tidal.graphine.draw.RectLayout;
import cc.tidal.tidal.mixin.TidalGuiGraphicsAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Supplier;

public final class GraphineRenderBackend1211 implements GraphineRenderBackend {
    private static final int STYLE_ROWS = 11;
    private static final int MAX_STYLE_WIDTH = 16384;
    private static final Identifier RECT_VERTEX = id("graphine_ui");
    private static final Identifier RECT_FRAGMENT = id("graphine_ui");
    private static final Identifier GLYPH_VERTEX = id("graphine_glyph");
    private static final Identifier GLYPH_FRAGMENT = id("graphine_glyph");
    private static final Identifier FULLSCREEN_VERTEX = id("graphine_fullscreen");
    private static final Identifier BLUR_FRAGMENT = id("graphine_blur");
    private static final Identifier RECT_PIPELINE_ID = id("graphine/ui");
    private static final Identifier GLYPH_PIPELINE_ID = id("graphine/glyph_msdf");
    private static final Identifier BITMAP_PIPELINE_ID = id("graphine/glyph_bitmap");
    private static final Identifier BLUR_DOWN_PIPELINE_ID = id("graphine/blur_down");
    private static final Identifier BLUR_UP_PIPELINE_ID = id("graphine/blur_up");

    private static final RenderPipeline RECT_PIPELINE = RenderPipeline.builder()
            .withLocation(RECT_PIPELINE_ID)
            .withVertexShader(RECT_VERTEX)
            .withFragmentShader(RECT_FRAGMENT)
            .withSampler("Sampler0")
            .withSampler("Sampler1")
            .withSampler("Sampler2")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withBlend(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA.getBlendFunction().orElseThrow())
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
            .build();

    private static final RenderPipeline GLYPH_PIPELINE = glyphPipeline(GLYPH_PIPELINE_ID, false);
    private static final RenderPipeline BITMAP_PIPELINE = glyphPipeline(BITMAP_PIPELINE_ID, true);
    private static final RenderPipeline BLUR_DOWN_PIPELINE = blurPipeline(
            BLUR_DOWN_PIPELINE_ID, "graphine_blur_down");
    private static final RenderPipeline BLUR_UP_PIPELINE = blurPipeline(
            BLUR_UP_PIPELINE_ID, "graphine_blur_up");

    private GuiGraphics graphics;
    private GpuTexture styleTexture;
    private GpuTextureView styleView;
    private ByteBuffer styleBytes;
    private int styleCapacity;

    private GpuTexture sceneTexture;
    private GpuTextureView sceneView;
    private GpuTexture[] blurTextures = new GpuTexture[4];
    private GpuTextureView[] blurViews = new GpuTextureView[4];
    private int framebufferWidth;
    private int framebufferHeight;
    private TextureFormat sceneFormat;

    private GpuSampler nearestSampler;
    private GpuSampler linearSampler;
    private boolean pipelinesCompiled;

    public void prepare(GuiGraphics graphics) {
        this.graphics = graphics;
    }

    @Override
    public void submit(DrawList list, int viewportWidthPx, int viewportHeightPx) {
        if (graphics == null || list == null || list.getCount() == 0) return;
        if (!pipelinesCompiled) {
            RenderSystem.getDevice().precompilePipeline(RECT_PIPELINE);
            RenderSystem.getDevice().precompilePipeline(GLYPH_PIPELINE);
            RenderSystem.getDevice().precompilePipeline(BITMAP_PIPELINE);
            RenderSystem.getDevice().precompilePipeline(BLUR_DOWN_PIPELINE);
            RenderSystem.getDevice().precompilePipeline(BLUR_UP_PIPELINE);
            pipelinesCompiled = true;
        }

        CommandCollector collector = new CommandCollector();
        list.accept(collector);
        if (!collector.rects.isEmpty()) {
            ensureSamplers();
            ensureStyleTexture(collector.rects.size());
            writeStyles(collector.rects, viewportWidthPx, viewportHeightPx);
            captureScene();
            if (list.maxBackdropBlurPx > 0f) {
                blurScene(list.maxBackdropBlurPx);
            }
        }

        var state = ((TidalGuiGraphicsAccessor) graphics).tidal$getGuiRenderState();
        if (!collector.rects.isEmpty()) {
            state.submitGuiElement(new RectElementState(
                    collector.rects, styleView,
                    list.maxBackdropBlurPx > 0f ? blurViews[3] : sceneView, sceneView,
                    nearestSampler, linearSampler));
        }
        for (Object overlay : collector.overlays) {
            if (overlay instanceof GlyphCommand glyph) {
                AbstractTexture texture = Minecraft.getInstance().getTextureManager()
                        .getTexture(glyph.atlas == GlyphLayout.ATLAS_FONT
                                ? GraphineAtlasSource1211.fontAtlas()
                                : GraphineAtlasSource1211.iconAtlas());
                if (texture.getTextureView() == null) continue;
                state.submitGuiElement(new GlyphElementState(glyph, texture.getTextureView(),
                        texture.getSampler(),
                        glyph.mode == 1 ? BITMAP_PIPELINE : GLYPH_PIPELINE));
            } else {
                ImageCommand image = (ImageCommand) overlay;
                LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(image.assetPath);
                Identifier textureId = asset.currentColorTint()
                        ? LiquidGlassAssets.texture(asset, image.color)
                        : LiquidGlassAssets.texture(asset);
                if (textureId == null) continue;
                AbstractTexture texture = Minecraft.getInstance().getTextureManager()
                        .getTexture(textureId);
                if (texture.getTextureView() == null) continue;
                float alpha = image.alpha * ((image.color >>> 24) & 255) / 255f;
                GpuSampler sampler = texture.getSampler() == null
                        ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                        : texture.getSampler();
                state.submitGuiElement(new ImageElementState(image, withAlpha(0xFFFFFFFF, alpha),
                        texture.getTextureView(), sampler));
            }
        }
        graphics = null;
    }

    @Override
    public void release() {
        graphics = null;
        closeStyleTexture();
        closeSceneTextures();
        // Samplers returned by Minecraft's sampler cache are cache-owned resources.
        // Drop our references but never close the shared cached instances.
        nearestSampler = null;
        linearSampler = null;
        pipelinesCompiled = false;
    }

    private void ensureSamplers() {
        if (nearestSampler == null || linearSampler == null) {
            var cache = RenderSystem.getSamplerCache();
            nearestSampler = cache.getClampToEdge(FilterMode.NEAREST);
            linearSampler = cache.getClampToEdge(FilterMode.LINEAR);
        }
    }

    private void ensureStyleTexture(int requiredWidth) {
        if (requiredWidth > MAX_STYLE_WIDTH) {
            throw new IllegalStateException("Graphine DrawList exceeds the 1.21.11 style atlas limit");
        }
        int width = 1;
        while (width < requiredWidth) width <<= 1;
        if (styleTexture != null && styleCapacity >= width) return;
        closeStyleTexture();
        styleCapacity = width;
        int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
        styleTexture = RenderSystem.getDevice().createTexture(
                () -> "Graphine 1.21.11 DrawList styles", usage,
                TextureFormat.RGBA8, styleCapacity, STYLE_ROWS, 1, 1);
        styleView = RenderSystem.getDevice().createTextureView(styleTexture);
        styleBytes = ByteBuffer.allocateDirect(styleCapacity * STYLE_ROWS * 4);
    }

    private void writeStyles(List<RectCommand> rects, int viewportWidth, int viewportHeight) {
        styleBytes.clear();
        for (int i = 0; i < rects.size(); i++) {
            RectCommand r = rects.get(i);
            color(i, 0, r.fillA);
            color(i, 1, r.fillB);
            color(i, 2, r.border);
            color(i, 3, r.shadow);
            float minSide = Math.max(1f, Math.min(r.w, r.h));
            values(i, 4,
                    unit(r.rTl / minSide), unit(r.rTr / minSide),
                    unit(r.rBr / minSide), unit(r.rBl / minSide));
            values(i, 5,
                    unit(r.borderWidth / minSide), unit(r.shadowBlur / minSide),
                    unit(r.rim), unit(r.alpha));
            values(i, 6,
                    signed(r.shadowDx / minSide), signed(r.shadowDy / minSide),
                    unit(r.backdropBlur / minSide), unit(r.saturation / 2f));
            values(i, 7,
                    unit(r.gradX * 0.5f + 0.5f), unit(r.gradY * 0.5f + 0.5f), 0f, 0f);
            double xScale = Math.max(1, viewportWidth);
            double yScale = Math.max(1, viewportHeight);
            double clipX = r.clipW > 0f ? r.clipX / xScale : 0f;
            double clipY = r.clipW > 0f ? r.clipY / yScale : 0f;
            double clipW = r.clipW > 0f ? r.clipW / xScale : 0f;
            double clipH = r.clipW > 0f ? r.clipH / yScale : 0f;
            shorts(i, 8, clipX, clipY);
            shorts(i, 9, clipW, clipH);
            values(i, 10, unit(r.clipRadius / Math.max(1f, Math.min(r.clipW, r.clipH))),
                    0f, 0f, 0f);
        }
        styleBytes.position(0);
        styleBytes.limit(styleCapacity * STYLE_ROWS * 4);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToTexture(styleTexture, styleBytes, NativeImage.Format.RGBA,
                0, 0, 0, 0, styleCapacity, STYLE_ROWS);
    }

    private void captureScene() {
        var mainTarget = Minecraft.getInstance().getMainRenderTarget();
        GpuTexture source = mainTarget.getColorTexture();
        int width = source.getWidth(0);
        int height = source.getHeight(0);
        ensureSceneTextures(width, height, source.getFormat());
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(source, sceneTexture, 0, 0, 0, 0, 0, width, height);
    }

    private void blurScene(float radiusPx) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        renderPass(encoder, blurViews[0], sceneView, BLUR_DOWN_PIPELINE);
        renderPass(encoder, blurViews[1], blurViews[0], BLUR_DOWN_PIPELINE);
        if (radiusPx > 16f) {
            renderPass(encoder, blurViews[2], blurViews[1], BLUR_DOWN_PIPELINE);
            renderPass(encoder, blurViews[1], blurViews[2], BLUR_UP_PIPELINE);
        }
        renderPass(encoder, blurViews[0], blurViews[1], BLUR_UP_PIPELINE);
        renderPass(encoder, blurViews[3], blurViews[0], BLUR_UP_PIPELINE);
    }

    private void ensureSceneTextures(int width, int height, TextureFormat format) {
        if (sceneTexture != null && framebufferWidth == width && framebufferHeight == height
                && sceneFormat == format) return;
        closeSceneTextures();
        framebufferWidth = width;
        framebufferHeight = height;
        sceneFormat = format;
        int sampleUsage = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;
        sceneTexture = createTexture("Graphine source scene", format, width, height, sampleUsage);
        sceneView = RenderSystem.getDevice().createTextureView(sceneTexture);
        int blurUsage = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
        int[][] sizes = {
                {Math.max(1, width / 2), Math.max(1, height / 2)},
                {Math.max(1, width / 4), Math.max(1, height / 4)},
                {Math.max(1, width / 8), Math.max(1, height / 8)},
                {width, height}
        };
        for (int i = 0; i < sizes.length; i++) {
            blurTextures[i] = createTexture("Graphine blur " + i, format,
                    sizes[i][0], sizes[i][1], blurUsage);
            blurViews[i] = RenderSystem.getDevice().createTextureView(blurTextures[i]);
        }
    }

    private static GpuTexture createTexture(String name, TextureFormat format,
                                            int width, int height, int usage) {
        return RenderSystem.getDevice().createTexture(
                () -> name, usage, format, width, height, 1, 1);
    }

    private static void renderPass(CommandEncoder encoder, GpuTextureView output,
                                   GpuTextureView input, RenderPipeline pipeline) {
        try (RenderPass pass = encoder.createRenderPass(
                () -> "Graphine backdrop blur", output, OptionalInt.empty())) {
            pass.setPipeline(pipeline);
            pass.bindTexture("Sampler0", input,
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }

    private void closeStyleTexture() {
        if (styleView != null) styleView.close();
        if (styleTexture != null) styleTexture.close();
        styleView = null;
        styleTexture = null;
        styleBytes = null;
        styleCapacity = 0;
    }

    private void closeSceneTextures() {
        if (sceneView != null) sceneView.close();
        if (sceneTexture != null) sceneTexture.close();
        sceneView = null;
        sceneTexture = null;
        for (int i = 0; i < blurTextures.length; i++) {
            if (blurViews[i] != null) blurViews[i].close();
            if (blurTextures[i] != null) blurTextures[i].close();
            blurViews[i] = null;
            blurTextures[i] = null;
        }
        framebufferWidth = 0;
        framebufferHeight = 0;
        sceneFormat = null;
    }

    private static RenderPipeline glyphPipeline(Identifier location, boolean bitmap) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(location)
                .withVertexShader(GLYPH_VERTEX)
                .withFragmentShader(GLYPH_FRAGMENT)
                .withSampler("Sampler0")
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withBlend(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA.getBlendFunction().orElseThrow())
                .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS);
        if (bitmap) builder.withShaderDefine("GRAPHINE_BITMAP");
        return builder.build();
    }

    private static RenderPipeline blurPipeline(Identifier location, String fragment) {
        return RenderPipeline.builder()
                .withLocation(location)
                .withVertexShader(FULLSCREEN_VERTEX)
                .withFragmentShader(id(fragment))
                .withSampler("Sampler0")
                .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .withoutBlend()
                .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES)
                .build();
    }

    private static int withAlpha(int color, float multiplier) {
        int alpha = Math.round(((color >>> 24) & 255)
                * Math.max(0f, Math.min(1f, multiplier)));
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("tidal", path);
    }

    private static float unit(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static float signed(float value) {
        return Math.max(0f, Math.min(1f, value * 0.5f + 0.5f));
    }

    private void color(int index, int row, int argb) {
        int offset = (row * styleCapacity + index) * 4;
        styleBytes.put(offset, (byte) ((argb >>> 16) & 255));
        styleBytes.put(offset + 1, (byte) ((argb >>> 8) & 255));
        styleBytes.put(offset + 2, (byte) (argb & 255));
        styleBytes.put(offset + 3, (byte) ((argb >>> 24) & 255));
    }

    private void values(int index, int row, float r, float g, float b, float a) {
        int offset = (row * styleCapacity + index) * 4;
        styleBytes.put(offset, (byte) Math.round(unit(r) * 255f));
        styleBytes.put(offset + 1, (byte) Math.round(unit(g) * 255f));
        styleBytes.put(offset + 2, (byte) Math.round(unit(b) * 255f));
        styleBytes.put(offset + 3, (byte) Math.round(unit(a) * 255f));
    }

    private void shorts(int index, int row, double x, double y) {
        int offset = (row * styleCapacity + index) * 4;
        int xx = (int) Math.round(Math.max(0.0, Math.min(1.0, x)) * 65535.0);
        int yy = (int) Math.round(Math.max(0.0, Math.min(1.0, y)) * 65535.0);
        styleBytes.put(offset, (byte) xx);
        styleBytes.put(offset + 1, (byte) (xx >>> 8));
        styleBytes.put(offset + 2, (byte) yy);
        styleBytes.put(offset + 3, (byte) (yy >>> 8));
    }

    private static final class CommandCollector implements DrawListVisitor {
        final List<RectCommand> rects = new ArrayList<>();
        final List<Object> overlays = new ArrayList<>();

        @Override
        public void rect(float[] f, int fb, int[] ints, int ib) {
            rects.add(new RectCommand(
                    f[fb + RectLayout.X], f[fb + RectLayout.Y],
                    f[fb + RectLayout.W], f[fb + RectLayout.H],
                    f[fb + RectLayout.R_TL], f[fb + RectLayout.R_TR],
                    f[fb + RectLayout.R_BR], f[fb + RectLayout.R_BL],
                    f[fb + RectLayout.BORDER_W], f[fb + RectLayout.SHADOW_BLUR],
                    f[fb + RectLayout.RIM], f[fb + RectLayout.ALPHA],
                    f[fb + RectLayout.SHADOW_DX], f[fb + RectLayout.SHADOW_DY],
                    f[fb + RectLayout.BACKDROP_BLUR], f[fb + RectLayout.SATURATION],
                    f[fb + RectLayout.GRAD_X], f[fb + RectLayout.GRAD_Y],
                    f[fb + RectLayout.CLIP_RADIUS], f[fb + RectLayout.CLIP_X],
                    f[fb + RectLayout.CLIP_Y], f[fb + RectLayout.CLIP_W],
                    f[fb + RectLayout.CLIP_H], ints[ib + RectLayout.FILL_A],
                    ints[ib + RectLayout.FILL_B], ints[ib + RectLayout.BORDER],
                    ints[ib + RectLayout.SHADOW], rects.size()));
        }

        @Override
        public void glyph(float[] f, int fb, int[] ints, int ib) {
            overlays.add(new GlyphCommand(
                    f[fb + GlyphLayout.X], f[fb + GlyphLayout.Y],
                    f[fb + GlyphLayout.W], f[fb + GlyphLayout.H],
                    f[fb + GlyphLayout.U0], f[fb + GlyphLayout.V0],
                    f[fb + GlyphLayout.U1], f[fb + GlyphLayout.V1],
                    f[fb + GlyphLayout.ALPHA], f[fb + GlyphLayout.CLIP_X],
                    f[fb + GlyphLayout.CLIP_Y], f[fb + GlyphLayout.CLIP_W],
                    f[fb + GlyphLayout.CLIP_H], ints[ib + GlyphLayout.COLOR],
                    ints[ib + GlyphLayout.ATLAS], ints[ib + GlyphLayout.MODE]));
        }

        @Override
        public void image(float[] f, int fb, int[] ints, int ib, String assetPath) {
            overlays.add(new ImageCommand(
                    f[fb + ImageLayout.X], f[fb + ImageLayout.Y],
                    f[fb + ImageLayout.W], f[fb + ImageLayout.H],
                    f[fb + ImageLayout.ALPHA],
                    f[fb + ImageLayout.CLIP_X], f[fb + ImageLayout.CLIP_Y],
                    f[fb + ImageLayout.CLIP_W], f[fb + ImageLayout.CLIP_H],
                    ints[ib + ImageLayout.COLOR], assetPath));
        }
    }

    private record RectCommand(
            float x, float y, float w, float h,
            float rTl, float rTr, float rBr, float rBl,
            float borderWidth, float shadowBlur, float rim, float alpha,
            float shadowDx, float shadowDy, float backdropBlur, float saturation,
            float gradX, float gradY, float clipRadius,
            float clipX, float clipY, float clipW, float clipH,
            int fillA, int fillB, int border, int shadow, int styleIndex) {}

    private record GlyphCommand(
            float x, float y, float w, float h, float u0, float v0, float u1, float v1,
            float alpha, float clipX, float clipY, float clipW, float clipH,
            int color, int atlas, int mode) {}

    private record ImageCommand(
            float x, float y, float w, float h, float alpha,
            float clipX, float clipY, float clipW, float clipH,
            int color, String assetPath) {}

    private record ImageElementState(
            ImageCommand image, int color, GpuTextureView texture, GpuSampler sampler
    ) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer out) {
            vertex(out, image.x, image.y, 0f, 0f);
            vertex(out, image.x, image.y + image.h, 0f, 1f);
            vertex(out, image.x + image.w, image.y + image.h, 1f, 1f);
            vertex(out, image.x + image.w, image.y, 1f, 0f);
        }

        private void vertex(VertexConsumer out, float x, float y, float u, float v) {
            out.addVertex(x, y, 0f).setUv(u, v).setColor(color);
        }

        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }
        @Override public TextureSetup textureSetup() {
            return TextureSetup.singleTexture(texture, sampler);
        }
        @Override public ScreenRectangle scissorArea() {
            return image.clipW > 0f && image.clipH > 0f
                    ? new ScreenRectangle((int) Math.floor(image.clipX),
                    (int) Math.floor(image.clipY), Math.max(1, (int) Math.ceil(image.clipW)),
                    Math.max(1, (int) Math.ceil(image.clipH)))
                    : null;
        }
        @Override public ScreenRectangle bounds() {
            return new ScreenRectangle((int) Math.floor(image.x), (int) Math.floor(image.y),
                    Math.max(1, (int) Math.ceil(image.w)),
                    Math.max(1, (int) Math.ceil(image.h)));
        }
    }

    private static final class RectElementState implements GuiElementRenderState {
        private final List<RectCommand> rects;
        private final TextureSetup textures;
        private final ScreenRectangle bounds;

        RectElementState(List<RectCommand> rects, GpuTextureView styles,
                         GpuTextureView blurred, GpuTextureView scene,
                         GpuSampler nearest, GpuSampler linear) {
            this.rects = rects;
            this.textures = new TextureSetup(styles, blurred, scene, nearest, linear, linear);
            int left = Integer.MAX_VALUE;
            int top = Integer.MAX_VALUE;
            int right = Integer.MIN_VALUE;
            int bottom = Integer.MIN_VALUE;
            for (RectCommand r : rects) {
                int pad = (int) Math.ceil(r.shadowBlur
                        + Math.max(Math.abs(r.shadowDx), Math.abs(r.shadowDy))) + 2;
                left = Math.min(left, (int) Math.floor(r.x - pad));
                top = Math.min(top, (int) Math.floor(r.y - pad));
                right = Math.max(right, (int) Math.ceil(r.x + r.w + pad));
                bottom = Math.max(bottom, (int) Math.ceil(r.y + r.h + pad));
            }
            this.bounds = new ScreenRectangle(left, top, Math.max(0, right - left),
                    Math.max(0, bottom - top));
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            for (RectCommand r : rects) {
                float pad = (float) Math.ceil(r.shadowBlur
                        + Math.max(Math.abs(r.shadowDx), Math.abs(r.shadowDy))) + 2f;
                float x0 = r.x - pad;
                float y0 = r.y - pad;
                float x1 = r.x + r.w + pad;
                float y1 = r.y + r.h + pad;
                float u0 = -pad / Math.max(1f, r.w);
                float v0 = -pad / Math.max(1f, r.h);
                float u1 = 1f - u0;
                float v1 = 1f - v0;
                int index = r.styleIndex;
                int color = 0xFF000000 | (index & 255) << 16
                        | ((index >>> 8) & 255) << 8 | ((index >>> 16) & 255);
                vertex(out, x0, y0, u0, v0, color);
                vertex(out, x0, y1, u0, v1, color);
                vertex(out, x1, y1, u1, v1, color);
                vertex(out, x1, y0, u1, v0, color);
            }
        }

        private static void vertex(VertexConsumer out, float x, float y,
                                   float u, float v, int color) {
            out.addVertex(x, y, 0f).setUv(u, v).setColor(color);
        }

        @Override public RenderPipeline pipeline() { return RECT_PIPELINE; }
        @Override public TextureSetup textureSetup() { return textures; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public ScreenRectangle bounds() { return bounds; }
    }

    private static final class GlyphElementState implements GuiElementRenderState {
        private final GlyphCommand glyph;
        private final GpuTextureView atlas;
        private final GpuSampler sampler;
        private final RenderPipeline pipeline;
        private final ScreenRectangle bounds;
        private final ScreenRectangle scissor;

        GlyphElementState(GlyphCommand glyph, GpuTextureView atlas, GpuSampler sampler,
                          RenderPipeline pipeline) {
            this.glyph = glyph;
            this.atlas = atlas;
            this.sampler = sampler;
            this.pipeline = pipeline;
            this.bounds = new ScreenRectangle((int) Math.floor(glyph.x), (int) Math.floor(glyph.y),
                    Math.max(0, (int) Math.ceil(glyph.w)), Math.max(0, (int) Math.ceil(glyph.h)));
            this.scissor = glyph.clipW > 0f && glyph.clipH > 0f
                    ? new ScreenRectangle((int) glyph.clipX, (int) glyph.clipY,
                    Math.max(0, (int) glyph.clipW), Math.max(0, (int) glyph.clipH))
                    : null;
        }

        @Override
        public void buildVertices(VertexConsumer out) {
            int color = glyph.color;
            int alpha = Math.round(((color >>> 24) & 255) * glyph.alpha);
            color = (color & 0x00FFFFFF) | (alpha << 24);
            vertex(out, glyph.x, glyph.y, glyph.u0, glyph.v0, color);
            vertex(out, glyph.x, glyph.y + glyph.h, glyph.u0, glyph.v1, color);
            vertex(out, glyph.x + glyph.w, glyph.y + glyph.h, glyph.u1, glyph.v1, color);
            vertex(out, glyph.x + glyph.w, glyph.y, glyph.u1, glyph.v0, color);
        }

        private static void vertex(VertexConsumer out, float x, float y,
                                   float u, float v, int color) {
            out.addVertex(x, y, 0f).setUv(u, v).setColor(color);
        }

        @Override public RenderPipeline pipeline() { return pipeline; }
        @Override public TextureSetup textureSetup() {
            return TextureSetup.singleTexture(atlas, sampler);
        }
        @Override public ScreenRectangle scissorArea() { return scissor; }
        @Override public ScreenRectangle bounds() { return bounds; }
    }
}
