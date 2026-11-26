package cc.tidal.tidal;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.tidal.graphine.draw.DrawList;
import dev.tidal.graphine.draw.DrawListVisitor;
import dev.tidal.graphine.draw.GlyphLayout;
import dev.tidal.graphine.draw.GraphineRenderBackend;
import dev.tidal.graphine.draw.ImageLayout;
import dev.tidal.graphine.draw.RectLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import cc.tidal.tidal.mixin.GuiGraphicsExtractorAccessor;
import org.joml.Matrix4f;

import java.util.Optional;

public final class GraphineRenderBackend262 implements GraphineRenderBackend {
    private static final float MAX_SHADER_RADIUS = 256f;
    private static final float MAX_VIEW_SIZE = 8192f;
    private static final float REFERENCE_BACKDROP_SCALE = 0.5f;
    private static final VertexFormat GLASS_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_UNORM)
            .addAttribute("UV2", GpuFormat.RG16_UNORM)
            .build();
    private static final VertexFormat GLYPH_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_UNORM)
            .addAttribute("UV2", GpuFormat.RG16_UNORM)
            .build();
    private static final RenderPipeline GLASS_PIPELINE =
            createGuiPipeline("graphine_sdf", RenderPipelines.GUI_TEXTURED, GLASS_FORMAT);
    private static final RenderPipeline GLYPH_PIPELINE =
            createGuiPipeline("graphine_glyph", RenderPipelines.GUI_TEXTURED, GLYPH_FORMAT);
    private static final RenderPipeline BACKDROP_BLUR_PIPELINE = createBlurPipeline();

    private GuiGraphicsExtractor graphics;
    private GpuTexture backdropCopy;
    private GpuTextureView backdropCopyView;
    private GpuTexture backdropBlur;
    private GpuTextureView backdropBlurView;
    private GpuTexture backdropBlurScratch;
    private GpuTextureView backdropBlurScratchView;
    private TextureSetup backdropTextureSetup;
    private GpuSampler backdropSampler;
    private int backdropWidth;
    private int backdropHeight;
    private int backdropPasses;
    private float backdropScale;
    private boolean captureRequested;

    private static RenderPipeline createGuiPipeline(
            String shader, RenderPipeline gui, VertexFormat format) {
        RenderPipeline.Snippet guiUniforms = new RenderPipeline.Snippet(
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(gui.getBindGroupLayouts()),
                new ColorTargetState[]{new ColorTargetState(BlendFunction.TRANSLUCENT)},
                1,
                Optional.of(new DepthStencilState(CompareOp.ALWAYS_PASS, false)),
                Optional.of(PolygonMode.FILL),
                Optional.of(false),
                new VertexFormat[0],
                Optional.of(PrimitiveTopology.QUADS));
        return RenderPipeline.builder(guiUniforms)
                .withLocation(Identifier.fromNamespaceAndPath("tidal", shader))
                .withVertexShader(Identifier.fromNamespaceAndPath("tidal", "core/" + shader))
                .withFragmentShader(Identifier.fromNamespaceAndPath("tidal", "core/" + shader))
                .withVertexBinding(0, format)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .build();
    }

    private static RenderPipeline createBlurPipeline() {
        RenderPipeline.Snippet textured = new RenderPipeline.Snippet(
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(RenderPipelines.GUI_TEXTURED.getBindGroupLayouts()),
                new ColorTargetState[]{new ColorTargetState(
                        new BlendFunction(BlendFactor.ONE, BlendFactor.ZERO))},
                1, Optional.empty(), Optional.of(PolygonMode.FILL),
                Optional.of(false), new VertexFormat[0],
                Optional.of(PrimitiveTopology.TRIANGLES));
        return RenderPipeline.builder(textured)
                .withLocation(Identifier.fromNamespaceAndPath("tidal", "graphine_blur"))
                .withVertexShader(Identifier.fromNamespaceAndPath("tidal", "core/graphine_blur"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("tidal", "core/graphine_blur"))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .build();
    }

    public void prepare(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
        captureRequested = ensureBackdropResources();
    }

    public boolean isPrepared() {
        return graphics != null;
    }

    public void captureBackdropForGui() {
        if (!captureRequested) return;
        captureRequested = false;
        GpuTexture source = Minecraft.getInstance().gameRenderer
                .mainRenderTarget().getColorTexture();
        if (source == null || !ensureBackdropResources(source)) return;

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.copyTextureToTexture(source, backdropCopy,
                0, 0, 0, 0, 0, backdropWidth, backdropHeight);
        GpuTextureView input = backdropCopyView;
        GpuTextureView output = backdropBlurView;
        for (int pass = 0; pass < backdropPasses; pass++) {
            runBackdropBlurPass(encoder, input, output);
            input = output;
            output = output == backdropBlurView
                    ? backdropBlurScratchView : backdropBlurView;
        }
        backdropTextureSetup = TextureSetup.singleTexture(input, backdropSampler);
        encoder.submit();
    }

    private void runBackdropBlurPass(
            CommandEncoder encoder, GpuTextureView input, GpuTextureView output) {
        try (RenderPass pass = encoder.createRenderPass(
                () -> "Tidal Graphine backdrop blur", output, Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms",
                    RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f()));
            pass.setPipeline(BACKDROP_BLUR_PIPELINE);
            pass.bindTexture("Sampler0", input, backdropSampler);
            pass.draw(3, 1, 0, 0);
        }
    }

    public TextureSetup backdropTextureSetup() {
        return backdropTextureSetup == null
                ? TextureSetup.noTexture() : backdropTextureSetup;
    }

    public void invalidateBackdropResources() {
        captureRequested = false;
        releaseBackdropResources();
    }

    @Override
    public void submit(DrawList list, int viewportWidthPx, int viewportHeightPx) {
        if (graphics == null || list == null || list.getCount() == 0) return;
        list.accept(new RectVisitor());
    }

    @Override
    public void release() {
        graphics = null;
    }

    private boolean ensureBackdropResources() {
        GpuTexture source = Minecraft.getInstance().gameRenderer
                .mainRenderTarget().getColorTexture();
        return source != null && ensureBackdropResources(source);
    }

    private boolean ensureBackdropResources(GpuTexture source) {
        int width = source.getWidth(0);
        int height = source.getHeight(0);
        if (width <= 0 || height <= 0) return false;
        TidalGlassFrostConfig.Settings settings = TidalGlassFrostConfig.settings();
        int passes = Math.max(1, settings.passes());
        float scale = Math.max(0.1f, Math.min(1f, settings.downsample()));
        if (backdropCopy != null && !backdropCopy.isClosed()
                && backdropWidth == width && backdropHeight == height
                && backdropCopy.getFormat() == source.getFormat()
                && backdropPasses == passes && backdropScale == scale) {
            return true;
        }

        releaseBackdropResources();
        backdropWidth = width;
        backdropHeight = height;
        backdropPasses = passes;
        backdropScale = scale;
        int blurWidth = Math.max(1, Math.round(width * backdropScale));
        int blurHeight = Math.max(1, Math.round(height * backdropScale));
        var device = RenderSystem.getDevice();
        backdropCopy = device.createTexture(
                () -> "Tidal Graphine backdrop copy",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                source.getFormat(), width, height, 1, 1);
        backdropCopyView = device.createTextureView(backdropCopy);
        backdropBlur = device.createTexture(
                () -> "Tidal Graphine backdrop blur",
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                source.getFormat(), blurWidth, blurHeight, 1, 1);
        backdropBlurView = device.createTextureView(backdropBlur);
        backdropBlurScratch = device.createTexture(
                () -> "Tidal Graphine backdrop blur scratch",
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                source.getFormat(), blurWidth, blurHeight, 1, 1);
        backdropBlurScratchView = device.createTextureView(backdropBlurScratch);
        backdropSampler = RenderSystem.getSamplerCache()
                .getClampToEdge(FilterMode.LINEAR);
        backdropTextureSetup = TextureSetup.singleTexture(backdropBlurView, backdropSampler);
        return true;
    }

    private void releaseBackdropResources() {
        backdropTextureSetup = null;
        if (backdropCopyView != null) backdropCopyView.close();
        if (backdropCopy != null) backdropCopy.close();
        if (backdropBlurView != null) backdropBlurView.close();
        if (backdropBlur != null) backdropBlur.close();
        if (backdropBlurScratchView != null) backdropBlurScratchView.close();
        if (backdropBlurScratch != null) backdropBlurScratch.close();
        backdropCopyView = null;
        backdropCopy = null;
        backdropBlurView = null;
        backdropBlur = null;
        backdropBlurScratchView = null;
        backdropBlurScratch = null;
        backdropSampler = null;
        backdropWidth = 0;
        backdropHeight = 0;
        backdropPasses = 0;
        backdropScale = 0f;
    }

    private final class RectVisitor implements DrawListVisitor {
        @Override
        public void rect(float[] values, int f, int[] colors, int i) {
            if (graphics == null) return;
            float scaleX = (float) LiquidGlassAssets.deviceScaleX();
            float scaleY = (float) LiquidGlassAssets.deviceScaleY();
            float x = values[f + RectLayout.X] / scaleX;
            float y = values[f + RectLayout.Y] / scaleY;
            float width = values[f + RectLayout.W] / scaleX;
            float height = values[f + RectLayout.H] / scaleY;
            if (width <= 0f || height <= 0f) return;
            float radius = Math.max(0f, values[f + RectLayout.R_TL]);
            float rim = Math.max(0f, values[f + RectLayout.RIM]);
            float blur = Math.max(0f, values[f + RectLayout.BACKDROP_BLUR]);
            float saturation = Math.max(0f, values[f + RectLayout.SATURATION]);
            int fillA = withAlpha(colors[i + RectLayout.FILL_A],
                    values[f + RectLayout.ALPHA]);
            int fillB = withAlpha(colors[i + RectLayout.FILL_B],
                    values[f + RectLayout.ALPHA]);
            ScreenRectangle bounds = screenRect(x, y, width, height);
            ScreenRectangle clip = clipRect(values, f, scaleX, scaleY);
            GuiRenderState state =
                    ((GuiGraphicsExtractorAccessor) graphics).tidal$getGuiRenderState();
            state.addGuiElement(new GlassRectState(
                    x, y, width, height, radius, rim,
                    blur * (backdropScale / REFERENCE_BACKDROP_SCALE), saturation,
                    fillA, fillB, graphics.guiWidth(), graphics.guiHeight(), bounds, clip));
        }

        @Override
        public void glyph(float[] values, int f, int[] data, int i) {
            if (graphics == null) return;
            int atlas = data[i + GlyphLayout.ATLAS];
            Identifier atlasId = atlas == GlyphLayout.ATLAS_FONT
                    ? GraphineAtlasSource262.fontAtlas()
                    : GraphineAtlasSource262.iconAtlas();
            AbstractTexture texture = Minecraft.getInstance().getTextureManager()
                    .getTexture(atlasId);
            if (texture.getTextureView() == null) return;
            float scaleX = (float) LiquidGlassAssets.deviceScaleX();
            float scaleY = (float) LiquidGlassAssets.deviceScaleY();
            float x = values[f + GlyphLayout.X] / scaleX;
            float y = values[f + GlyphLayout.Y] / scaleY;
            float width = values[f + GlyphLayout.W] / scaleX;
            float height = values[f + GlyphLayout.H] / scaleY;
            if (width <= 0f || height <= 0f) return;
            int color = withAlpha(data[i + GlyphLayout.COLOR],
                    values[f + GlyphLayout.ALPHA]);
            ScreenRectangle bounds = screenRect(x, y, width, height);
            ScreenRectangle clip = clipRect(values, f, scaleX, scaleY,
                    GlyphLayout.CLIP_X, GlyphLayout.CLIP_Y,
                    GlyphLayout.CLIP_W, GlyphLayout.CLIP_H);
            GuiRenderState state =
                    ((GuiGraphicsExtractorAccessor) graphics).tidal$getGuiRenderState();
            state.addGuiElement(new GlyphRenderState(
                    x, y, width, height,
                    values[f + GlyphLayout.U0], values[f + GlyphLayout.V0],
                    values[f + GlyphLayout.U1], values[f + GlyphLayout.V1],
                    values[f + GlyphLayout.PX_RANGE],
                    values[f + GlyphLayout.CELL_W], values[f + GlyphLayout.CELL_H],
                    color, data[i + GlyphLayout.MODE], texture.getTextureView(),
                    texture.getSampler() == null
                            ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                            : texture.getSampler(),
                    bounds, clip));
        }

        @Override
        public void image(float[] values, int f, int[] data, int i, String assetPath) {
            if (graphics == null) return;
            float scaleX = (float) LiquidGlassAssets.deviceScaleX();
            float scaleY = (float) LiquidGlassAssets.deviceScaleY();
            float x = values[f + ImageLayout.X] / scaleX;
            float y = values[f + ImageLayout.Y] / scaleY;
            float width = values[f + ImageLayout.W] / scaleX;
            float height = values[f + ImageLayout.H] / scaleY;
            if (width <= 0f || height <= 0f) return;

            LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(assetPath);
            int tint = data[i + ImageLayout.COLOR];
            Identifier textureId = asset.currentColorTint()
                    ? LiquidGlassAssets.texture(asset, tint)
                    : LiquidGlassAssets.texture(asset);
            if (textureId == null) return;
            AbstractTexture texture = Minecraft.getInstance().getTextureManager()
                    .getTexture(textureId);
            GpuTextureView view = texture.getTextureView();
            if (view == null) return;

            float alpha = values[f + ImageLayout.ALPHA]
                    * ((tint >>> 24) & 255) / 255f;
            int color = withAlpha(0xFFFFFFFF, alpha);
            ScreenRectangle bounds = screenRect(x, y, width, height);
            ScreenRectangle clip = clipRect(values, f, scaleX, scaleY,
                    ImageLayout.CLIP_X, ImageLayout.CLIP_Y,
                    ImageLayout.CLIP_W, ImageLayout.CLIP_H);
            GpuSampler sampler = texture.getSampler() == null
                    ? RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
                    : texture.getSampler();
            GuiRenderState state =
                    ((GuiGraphicsExtractorAccessor) graphics).tidal$getGuiRenderState();
            state.addGuiElement(new SvgImageRenderState(x, y, width, height, color, view,
                    sampler, bounds, clip));
        }
    }

    private record GlassRectState(
            float x, float y, float width, float height, float radius, float rim,
            float blur, float saturation, int fillA, int fillB,
            int viewportWidth, int viewportHeight,
            ScreenRectangle bounds, ScreenRectangle clip
    ) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            vertex(consumer, x, y, 0f, 0f, fillA);
            vertex(consumer, x, y + height, 0f, 1f, fillB);
            vertex(consumer, x + width, y + height, 1f, 1f, fillB);
            vertex(consumer, x + width, y, 1f, 0f, fillA);
        }

        private void vertex(VertexConsumer consumer, float x, float y,
                            float u, float v, int color) {
            consumer.addVertex(x, y, blur)
                    .setColor(color)
                    .setUv(u, v)
                    .setUv1(GraphineRenderBackend262.encode(viewportWidth, MAX_VIEW_SIZE),
                            GraphineRenderBackend262.encode(viewportHeight, MAX_VIEW_SIZE))
                    .setUv2(GraphineRenderBackend262.encode(radius, MAX_SHADER_RADIUS),
                            GraphineRenderBackend262.encodeStyle(rim, saturation));
        }

        @Override
        public RenderPipeline pipeline() {
            return GLASS_PIPELINE;
        }

        @Override
        public TextureSetup textureSetup() {
            return TidalClient.GRAPHINE_BACKEND.backdropTextureSetup();
        }

        @Override
        public ScreenRectangle scissorArea() {
            return clip;
        }

    }

    private record GlyphRenderState(
            float x, float y, float width, float height,
            float u0, float v0, float u1, float v1,
            float pxRange, float cellWidth, float cellHeight, int color, int mode,
            com.mojang.blaze3d.textures.GpuTextureView atlas,
            com.mojang.blaze3d.textures.GpuSampler sampler,
            ScreenRectangle bounds, ScreenRectangle clip
    ) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            glyphVertex(consumer, x, y, u0, v0);
            glyphVertex(consumer, x, y + height, u0, v1);
            glyphVertex(consumer, x + width, y + height, u1, v1);
            glyphVertex(consumer, x + width, y, u1, v0);
        }

        private void glyphVertex(VertexConsumer consumer, float x, float y, float u, float v) {
            consumer.addVertex(x, y, 0f)
                    .setColor(color)
                    .setUv(u, v)
                    .setUv1(GraphineRenderBackend262.encode(cellWidth, 1024f),
                            GraphineRenderBackend262.encode(cellHeight, 1024f))
                    .setUv2(GraphineRenderBackend262.encode(pxRange, 32f),
                            mode == 0 ? 0 : 65535);
        }

        @Override
        public RenderPipeline pipeline() {
            return GLYPH_PIPELINE;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.singleTexture(atlas, sampler);
        }

        @Override
        public ScreenRectangle scissorArea() {
            return clip;
        }
    }

    private record SvgImageRenderState(
            float x, float y, float width, float height, int color,
            GpuTextureView texture, GpuSampler sampler,
            ScreenRectangle bounds, ScreenRectangle clip
    ) implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer consumer) {
            imageVertex(consumer, x, y, 0f, 0f);
            imageVertex(consumer, x, y + height, 0f, 1f);
            imageVertex(consumer, x + width, y + height, 1f, 1f);
            imageVertex(consumer, x + width, y, 1f, 0f);
        }

        private void imageVertex(VertexConsumer consumer, float x, float y,
                                 float u, float v) {
            consumer.addVertex(x, y, 0f).setUv(u, v).setColor(color);
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI_TEXTURED;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.singleTexture(texture, sampler);
        }

        @Override
        public ScreenRectangle scissorArea() {
            return clip;
        }
    }

    private static ScreenRectangle clipRect(
            float[] values, int offset, float scaleX, float scaleY) {
        return clipRect(values, offset, scaleX, scaleY,
                RectLayout.CLIP_X, RectLayout.CLIP_Y,
                RectLayout.CLIP_W, RectLayout.CLIP_H);
    }

    private static ScreenRectangle clipRect(float[] values, int offset,
                                            float scaleX, float scaleY,
                                            int xIndex, int yIndex, int wIndex, int hIndex) {
        float width = values[offset + wIndex];
        float height = values[offset + hIndex];
        if (width <= 0f || height <= 0f) return null;
        return screenRect(values[offset + xIndex] / scaleX,
                values[offset + yIndex] / scaleY, width / scaleX, height / scaleY);
    }

    private static ScreenRectangle screenRect(float x, float y, float width, float height) {
        return new ScreenRectangle((int) Math.floor(x), (int) Math.floor(y),
                Math.max(1, (int) Math.ceil(width)),
                Math.max(1, (int) Math.ceil(height)));
    }

    private static int encode(float value, float maximum) {
        return Math.round(Math.max(0f, Math.min(maximum, value))
                * 65535f / maximum);
    }

    private static int encodeStyle(float rim, float saturation) {
        int rimByte = Math.round(Math.max(0f, Math.min(2f, rim)) * 255f / 2f);
        int saturationByte =
                Math.round(Math.max(0f, Math.min(3f, saturation)) * 255f / 3f);
        return (saturationByte << 8) | rimByte;
    }

    private static int withAlpha(int color, float multiplier) {
        int alpha = Math.round(((color >>> 24) & 255)
                * Math.max(0f, Math.min(1f, multiplier)));
        return (alpha << 24) | (color & 0x00FFFFFF);
    }
}
