/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.BufferUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

/**
 * Tidal's backend-agnostic Apple-inspired Liquid Glass renderer.
 *
 * Uses Minecraft's Blaze3D {@link RenderPipeline}, {@link CommandEncoder},
 * {@link RenderPass}, {@link GpuTexture}, and {@link GpuBuffer} APIs with
 * std140 uniform blocks so the exact same pipeline runs natively on both
 * Vulkan (compiled to SPIR-V by Blaze3D) and OpenGL — zero raw GL calls.
 */
public final class GlassRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Glass");
    private static final int MAX_SHAPES = 192;
    /** Target-space blur radius mapped from an 8px diffusion radius at 1080p. */
    private static final int SHAPE_VEC4_STRIDE = 4;
    private static final int SHAPE_BUFFER_BYTES = MAX_SHAPES * SHAPE_VEC4_STRIDE * 4 * Float.BYTES;
    private static final int GLASS_PARAMS_BYTES = 64;
    private static final int KAWASE_PARAMS_BYTES = 16;
    private static final int BLUR_LEVELS = 5;
    private static final int KAWASE_PASS_COUNT = (BLUR_LEVELS - 1) * 2;
    private static final long START_NANOS = System.nanoTime();

    private static final Identifier SCREENQUAD_VS =
            Identifier.fromNamespaceAndPath("tidal", "glass/screenquad");
    private static final Identifier DOWNSAMPLE_FS =
            Identifier.fromNamespaceAndPath("tidal", "glass/downsample");
    private static final Identifier KAWASE_DOWN_FS =
            Identifier.fromNamespaceAndPath("tidal", "glass/kawase_down");
    private static final Identifier KAWASE_UP_FS =
            Identifier.fromNamespaceAndPath("tidal", "glass/kawase_up");
    private static final Identifier COMPOSITE_FS =
            Identifier.fromNamespaceAndPath("tidal", "glass/composite");

    private static final String SCREENQUAD_VSH = """
            #version 330
            out vec2 texCoord;
            void main() {
                vec2 uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                vec4 pos = vec4(uv * vec2(2, 2) + vec2(-1, -1), 0, 1);
                gl_Position = pos;
                texCoord = uv;
            }
            """;

    private static final ShaderSource SHADER_SOURCE = new ShaderSource() {
        @Override
        public String getShader(Identifier id, ShaderType type) {
            if (type == ShaderType.VERTEX && id.equals(SCREENQUAD_VS)) {
                return SCREENQUAD_VSH;
            }
            String file = switch (id.getPath()) {
                case "glass/downsample" -> "glass_downsample.fsh";
                case "glass/kawase_down" -> "glass_kawase_down.fsh";
                case "glass/kawase_up" -> "glass_kawase_up.fsh";
                case "glass/composite" -> "glass_composite.fsh";
                default -> null;
            };
            if (file == null) return null;
            String path = "/assets/tidal/shaders/" + file;
            try (InputStream in = GlassRenderer.class.getResourceAsStream(path)) {
                if (in == null) return null;
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (Exception e) {
                LOGGER.warn("Failed to read glass shader {}", path, e);
                return null;
            }
        }

        @Override
        public ShaderSource.CachedIncludeSource getInclude(Identifier id) {
            return null;
        }

        @Override
        public void close() {}
    };

    private static final BindGroupLayout DOWNSAMPLE_LAYOUT = BindGroupLayout.builder()
            .withUniform("uSource", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout KAWASE_LAYOUT = BindGroupLayout.builder()
            .withUniform("uSource", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("KawaseParams", UniformType.UNIFORM_BUFFER)
            .build();
    private static final BindGroupLayout COMPOSITE_LAYOUT = BindGroupLayout.builder()
            .withUniform("uBackdrop", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("uBackdropRaw", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("GlassParams", UniformType.UNIFORM_BUFFER)
            .withUniform("ShapeData", UniformType.UNIFORM_BUFFER)
            .build();

    private static final Shape[] SHAPES = new Shape[MAX_SHAPES];
    private static final ByteBuffer SHAPE_BYTES =
            BufferUtils.createByteBuffer(SHAPE_BUFFER_BYTES).order(ByteOrder.nativeOrder());
    private static final FloatBuffer SHAPE_DATA = SHAPE_BYTES.asFloatBuffer();
    private static final ByteBuffer GLASS_PARAMS_BUF =
            BufferUtils.createByteBuffer(GLASS_PARAMS_BYTES).order(ByteOrder.nativeOrder());
    private static final ByteBuffer KAWASE_PARAMS_BUF =
            BufferUtils.createByteBuffer(KAWASE_PARAMS_BYTES).order(ByteOrder.nativeOrder());

    private static final GpuTexture[] blurTextures = new GpuTexture[BLUR_LEVELS];
    private static final GpuTextureView[] blurViews = new GpuTextureView[BLUR_LEVELS];
    private static final GpuBuffer[] kawaseUbos = new GpuBuffer[KAWASE_PASS_COUNT];
    private static GpuTexture rawBackdropTexture;
    private static GpuTextureView rawBackdropView;
    private static GpuBuffer glassParamsUbo;
    private static GpuBuffer shapeDataUbo;
    private static RenderPipeline downsamplePipeline;
    private static RenderPipeline kawaseDownPipeline;
    private static RenderPipeline kawaseUpPipeline;
    private static RenderPipeline compositePipeline;
    private static CompiledRenderPipeline downsampleCompiledPipeline;
    private static CompiledRenderPipeline kawaseDownCompiledPipeline;
    private static CompiledRenderPipeline kawaseUpCompiledPipeline;
    private static CompiledRenderPipeline compositeCompiledPipeline;
    private static RenderPassLayout offscreenPassLayout;
    private static RenderPassLayout compositePassLayout;
    private static GpuFormat mainTargetFormat;
    private static boolean pipelinesInitialized;
    private static boolean backendIsVulkan;
    private static String backendName = "unknown";

    private static int sourceWidth = -1;
    private static int sourceHeight = -1;
    private static int targetDivider = -1;
    private static int capturedDivider = -1;
    private static GpuTexture capturedMainTexture;
    private static boolean frameCaptured;
    private static boolean hudHadGlass;
    private static Object capturedScreen;
    private static boolean disabledForSession;
    private static String disableReason;
    private static int shapeCount;
    private static int glassSurfaceCount;
    private static long lastWorldBackdropCaptureNanos;

    static {
        for (int i = 0; i < MAX_SHAPES; i++) {
            SHAPES[i] = new Shape();
        }
    }

    private GlassRenderer() {}

    /** Clears the per-frame batch before a screen or HUD extracts its GUI state. */
    public static void beginFrame() {
        shapeCount = 0;
        glassSurfaceCount = 0;
    }

    /** Starts a new render before world extraction; the world hook fills this frame. */
    public static void beginCaptureFrame() {
        Object screen = Minecraft.getInstance().gui.screen();
        if (screen != capturedScreen) {
            frameCaptured = false;
            capturedMainTexture = null;
            capturedScreen = screen;
        }
        if (isTidalGlassScreen(screen)) {
            frameCaptured = false;
            capturedMainTexture = null;
        } else if (Minecraft.getInstance().level != null) {
            long now = System.nanoTime();
            long interval = 1_000_000_000L
                    / Math.max(1, TidalGlassConfig.settings().refreshHz());
            if (now - lastWorldBackdropCaptureNanos >= interval) {
                frameCaptured = false;
                capturedMainTexture = null;
            }
        } else if (screen == null) {
            frameCaptured = false;
            capturedMainTexture = null;
        }
    }

    /** Submit a crisp rounded control outline/fill in painter's order. */
    public static boolean outline(float x, float y, float width, float height, float radius,
                                  int borderColor, int fillColor) {
        return outline(x, y, width, height, radius, borderColor, fillColor, 1.0f);
    }

    /** Submit a crisp rounded control outline/fill with independent fade amount. */
    public static boolean outline(float x, float y, float width, float height, float radius,
                                  int borderColor, int fillColor, float fade) {
        if (disabledForSession || width <= 0.0f || height <= 0.0f) return false;
        float borderAlpha = ((borderColor >>> 24) & 255) / 255.0f;
        float fillAlpha = ((fillColor >>> 24) & 255) / 255.0f;
        float boundedFade = Math.max(0.0f, Math.min(1.0f, fade));
        if ((borderAlpha <= 0.001f && fillAlpha <= 0.001f) || boundedFade <= 0.001f) {
            return true;
        }
        for (int i = shapeCount - 1; i >= 0; i--) {
            Shape shape = SHAPES[i];
            if (shape.isOutline && shape.matches(x, y, width, height, radius)) {
                shape.setOutline(x, y, width, height, radius, borderColor, fillColor,
                        borderAlpha, fillAlpha, boundedFade);
                return true;
            }
        }
        if (shapeCount >= MAX_SHAPES) return false;
        SHAPES[shapeCount++].setOutline(x, y, width, height, radius,
                borderColor, fillColor, borderAlpha, fillAlpha, boundedFade);
        return true;
    }

    /** Submits a screen-space rounded rectangle through the shared SDF batch. */
    public static boolean roundedShape(float x, float y, float width, float height, float radius,
                                       int borderColor, int fillColor) {
        return outline(x, y, width, height, radius, borderColor, fillColor, 1.0f);
    }

    /** Returns true when the native renderer owns this asset's surface fill. */
    public static boolean surfaceForAsset(String path, int x, int y, int width,
                                          int height, int tint) {
        TidalTheme.Surface style = TidalTheme.Surface.forAsset(path);
        return style != null && surface(x, y, width, height, style,
                ((tint >>> 24) & 255) / 255.0f);
    }

    /** Submit a native glass panel for legacy panel helpers and custom screens. */
    public static boolean surface(int x, int y, int width, int height, int radius,
                                  int tint, int fillColor) {
        return surface(x, y, width, height, radius, TidalTheme.Surface.PANEL,
                ((fillColor >>> 24) & 255) / 255.0f,
                ((fillColor >>> 24) & 255) / 255.0f, false);
    }

    /** Submit one shared Liquid Glass material token. */
    public static boolean surface(float x, float y, float width, float height,
                                  TidalTheme.Surface style, float alpha) {
        return surface(x, y, width, height, style.radius, style, alpha, alpha, false);
    }

    /** Submits a material and rim border with independent fade amounts. */
    public static boolean surface(float x, float y, float width, float height,
                                  TidalTheme.Surface style, float alpha,
                                  float borderOpacity) {
        return surface(x, y, width, height, style.radius, style, alpha, borderOpacity, false);
    }

    /**
     * Submits a Liquid Glass surface. When {@code blendOverlay} is true (hover/pressed
     * state layers), an existing matching surface is smoothly interpolated instead of
     * replaced so buttons never fade out or flicker during interaction.
     */
    public static boolean surface(float x, float y, float width, float height,
                                  TidalTheme.Surface style, float alpha,
                                  float borderOpacity, boolean blendOverlay) {
        return surface(x, y, width, height, style.radius, style, alpha,
                borderOpacity, blendOverlay);
    }

    /** Submits a Liquid Glass surface with an explicit corner radius. */
    public static boolean surface(float x, float y, float width, float height,
                                  float radius, TidalTheme.Surface style, float alpha,
                                  float borderOpacity, boolean blendOverlay) {
        if (disabledForSession || width <= 0.0f || height <= 0.0f) return false;
        radius = Math.min(radius, TidalGlassConfig.settings().maxRadius());
        float boundedAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        float boundedBorder = Math.max(0.0f, Math.min(1.0f, borderOpacity));
        if (boundedAlpha <= 0.002f) return true;

        int existingIndex = -1;
        for (int i = shapeCount - 1; i >= 0; i--) {
            Shape shape = SHAPES[i];
            if (!shape.isOutline && !shape.isSector && shape.matches(x, y, width, height, radius)) {
                existingIndex = i;
                break;
            }
        }
        if (existingIndex >= 0) {
            Shape existing = SHAPES[existingIndex];
            if (blendOverlay) {
                existing.blendToward(style, boundedAlpha, boundedBorder);
                return true;
            }
            existing.setGlass(x, y, width, height, radius,
                    style.tintColor, style.tintAlpha, style.blur,
                    style.topHighlight, style.borderAlpha * boundedBorder,
                    boundedAlpha, style.refraction, style.elevation);
            return true;
        }
        if (shapeCount >= MAX_SHAPES) return false;
        SHAPES[shapeCount++].setGlass(x, y, width, height, radius,
                style.tintColor, style.tintAlpha, style.blur,
                style.topHighlight, style.borderAlpha * boundedBorder,
                boundedAlpha, style.refraction, style.elevation);
        glassSurfaceCount++;
        return true;
    }

    /** Submits an anti-aliased Liquid Glass ring sector (for radial wheels). */
    public static boolean radialSector(float centerX, float centerY,
                                       float innerRadius, float outerRadius,
                                       float centerAngleDegrees, float halfAngleDegrees,
                                       int tintColor, float tintAlpha, float hoverGlow,
                                       float borderAlpha, float fade,
                                       float refraction, float elevation) {
        if (disabledForSession || outerRadius <= innerRadius || outerRadius <= 0.0f) return false;
        float boundedFade = Math.max(0.0f, Math.min(1.0f, fade));
        if (boundedFade <= 0.002f) return true;
        if (shapeCount >= MAX_SHAPES) return false;
        SHAPES[shapeCount++].setSector(centerX, centerY, innerRadius, outerRadius,
                (float) Math.toRadians(centerAngleDegrees),
                (float) Math.toRadians(halfAngleDegrees),
                tintColor, tintAlpha, hoverGlow, borderAlpha, boundedFade,
                refraction, elevation);
        glassSurfaceCount++;
        return true;
    }

    /** Called after the world and before HUD/chat extraction. */
    public static void captureBackdrop(Minecraft client) {
        boolean shouldCapture = isTidalGlassScreen(client)
                || (client.gui.screen() == null && hudHadGlass);
        if (!shouldCapture || disabledForSession) return;
        captureBackdropInternal(client);
    }

    private static void captureBackdropInternal(Minecraft client) {
        if (disabledForSession) return;
        try {
            RenderSystem.assertOnRenderThread();
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) return;
            RenderTarget main = client.gameRenderer.mainRenderTarget();
            if (main == null || main.getColorTexture() == null
                    || main.getColorTextureView() == null) {
                return;
            }
            GpuTexture mainColor = main.getColorTexture();
            GpuTextureView mainView = main.getColorTextureView();
            GpuFormat format = mainColor.getFormat();
            int width = main.width;
            int height = main.height;
            if (width <= 0 || height <= 0) return;
            int divider = Math.max(1, Math.round(
                    1.0f / TidalGlassConfig.settings().downsample()));

            if (!ensurePipelines(device, format)) return;
            if (frameCaptured && width == sourceWidth && height == sourceHeight
                    && divider == capturedDivider && mainColor == capturedMainTexture) {
                return;
            }
            frameCaptured = false;
            ensureTargets(device, width, height, divider, format);
            ensureBuffers(device);

            CommandEncoder encoder = device.createCommandEncoder();
            GpuSampler linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

            // Copy full-resolution raw backdrop via Blaze3D (works natively on Vulkan & OpenGL).
            encoder.copyTextureToTexture(mainColor, rawBackdropTexture, 0, 0, 0, 0, 0, width, height);

            // Downsample into pyramid level 0.
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "Tidal Glass Downsample", offscreenPassLayout,
                    blurViews[0], Optional.empty())) {
                pass.setPipeline(downsampleCompiledPipeline);
                pass.setUniform("uSource", rawBackdropView, linearSampler);
                pass.draw(3, 1, 0, 0);
            }

            int uboSlot = 0;
            float offset = computeKawaseOffset(divider);
            int blurLevels = Math.max(2, Math.min(BLUR_LEVELS,
                    TidalGlassConfig.settings().passes() + 1));
            for (int level = 1; level < blurLevels; level++) {
                GpuTexture src = blurTextures[level - 1];
                GpuBuffer ubo = kawaseUbos[uboSlot++];
                writeKawaseParams(encoder, ubo, src.getWidth(0), src.getHeight(0), offset);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "Tidal Glass Kawase Down", offscreenPassLayout,
                        blurViews[level], Optional.empty())) {
                    pass.setPipeline(kawaseDownCompiledPipeline);
                    pass.setUniform("uSource", blurViews[level - 1], linearSampler);
                    pass.setUniform("KawaseParams", ubo);
                    pass.draw(3, 1, 0, 0);
                }
            }
            for (int level = blurLevels - 2; level >= 0; level--) {
                GpuTexture src = blurTextures[level + 1];
                GpuBuffer ubo = kawaseUbos[uboSlot++];
                writeKawaseParams(encoder, ubo, src.getWidth(0), src.getHeight(0), offset);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "Tidal Glass Kawase Up", offscreenPassLayout,
                        blurViews[level], Optional.empty())) {
                    pass.setPipeline(kawaseUpCompiledPipeline);
                    pass.setUniform("uSource", blurViews[level + 1], linearSampler);
                    pass.setUniform("KawaseParams", ubo);
                    pass.draw(3, 1, 0, 0);
                }
            }

            frameCaptured = true;
            if (client.level != null) lastWorldBackdropCaptureNanos = System.nanoTime();
            capturedMainTexture = mainColor;
            capturedDivider = divider;
        } catch (Throwable error) {
            disable("glass backdrop capture failed (" + backendName + ")", error);
        }
    }

    /** Called at the head of GuiRenderer.draw, after the world and before GUI quads. */
    public static void renderSurfaces(Minecraft client) {
        boolean inGameHud = client.gui.screen() == null;
        if (inGameHud) {
            hudHadGlass = glassSurfaceCount > 0;
        }
        if (disabledForSession) return;
        if (shapeCount == 0) return;

        boolean needBackdrop = glassSurfaceCount > 0;
        if (needBackdrop && !frameCaptured) {
            captureBackdropInternal(client);
        }
        if (glassSurfaceCount > 0 && !frameCaptured && shapeCount == glassSurfaceCount) {
            return;
        }

        try {
            RenderSystem.assertOnRenderThread();
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device == null) return;
            RenderTarget main = client.gameRenderer.mainRenderTarget();
            if (main == null || main.getColorTexture() == null
                    || main.getColorTextureView() == null) {
                return;
            }
            GpuFormat format = main.getColorTexture().getFormat();
            if (!ensurePipelines(device, format)) return;
            ensureBuffers(device);

            int guiWidth = client.getWindow().getGuiScaledWidth();
            int guiHeight = client.getWindow().getGuiScaledHeight();
            if (guiWidth <= 0 || guiHeight <= 0) return;

            float scaleX = main.width / (float) guiWidth;
            float scaleY = main.height / (float) guiHeight;
            float minScale = Math.min(scaleX, scaleY);
            int uploadCount = 0;
            for (int i = 0; i < shapeCount; i++) {
                Shape shape = SHAPES[i];
                if (!shape.isOutline && !frameCaptured) continue;
                float left = shape.x * scaleX;
                float top = shape.y * scaleY;
                float right = (shape.x + shape.width) * scaleX;
                float bottomEdge = (shape.y + shape.height) * scaleY;
                // Match Vulkan top-down viewport or OpenGL bottom-up viewport.
                float rectY = backendIsVulkan ? top : (main.height - bottomEdge);
                float width = Math.max(1.0f, right - left);
                float height = Math.max(1.0f, bottomEdge - top);
                float radius = shape.radius * minScale;
                if (shape.isSector) {
                    float cx = shape.x * scaleX;
                    float cy = backendIsVulkan ? (shape.y * scaleY) : (main.height - shape.y * scaleY);
                    putShapeVec4(uploadCount, 0, cx, cy, shape.width * minScale, shape.height * minScale);
                    putShapeVec4(uploadCount, 1, shape.radius, shape.blurStrength,
                            shape.topHighlight, shape.borderAlpha);
                    putShapeVec4(uploadCount, 2,
                            ((shape.baseColor >>> 16) & 255) / 255.0f,
                            ((shape.baseColor >>> 8) & 255) / 255.0f,
                            (shape.baseColor & 255) / 255.0f,
                            shape.opacity);
                    putShapeVec4(uploadCount, 3, 2.0f, shape.fade,
                            TidalConfig.betterGlassEnabled
                                    ? Math.max(0.65f, shape.refraction) : shape.refraction,
                            shape.elevation);
                } else if (!shape.isOutline) {
                    putShapeVec4(uploadCount, 0, left, rectY, width, height);
                    putShapeVec4(uploadCount, 1, radius, shape.opacity,
                            shape.blurStrength, shape.topHighlight);
                    putShapeVec4(uploadCount, 2,
                            ((shape.baseColor >>> 16) & 255) / 255.0f,
                            ((shape.baseColor >>> 8) & 255) / 255.0f,
                            (shape.baseColor & 255) / 255.0f,
                            shape.borderAlpha);
                    putShapeVec4(uploadCount, 3, 0.0f, shape.fade,
                            TidalConfig.betterGlassEnabled
                                    ? Math.max(0.65f, shape.refraction) : shape.refraction,
                            shape.elevation);
                } else {
                    float strokeWidth = Math.max(0.75f, minScale);
                    putShapeVec4(uploadCount, 0, left, rectY, width, height);
                    putShapeVec4(uploadCount, 1, radius, strokeWidth,
                            shape.borderAlpha, shape.fillAlpha);
                    putShapeVec4(uploadCount, 2,
                            ((shape.borderColor >>> 16) & 255) / 255.0f,
                            ((shape.borderColor >>> 8) & 255) / 255.0f,
                            (shape.borderColor & 255) / 255.0f,
                            ((shape.fillColor >>> 16) & 255) / 255.0f);
                    putShapeVec4(uploadCount, 3, 1.0f,
                            ((shape.fillColor >>> 8) & 255) / 255.0f,
                            (shape.fillColor & 255) / 255.0f,
                            shape.fade);
                }
                uploadCount++;
            }
            if (uploadCount == 0) return;

            int screenWidth = Math.max(1, client.getWindow().getGuiScaledWidth());
            int screenHeight = Math.max(1, client.getWindow().getGuiScaledHeight());
            float cursorX = (float) (client.mouseHandler.getScaledXPos(client.getWindow())
                    * main.width / screenWidth);
            float mouseY = (float) (client.mouseHandler.getScaledYPos(client.getWindow())
                    * main.height / screenHeight);
            float cursorY = backendIsVulkan ? mouseY : (main.height - mouseY);
            float time = TidalConfig.uiAnimations
                    ? (System.nanoTime() - START_NANOS) / 1_000_000_000.0f : 0.0f;

            CommandEncoder encoder = device.createCommandEncoder();
            SHAPE_BYTES.position(0);
            SHAPE_BYTES.limit(Math.max(16, uploadCount * SHAPE_VEC4_STRIDE * 4 * Float.BYTES));
            encoder.writeToBuffer(shapeDataUbo.slice(0, SHAPE_BYTES.limit()), SHAPE_BYTES);

            GLASS_PARAMS_BUF.clear();
            GLASS_PARAMS_BUF.putFloat(main.width);
            GLASS_PARAMS_BUF.putFloat(main.height);
            GLASS_PARAMS_BUF.putFloat(cursorX);
            GLASS_PARAMS_BUF.putFloat(cursorY);
            GLASS_PARAMS_BUF.putFloat(time);
            GLASS_PARAMS_BUF.putFloat(TidalTheme.light ? 1.0f : 0.0f);
            GLASS_PARAMS_BUF.putFloat(backendIsVulkan ? 1.0f : 0.0f);
            GLASS_PARAMS_BUF.putInt(uploadCount);
            boolean qualityMode = TidalConfig.betterGlassEnabled;
            GLASS_PARAMS_BUF.putFloat(qualityMode
                    ? Math.max(0.65f, TidalGlassConfig.settings().bend())
                    : TidalGlassConfig.settings().bend());
            GLASS_PARAMS_BUF.putFloat(qualityMode
                    ? Math.max(0.16f, TidalGlassConfig.settings().dispersion())
                    : TidalGlassConfig.settings().dispersion());
            GLASS_PARAMS_BUF.putFloat(TidalGlassConfig.settings().brightness());
            GLASS_PARAMS_BUF.putFloat(TidalGlassConfig.settings().contrast());
            GLASS_PARAMS_BUF.putFloat(TidalGlassConfig.settings().saturation());
            GLASS_PARAMS_BUF.putInt(0);
            GLASS_PARAMS_BUF.putInt(0);
            GLASS_PARAMS_BUF.flip();
            encoder.writeToBuffer(glassParamsUbo.slice(), GLASS_PARAMS_BUF);

            GpuTextureView safeBackdrop = frameCaptured && blurViews[0] != null
                    ? blurViews[0] : main.getColorTextureView();
            GpuTextureView safeRaw = frameCaptured && rawBackdropView != null
                    ? rawBackdropView : safeBackdrop;
            GpuSampler linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

            try (RenderPass pass = encoder.createRenderPass(
                    () -> "Tidal Glass Composite", compositePassLayout,
                    main.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(compositeCompiledPipeline);
                pass.setUniform("uBackdrop", safeBackdrop, linearSampler);
                pass.setUniform("uBackdropRaw", safeRaw, linearSampler);
                pass.setUniform("GlassParams", glassParamsUbo);
                pass.setUniform("ShapeData", shapeDataUbo);
                pass.draw(3, 1, 0, 0);
            }
        } catch (Throwable error) {
            disable("glass material composite failed (" + backendName + ")", error);
        }
    }

    public static String statusLine() {
        if (disabledForSession) return "Unavailable · " + disableReason;
        return frameCaptured
                ? "Native · " + backendName + " liquid glass"
                : "Native · warming up (" + backendName + ")";
    }

    public static boolean nativeMaterialsAvailable() {
        return !disabledForSession;
    }

    public static void close() {
        if (!RenderSystem.isOnRenderThread()) return;
        destroyTargets();
        closePipeline(downsampleCompiledPipeline);
        closePipeline(kawaseDownCompiledPipeline);
        closePipeline(kawaseUpCompiledPipeline);
        closePipeline(compositeCompiledPipeline);
        downsampleCompiledPipeline = null;
        kawaseDownCompiledPipeline = null;
        kawaseUpCompiledPipeline = null;
        compositeCompiledPipeline = null;
        if (glassParamsUbo != null) {
            glassParamsUbo.close();
            glassParamsUbo = null;
        }
        if (shapeDataUbo != null) {
            shapeDataUbo.close();
            shapeDataUbo = null;
        }
        for (int i = 0; i < KAWASE_PASS_COUNT; i++) {
            if (kawaseUbos[i] != null) {
                kawaseUbos[i].close();
                kawaseUbos[i] = null;
            }
        }
        pipelinesInitialized = false;
        mainTargetFormat = null;
        offscreenPassLayout = null;
        compositePassLayout = null;
    }

    private static boolean ensurePipelines(GpuDevice device, GpuFormat targetFormat) {
        if (pipelinesInitialized && targetFormat == mainTargetFormat) {
            return true;
        }
        backendName = device.getDeviceInfo().backendName();
        backendIsVulkan = backendName.toLowerCase(Locale.ROOT).contains("vulkan");

        ColorTargetState offscreenColor =
                new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL);
        ColorTargetState blendMainColor =
                new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.WRITE_ALL);

        if (!pipelinesInitialized) {
            offscreenPassLayout = RenderPassLayout.simple(
                    "Tidal Glass Offscreen", GpuFormat.RGBA8_UNORM, 1);
            downsamplePipeline = buildPipeline("pipeline/tidal_glass_downsample",
                    DOWNSAMPLE_FS, DOWNSAMPLE_LAYOUT, offscreenColor);
            kawaseDownPipeline = buildPipeline("pipeline/tidal_glass_kawase_down",
                    KAWASE_DOWN_FS, KAWASE_LAYOUT, offscreenColor);
            kawaseUpPipeline = buildPipeline("pipeline/tidal_glass_kawase_up",
                    KAWASE_UP_FS, KAWASE_LAYOUT, offscreenColor);
            downsampleCompiledPipeline = precompile(
                    downsamplePipeline, offscreenPassLayout, "glass_downsample");
            kawaseDownCompiledPipeline = precompile(
                    kawaseDownPipeline, offscreenPassLayout, "glass_kawase_down");
            kawaseUpCompiledPipeline = precompile(
                    kawaseUpPipeline, offscreenPassLayout, "glass_kawase_up");
            if (downsampleCompiledPipeline == null || kawaseDownCompiledPipeline == null
                    || kawaseUpCompiledPipeline == null) {
                return false;
            }
        }

        closePipeline(compositeCompiledPipeline);
        compositePassLayout = RenderPassLayout.simple(
                "Tidal Glass Composite", targetFormat, 1);
        compositePipeline = buildPipeline("pipeline/tidal_glass_composite",
                COMPOSITE_FS, COMPOSITE_LAYOUT, blendMainColor);
        compositeCompiledPipeline = precompile(
                compositePipeline, compositePassLayout, "glass_composite");
        if (compositeCompiledPipeline == null) {
            return false;
        }

        mainTargetFormat = targetFormat;
        pipelinesInitialized = true;
        LOGGER.info("Initialized Tidal Liquid Glass pipelines on {} backend (flipY={})",
                backendName, backendIsVulkan);
        return true;
    }

    private static RenderPipeline buildPipeline(String location, Identifier fragShader,
                                                BindGroupLayout layout, ColorTargetState colorTarget) {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("tidal", location))
                .withVertexShader(SCREENQUAD_VS)
                .withFragmentShader(fragShader)
                .withBindGroupLayout(layout)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withCull(false)
                .withDepthStencilState(Optional.empty())
                .withColorTargetState(colorTarget)
                .build();
    }

    private static CompiledRenderPipeline precompile(
            RenderPipeline pipeline, RenderPassLayout layout, String label) {
        try {
            CompiledRenderPipeline.Pending pending = RenderSystem.getPipelineBuilder()
                    .compilePipeline(pipeline, layout.subpass(0), SHADER_SOURCE, Runnable::run)
                    .join();
            if (pending == CompiledRenderPipeline.Pending.NULL) {
                disable("shader pipeline invalid for " + label + " on " + backendName, null);
                return null;
            }
            CompiledRenderPipeline compiled = pending.finishCompile();
            if (compiled == null) {
                disable("shader pipeline invalid for " + label + " on " + backendName, null);
                return null;
            }
            return compiled;
        } catch (java.util.concurrent.CompletionException error) {
            Throwable cause = error.getCause() == null ? error : error.getCause();
            disable("shader pipeline compilation failed for " + label + " on " + backendName,
                    cause);
            return null;
        }
    }

    private static void closePipeline(CompiledRenderPipeline pipeline) {
        if (pipeline != null && !pipeline.isClosed()) {
            pipeline.close();
        }
    }

    private static void ensureBuffers(GpuDevice device) {
        int usage = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;
        if (glassParamsUbo == null) {
            glassParamsUbo = device.createBuffer(() -> "Tidal Glass Params", usage, GLASS_PARAMS_BYTES);
        }
        if (shapeDataUbo == null) {
            shapeDataUbo = device.createBuffer(() -> "Tidal Glass Shapes", usage, SHAPE_BUFFER_BYTES);
        }
        for (int i = 0; i < KAWASE_PASS_COUNT; i++) {
            if (kawaseUbos[i] == null) {
                int slot = i;
                kawaseUbos[i] = device.createBuffer(() -> "Tidal Glass Kawase " + slot, usage, KAWASE_PARAMS_BYTES);
            }
        }
    }

    private static void destroyTargets() {
        for (int i = 0; i < BLUR_LEVELS; i++) {
            if (blurViews[i] != null) {
                blurViews[i].close();
                blurViews[i] = null;
            }
            if (blurTextures[i] != null) {
                blurTextures[i].close();
                blurTextures[i] = null;
            }
        }
        if (rawBackdropView != null) {
            rawBackdropView.close();
            rawBackdropView = null;
        }
        if (rawBackdropTexture != null) {
            rawBackdropTexture.close();
            rawBackdropTexture = null;
        }
        capturedMainTexture = null;
        capturedDivider = -1;
        sourceWidth = sourceHeight = targetDivider = -1;
        frameCaptured = false;
    }

    private static void ensureTargets(GpuDevice device, int width, int height,
                                      int divider, GpuFormat mainFormat) {
        int scaledWidth = Math.max(1, (width + divider - 1) / divider);
        int scaledHeight = Math.max(1, (height + divider - 1) / divider);
        if (blurTextures[0] == null || rawBackdropTexture == null
                || rawBackdropTexture.getFormat() != mainFormat
                || width != sourceWidth || height != sourceHeight
                || divider != targetDivider) {
            destroyTargets();
            int offscreenUsage = GpuTexture.USAGE_TEXTURE_BINDING
                    | GpuTexture.USAGE_RENDER_ATTACHMENT;
            int levelWidth = scaledWidth;
            int levelHeight = scaledHeight;
            for (int level = 0; level < BLUR_LEVELS; level++) {
                int lvl = level;
                GpuTexture tex = device.createTexture(() -> "Tidal Glass Kawase " + lvl,
                        offscreenUsage, GpuFormat.RGBA8_UNORM, levelWidth, levelHeight, 1, 1);
                blurTextures[level] = tex;
                blurViews[level] = device.createTextureView(tex);
                levelWidth = Math.max(1, (levelWidth + 1) / 2);
                levelHeight = Math.max(1, (levelHeight + 1) / 2);
            }
            // Keep raw backdrop full-res and matching mainFormat for Blaze3D copyTextureToTexture.
            int rawUsage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
            rawBackdropTexture = device.createTexture(() -> "Tidal Glass Raw Backdrop",
                    rawUsage, mainFormat, width, height, 1, 1);
            rawBackdropView = device.createTextureView(rawBackdropTexture);
            sourceWidth = width;
            sourceHeight = height;
            targetDivider = divider;
        }
    }

    private static float computeKawaseOffset(int divider) {
        float screenScale = Math.max(1.0f, mainFramebufferScaleY());
        float qualityBoost = divider == 1 ? 0.85f : 0.72f;
        return Math.max(0.50f, Math.min(1.60f,
                (TidalGlassConfig.settings().frostPx() / 10.0f)
                        * screenScale * qualityBoost));
    }

    private static void writeKawaseParams(CommandEncoder encoder, GpuBuffer ubo,
                                          int srcWidth, int srcHeight, float offset) {
        KAWASE_PARAMS_BUF.clear();
        KAWASE_PARAMS_BUF.putFloat(1.0f / Math.max(1, srcWidth));
        KAWASE_PARAMS_BUF.putFloat(1.0f / Math.max(1, srcHeight));
        KAWASE_PARAMS_BUF.putFloat(offset);
        KAWASE_PARAMS_BUF.putFloat(0.0f);
        KAWASE_PARAMS_BUF.flip();
        encoder.writeToBuffer(ubo.slice(), KAWASE_PARAMS_BUF);
    }

    private static void putShapeVec4(int row, int col, float x, float y, float z, float w) {
        int index = (row * SHAPE_VEC4_STRIDE + col) * 4;
        SHAPE_DATA.put(index, x);
        SHAPE_DATA.put(index + 1, y);
        SHAPE_DATA.put(index + 2, z);
        SHAPE_DATA.put(index + 3, w);
    }

    private static float mainFramebufferScaleY() {
        Minecraft client = Minecraft.getInstance();
        return client.getWindow().getHeight() / 1080.0f;
    }

    public static boolean isTidalGlassScreen(Object screen) {
        return screen != null && screen.getClass().getName().startsWith("cc.tidal.tidal.");
    }

    private static boolean isTidalGlassScreen(Minecraft client) {
        return isTidalGlassScreen(client.gui.screen());
    }

    private static void disable(String reason, Throwable error) {
        disabledForSession = true;
        disableReason = reason;
        if (error == null) {
            LOGGER.warn("Tidal glass renderer disabled: {}", reason);
        } else {
            LOGGER.warn("Tidal glass renderer disabled: {}", reason, error);
        }
    }

    private static int lerpColor(int a, int b, float t) {
        int ar = (a >>> 16) & 255;
        int ag = (a >>> 8) & 255;
        int ab = a & 255;
        int br = (b >>> 16) & 255;
        int bg = (b >>> 8) & 255;
        int bb = b & 255;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static final class Shape {
        boolean isOutline;
        boolean isSector;
        float x;
        float y;
        float width;
        float height;
        float radius;
        int baseColor;
        float opacity;
        float blurStrength;
        float topHighlight;
        float refraction;
        float elevation;
        int borderColor;
        int fillColor;
        float fillAlpha;
        float borderAlpha;
        float fade;

        boolean matches(float ox, float oy, float ow, float oh, float or) {
            return Math.abs(x - ox) < 0.75f && Math.abs(y - oy) < 0.75f
                    && Math.abs(width - ow) < 0.75f && Math.abs(height - oh) < 0.75f
                    && Math.abs(radius - or) < 0.75f;
        }

        void setGlass(float x, float y, float width, float height, float radius, int baseColor,
                      float opacity, float blurStrength, float topHighlight,
                      float borderAlpha, float fade, float refraction, float elevation) {
            this.isOutline = false;
            this.isSector = false;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.radius = radius;
            this.baseColor = baseColor;
            this.opacity = opacity;
            this.blurStrength = blurStrength;
            this.topHighlight = topHighlight;
            this.borderAlpha = borderAlpha;
            this.fade = fade;
            this.refraction = refraction;
            this.elevation = elevation;
        }

        void blendToward(TidalTheme.Surface target, float blendAmount, float borderOpacity) {
            float t = Math.max(0.0f, Math.min(1.0f, blendAmount));
            this.baseColor = lerpColor(this.baseColor, target.tintColor, t);
            this.opacity += (target.tintAlpha - this.opacity) * t;
            this.blurStrength += (target.blur - this.blurStrength) * t;
            this.topHighlight += (target.topHighlight - this.topHighlight) * t;
            float targetBorder = target.borderAlpha * borderOpacity;
            this.borderAlpha += (targetBorder - this.borderAlpha) * t;
            this.refraction += (target.refraction - this.refraction) * t;
            this.elevation += (target.elevation - this.elevation) * t;
        }

        void setOutline(float x, float y, float width, float height, float radius,
                        int borderColor, int fillColor, float borderAlpha,
                        float fillAlpha, float fade) {
            this.isOutline = true;
            this.isSector = false;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.radius = radius;
            this.borderColor = borderColor;
            this.fillColor = fillColor;
            this.borderAlpha = borderAlpha;
            this.fillAlpha = fillAlpha;
            this.fade = fade;
        }

        void setSector(float centerX, float centerY, float innerRadius, float outerRadius,
                       float centerAngleRad, float halfAngleRad, int tintColor,
                       float tintAlpha, float hoverGlow, float borderAlpha,
                       float fade, float refraction, float elevation) {
            this.isOutline = false;
            this.isSector = true;
            this.x = centerX;
            this.y = centerY;
            this.width = innerRadius;
            this.height = outerRadius;
            this.radius = centerAngleRad;
            this.blurStrength = halfAngleRad;
            this.topHighlight = hoverGlow;
            this.baseColor = tintColor;
            this.opacity = tintAlpha;
            this.borderAlpha = borderAlpha;
            this.fade = fade;
            this.refraction = refraction;
            this.elevation = elevation;
        }
    }
}
