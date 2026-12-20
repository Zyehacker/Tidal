/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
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
    private static final float BLUR_RADIUS_1080P = TidalTheme.Glass.BLUR_RADIUS;
    private static final int SHAPE_VEC4_STRIDE = 4;
    private static final int SHAPE_BUFFER_BYTES = MAX_SHAPES * SHAPE_VEC4_STRIDE * 4 * Float.BYTES;
    private static final int GLASS_PARAMS_BYTES = 48;
    private static final int KAWASE_PARAMS_BYTES = 16;
    private static final int WALLPAPER_PARAMS_BYTES = 16;
    private static final int QUALITY_OFF = 0;
    private static final int QUALITY_HIGH = 2;
    private static final int BLUR_LEVELS = 5;
    private static final int KAWASE_PASS_COUNT = (BLUR_LEVELS - 1) * 2;
    private static final long START_NANOS = System.nanoTime();

    private static final Identifier SCREENQUAD_VS =
            Identifier.fromNamespaceAndPath("tidal", "glass/screenquad");
    private static final Identifier WALLPAPER_FS =
            Identifier.fromNamespaceAndPath("tidal", "glass/wallpaper");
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

    private static final ShaderSource SHADER_SOURCE = (id, type) -> {
        if (type == ShaderType.VERTEX && id.equals(SCREENQUAD_VS)) {
            return SCREENQUAD_VSH;
        }
        String file = switch (id.getPath()) {
            case "glass/wallpaper" -> "glass_wallpaper.fsh";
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
    };

    private static final BindGroupLayout WALLPAPER_LAYOUT = BindGroupLayout.builder()
            .withSampler("uWallpaper")
            .withUniform("WallpaperParams", UniformType.UNIFORM_BUFFER)
            .build();
    private static final BindGroupLayout DOWNSAMPLE_LAYOUT = BindGroupLayout.builder()
            .withSampler("uSource")
            .build();
    private static final BindGroupLayout KAWASE_LAYOUT = BindGroupLayout.builder()
            .withSampler("uSource")
            .withUniform("KawaseParams", UniformType.UNIFORM_BUFFER)
            .build();
    private static final BindGroupLayout COMPOSITE_LAYOUT = BindGroupLayout.builder()
            .withSampler("uBackdrop")
            .withSampler("uBackdropRaw")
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
    private static final ByteBuffer WALLPAPER_PARAMS_BUF =
            BufferUtils.createByteBuffer(WALLPAPER_PARAMS_BYTES).order(ByteOrder.nativeOrder());

    private static final GpuTexture[] blurTextures = new GpuTexture[BLUR_LEVELS];
    private static final GpuTextureView[] blurViews = new GpuTextureView[BLUR_LEVELS];
    private static final GpuBuffer[] kawaseUbos = new GpuBuffer[KAWASE_PASS_COUNT];
    private static GpuTexture rawBackdropTexture;
    private static GpuTextureView rawBackdropView;
    private static GpuTexture wallpaperTexture;
    private static GpuTextureView wallpaperView;
    private static GpuBuffer glassParamsUbo;
    private static GpuBuffer shapeDataUbo;
    private static GpuBuffer wallpaperParamsUbo;
    private static RenderPipeline wallpaperPipeline;
    private static RenderPipeline downsamplePipeline;
    private static RenderPipeline kawaseDownPipeline;
    private static RenderPipeline kawaseUpPipeline;
    private static RenderPipeline compositePipeline;
    private static GpuFormat mainTargetFormat;
    private static boolean pipelinesInitialized;
    private static boolean backendIsVulkan;
    private static String backendName = "unknown";

    private static int sourceWidth = -1;
    private static int sourceHeight = -1;
    private static int targetDivider = -1;
    private static int capturedDivider = -1;
    private static GpuTexture capturedMainTexture;
    private static boolean capturedWallpaper;
    private static boolean frameCaptured;
    private static boolean hudHadGlass;
    private static float backdropDimAlpha;
    private static Object capturedScreen;
    private static boolean disabledForSession;
    private static String disableReason;
    private static int shapeCount;
    private static int glassSurfaceCount;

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
        backdropDimAlpha = 0.0f;
    }

    /** Starts a new render before world extraction; the world hook fills this frame. */
    public static void beginCaptureFrame() {
        Object screen = Minecraft.getInstance().gui.screen();
        frameCaptured = false;
        capturedMainTexture = null;
        capturedWallpaper = false;
        if (screen != capturedScreen) {
            capturedScreen = screen;
        }
    }

    /**
     * Records a calm full-screen backdrop scrim to be drawn behind glass surfaces
     * in the composite pass rather than as a post-glass quad that would dim the glass.
     */
    public static boolean requestBackdropDim(float alpha) {
        if (!nativeMaterialsAvailable()) return false;
        float bounded = Math.max(0.0f, Math.min(1.0f, alpha));
        if (bounded > backdropDimAlpha) {
            backdropDimAlpha = bounded;
        }
        return true;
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
        if (disabledForSession || TidalConfig.glassQuality <= QUALITY_OFF
                || width <= 0.0f || height <= 0.0f) return false;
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
        if (disabledForSession || TidalConfig.glassQuality <= QUALITY_OFF
                || outerRadius <= innerRadius || outerRadius <= 0.0f) return false;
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
        if (!shouldCapture || disabledForSession
                || TidalConfig.glassQuality <= QUALITY_OFF) return;
        captureBackdropInternal(client);
    }

    private static void captureBackdropInternal(Minecraft client) {
        if (disabledForSession || TidalConfig.glassQuality <= QUALITY_OFF) return;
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
            int divider = TidalConfig.glassQuality >= QUALITY_HIGH ? 1 : 2;
            Object screen = client.gui.screen();
            boolean useWallpaper = isMainWallpaperScreen(client, screen);

            if (!ensurePipelines(device, format)) return;
            if (frameCaptured && width == sourceWidth && height == sourceHeight
                    && divider == capturedDivider && mainColor == capturedMainTexture
                    && useWallpaper == capturedWallpaper) {
                return;
            }
            frameCaptured = false;
            ensureTargets(device, width, height, divider, format);
            ensureBuffers(device);

            CommandEncoder encoder = device.createCommandEncoder();
            GpuSampler linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

            if (useWallpaper) {
                ensureWallpaperTexture(device, encoder);
                WALLPAPER_PARAMS_BUF.clear();
                WALLPAPER_PARAMS_BUF.putFloat(width / (float) height);
                WALLPAPER_PARAMS_BUF.putFloat(backendIsVulkan ? 1.0f : 0.0f);
                WALLPAPER_PARAMS_BUF.putFloat(0.0f);
                WALLPAPER_PARAMS_BUF.putFloat(0.0f);
                WALLPAPER_PARAMS_BUF.flip();
                encoder.writeToBuffer(wallpaperParamsUbo.slice(), WALLPAPER_PARAMS_BUF);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "Tidal Glass Wallpaper", mainView, Optional.empty())) {
                    pass.setPipeline(wallpaperPipeline);
                    pass.bindTexture("uWallpaper", wallpaperView, linearSampler);
                    pass.setUniform("WallpaperParams", wallpaperParamsUbo);
                    pass.draw(3, 1, 0, 0);
                }
            }

            // Copy full-resolution raw backdrop via Blaze3D (works natively on Vulkan & OpenGL).
            encoder.copyTextureToTexture(mainColor, rawBackdropTexture, 0, 0, 0, 0, 0, width, height);

            // Downsample into pyramid level 0.
            try (RenderPass pass = encoder.createRenderPass(
                    () -> "Tidal Glass Downsample", blurViews[0], Optional.empty())) {
                pass.setPipeline(downsamplePipeline);
                pass.bindTexture("uSource", rawBackdropView, linearSampler);
                pass.draw(3, 1, 0, 0);
            }

            int uboSlot = 0;
            float offset = computeKawaseOffset(divider);
            for (int level = 1; level < BLUR_LEVELS; level++) {
                GpuTexture src = blurTextures[level - 1];
                GpuBuffer ubo = kawaseUbos[uboSlot++];
                writeKawaseParams(encoder, ubo, src.getWidth(0), src.getHeight(0), offset);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "Tidal Glass Kawase Down", blurViews[level], Optional.empty())) {
                    pass.setPipeline(kawaseDownPipeline);
                    pass.bindTexture("uSource", blurViews[level - 1], linearSampler);
                    pass.setUniform("KawaseParams", ubo);
                    pass.draw(3, 1, 0, 0);
                }
            }
            for (int level = BLUR_LEVELS - 2; level >= 0; level--) {
                GpuTexture src = blurTextures[level + 1];
                GpuBuffer ubo = kawaseUbos[uboSlot++];
                writeKawaseParams(encoder, ubo, src.getWidth(0), src.getHeight(0), offset);
                try (RenderPass pass = encoder.createRenderPass(
                        () -> "Tidal Glass Kawase Up", blurViews[level], Optional.empty())) {
                    pass.setPipeline(kawaseUpPipeline);
                    pass.bindTexture("uSource", blurViews[level + 1], linearSampler);
                    pass.setUniform("KawaseParams", ubo);
                    pass.draw(3, 1, 0, 0);
                }
            }

            frameCaptured = true;
            capturedMainTexture = mainColor;
            capturedDivider = divider;
            capturedWallpaper = useWallpaper;
        } catch (Throwable error) {
            disable("glass backdrop capture failed (" + backendName + ")", error);
        }
    }

    /** Called at the head of GuiRenderer.draw, after the world and before GUI quads. */
    public static void renderSurfaces(Minecraft client) {
        boolean inGameHud = client.gui.screen() == null;
        if (inGameHud) {
            hudHadGlass = glassSurfaceCount > 0 && TidalConfig.glassQuality > QUALITY_OFF;
        }
        if (disabledForSession) return;
        boolean hasDim = backdropDimAlpha > 0.002f;
        if (shapeCount == 0 && !hasDim) return;

        boolean needBackdrop = glassSurfaceCount > 0
                || isMainWallpaperScreen(client, client.gui.screen());
        if (needBackdrop && !frameCaptured && TidalConfig.glassQuality > QUALITY_OFF) {
            captureBackdropInternal(client);
        }
        if (glassSurfaceCount > 0 && !frameCaptured && !hasDim && shapeCount == glassSurfaceCount) {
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
                            shape.refraction, shape.elevation);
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
                            shape.refraction, shape.elevation);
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
            if (uploadCount == 0 && !hasDim) return;

            int screenWidth = Math.max(1, client.getWindow().getScreenWidth());
            int screenHeight = Math.max(1, client.getWindow().getScreenHeight());
            float cursorX = (float) (client.mouseHandler.xpos() * main.width / screenWidth);
            float mouseY = (float) (client.mouseHandler.ypos() * main.height / screenHeight);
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
            GLASS_PARAMS_BUF.putFloat(backdropDimAlpha);
            GLASS_PARAMS_BUF.putFloat(TidalTheme.light ? 1.0f : 0.0f);
            GLASS_PARAMS_BUF.putFloat(backendIsVulkan ? 1.0f : 0.0f);
            GLASS_PARAMS_BUF.putInt(uploadCount);
            GLASS_PARAMS_BUF.putInt(TidalConfig.glassQuality);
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
                    () -> "Tidal Glass Composite", main.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(compositePipeline);
                pass.bindTexture("uBackdrop", safeBackdrop, linearSampler);
                pass.bindTexture("uBackdropRaw", safeRaw, linearSampler);
                pass.setUniform("GlassParams", glassParamsUbo);
                pass.setUniform("ShapeData", shapeDataUbo);
                pass.draw(3, 1, 0, 0);
            }
        } catch (Throwable error) {
            disable("glass material composite failed (" + backendName + ")", error);
        }
    }

    public static String statusLine() {
        if (disabledForSession) return "Fallback · " + disableReason;
        if (TidalConfig.glassQuality <= QUALITY_OFF) return "Disabled";
        return frameCaptured
                ? "Native · " + backendName + " liquid glass"
                : "Native · warming up (" + backendName + ")";
    }

    public static boolean nativeMaterialsAvailable() {
        return !disabledForSession && TidalConfig.glassQuality > QUALITY_OFF;
    }

    public static void close() {
        if (!RenderSystem.isOnRenderThread()) return;
        destroyTargets();
        if (wallpaperView != null) {
            wallpaperView.close();
            wallpaperView = null;
        }
        if (wallpaperTexture != null) {
            wallpaperTexture.close();
            wallpaperTexture = null;
        }
        if (glassParamsUbo != null) {
            glassParamsUbo.close();
            glassParamsUbo = null;
        }
        if (shapeDataUbo != null) {
            shapeDataUbo.close();
            shapeDataUbo = null;
        }
        if (wallpaperParamsUbo != null) {
            wallpaperParamsUbo.close();
            wallpaperParamsUbo = null;
        }
        for (int i = 0; i < KAWASE_PASS_COUNT; i++) {
            if (kawaseUbos[i] != null) {
                kawaseUbos[i].close();
                kawaseUbos[i] = null;
            }
        }
        pipelinesInitialized = false;
        mainTargetFormat = null;
    }

    private static boolean ensurePipelines(GpuDevice device, GpuFormat targetFormat) {
        if (pipelinesInitialized && targetFormat == mainTargetFormat) {
            return true;
        }
        backendName = device.getDeviceInfo().backendName();
        backendIsVulkan = backendName.toLowerCase(Locale.ROOT).contains("vulkan");

        ColorTargetState offscreenColor =
                new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL);
        ColorTargetState opaqueMainColor =
                new ColorTargetState(Optional.empty(), targetFormat, ColorTargetState.WRITE_ALL);
        ColorTargetState blendMainColor =
                new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), targetFormat, ColorTargetState.WRITE_ALL);

        if (!pipelinesInitialized) {
            downsamplePipeline = buildPipeline("pipeline/tidal_glass_downsample",
                    DOWNSAMPLE_FS, DOWNSAMPLE_LAYOUT, offscreenColor);
            kawaseDownPipeline = buildPipeline("pipeline/tidal_glass_kawase_down",
                    KAWASE_DOWN_FS, KAWASE_LAYOUT, offscreenColor);
            kawaseUpPipeline = buildPipeline("pipeline/tidal_glass_kawase_up",
                    KAWASE_UP_FS, KAWASE_LAYOUT, offscreenColor);
            if (!precompile(device, downsamplePipeline, "glass_downsample")
                    || !precompile(device, kawaseDownPipeline, "glass_kawase_down")
                    || !precompile(device, kawaseUpPipeline, "glass_kawase_up")) {
                return false;
            }
        }

        wallpaperPipeline = buildPipeline("pipeline/tidal_glass_wallpaper",
                WALLPAPER_FS, WALLPAPER_LAYOUT, opaqueMainColor);
        compositePipeline = buildPipeline("pipeline/tidal_glass_composite",
                COMPOSITE_FS, COMPOSITE_LAYOUT, blendMainColor);
        if (!precompile(device, wallpaperPipeline, "glass_wallpaper")
                || !precompile(device, compositePipeline, "glass_composite")) {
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

    private static boolean precompile(GpuDevice device, RenderPipeline pipeline, String label) {
        CompiledRenderPipeline compiled = device.precompilePipeline(pipeline, SHADER_SOURCE);
        if (!compiled.isValid()) {
            disable("shader pipeline invalid for " + label + " on " + backendName, null);
            return false;
        }
        return true;
    }

    private static void ensureBuffers(GpuDevice device) {
        int usage = GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST;
        if (glassParamsUbo == null) {
            glassParamsUbo = device.createBuffer(() -> "Tidal Glass Params", usage, GLASS_PARAMS_BYTES);
        }
        if (shapeDataUbo == null) {
            shapeDataUbo = device.createBuffer(() -> "Tidal Glass Shapes", usage, SHAPE_BUFFER_BYTES);
        }
        if (wallpaperParamsUbo == null) {
            wallpaperParamsUbo = device.createBuffer(() -> "Tidal Glass Wallpaper Params", usage, WALLPAPER_PARAMS_BYTES);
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
        capturedWallpaper = false;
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

    private static void ensureWallpaperTexture(GpuDevice device, CommandEncoder encoder)
            throws Exception {
        if (wallpaperTexture != null && wallpaperView != null) return;
        try (InputStream input = GlassRenderer.class.getResourceAsStream(
                "/assets/tidal/textures/gui/background/main.png")) {
            if (input == null) throw new IllegalStateException("main.png wallpaper is missing");
            try (NativeImage image = NativeImage.read(input)) {
                int usage = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING;
                wallpaperTexture = device.createTexture(() -> "Tidal Glass Wallpaper",
                        usage, GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
                encoder.writeToTexture(wallpaperTexture, image);
                wallpaperView = device.createTextureView(wallpaperTexture);
            }
        }
    }

    private static float computeKawaseOffset(int divider) {
        float screenScale = Math.max(1.0f, mainFramebufferScaleY());
        float qualityBoost = divider == 1 ? 0.85f : 0.72f;
        return Math.max(0.50f, Math.min(1.60f,
                (BLUR_RADIUS_1080P / 10.0f) * screenScale * qualityBoost));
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

    private static boolean isMainWallpaperScreen(Minecraft client, Object screen) {
        return client.level == null && (screen instanceof TidalTitleScreen
                || screen instanceof TidalScreen || screen instanceof TidalProfileScreen);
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
