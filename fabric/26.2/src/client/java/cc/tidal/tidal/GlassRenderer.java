/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.tidal.framegen.client.render.FrameGenRenderTargets;
import dev.tidal.framegen.client.render.FrameGenTargetAccess;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.client.render.gl.GlTarget;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL20;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.FloatBuffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.util.function.IntConsumer;

/**
 * Tidal's native glass material backend.
 *
 * Composer/layout code only submits rectangles through {@link #surfaceForAsset}.
 * This class captures the world before HUD extraction, runs one shared dual-Kawase
 * pyramid, and composites all requested surfaces in one
 * fullscreen material pass immediately before Minecraft's GUI render state runs.
 * It deliberately does not allocate or blur once per panel.
 */
public final class GlassRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Glass");
    private static final int MAX_SURFACES = 160;
    /** Target-space blur radius mapped from an 8px diffusion radius at 1080p. */
    private static final float BLUR_RADIUS_1080P = TidalTheme.Glass.BLUR_RADIUS;
    private static final int SHAPE_DATA_COLUMNS = 7;
    private static final int QUALITY_OFF = 0;
    private static final int QUALITY_BALANCED = 1;
    private static final int QUALITY_HIGH = 2;
    private static final int BLUR_LEVELS = 5;
    private static final Surface[] SURFACES = new Surface[MAX_SURFACES];
    private static final Outline[] OUTLINES = new Outline[MAX_SURFACES];
    private static final FloatBuffer SHAPE_DATA = BufferUtils.createFloatBuffer(
            SHAPE_DATA_COLUMNS * MAX_SURFACES * 4);
    private static final String[] SOURCE_SAMPLERS = {"uSource"};
    private static final int[] SOURCE_TEXTURES = new int[1];
    private static final String[] COMPOSITE_SAMPLERS =
            {"uBackdrop", "uShapeData", "uBackdropRaw"};
    private static final int[] COMPOSITE_TEXTURES = new int[3];
    private static final String[] LUMINANCE_SAMPLERS = {"uWorld", "uBlurred"};
    private static final int[] LUMINANCE_TEXTURES = new int[2];
    private static final IntConsumer KAWASE_UNIFORM_WRITER = GlassRenderer::writeKawaseUniforms;
    private static final IntConsumer COMPOSITE_UNIFORM_WRITER =
            GlassRenderer::writeCompositeUniforms;
    private static final GlTarget[] blurPyramid = new GlTarget[BLUR_LEVELS];
    private static GlTarget rawBackdropTarget;
    private static GlTarget kawaseUniformSource;
    private static int blurredTexture;
    private static int sourceBackdropTexture;
    private static int shapeDataTexture;
    private static boolean shapeDataAllocated;
    private static int compositeSurfaceCount;
    private static int compositeOutlineCount;
    private static int compositeWidth;
    private static int compositeHeight;
    private static GlTarget luminanceDiagnostic;
    private static int sourceWidth = -1;
    private static int sourceHeight = -1;
    private static int targetWidth = -1;
    private static int targetHeight = -1;
    private static int targetDivider = -1;
    private static int capturedMainTexture;
    private static int wallpaperTexture;
    private static int capturedDivider = -1;
    private static boolean frameCaptured;
    private static Object capturedScreen;
    private static boolean debugDumpWritten;
    private static Object luminanceScreen;
    private static Object debugDumpScreen;
    private static boolean disabledForSession;
    private static String disableReason;
    private static int surfaceCount;
    private static int outlineCount;

    static {
        for (int i = 0; i < MAX_SURFACES; i++) {
            SURFACES[i] = new Surface();
            OUTLINES[i] = new Outline();
        }
    }

    private GlassRenderer() {}

    /** Clears the surface request list before a screen extracts its GUI state. */
    public static void beginFrame() {
        surfaceCount = 0;
        outlineCount = 0;
    }

    /** Starts a new render before world extraction; the world hook fills this frame. */
    public static void beginCaptureFrame() {
        Object screen = Minecraft.getInstance().gui.screen();
        frameCaptured = false;
        capturedMainTexture = 0;
        if (screen != capturedScreen) {
            capturedScreen = screen;
        }
    }

    /** Submit a crisp rounded control outline; this is never a glass surface. */
    public static boolean outline(int x, int y, int width, int height, int radius,
                                  int borderColor, int fillColor) {
        if (disabledForSession || width <= 0 || height <= 0) return false;
        float borderAlpha = ((borderColor >>> 24) & 255) / 255.0f;
        float fillAlpha = ((fillColor >>> 24) & 255) / 255.0f;
        for (int i = 0; i < outlineCount; i++) {
            Outline outline = OUTLINES[i];
            if (outline.x == x && outline.y == y && outline.width == width
                    && outline.height == height && outline.radius == radius) {
                outline.set(x, y, width, height, radius, borderColor, fillColor,
                        borderAlpha, fillAlpha);
                return true;
            }
        }
        if (outlineCount >= MAX_SURFACES) return false;
        OUTLINES[outlineCount++].set(x, y, width, height, radius,
                borderColor, fillColor, borderAlpha, fillAlpha);
        return true;
    }

    /** Submits a screen-space rounded rectangle through the shared SDF batch. */
    public static boolean roundedShape(int x, int y, int width, int height, int radius,
                                       int borderColor, int fillColor) {
        return outline(x, y, width, height, radius, borderColor, fillColor);
    }

    /**
     * Returns true when the native renderer owns this asset's surface fill. The
     * caller should omit the SVG draw in that case; icons and text remain native
     * Minecraft GUI elements above the material.
     */
    public static boolean surfaceForAsset(String path, int x, int y, int width,
                                          int height, int tint) {
        TidalTheme.Surface style = TidalTheme.Surface.forAsset(path);
        return style != null && surface(x, y, width, height, style,
                ((tint >>> 24) & 255) / 255.0f);
    }

    /** Submit a native glass panel for legacy panel helpers and custom screens. */
    public static boolean surface(int x, int y, int width, int height, int radius,
                                  int tint, int fillColor) {
        return surface(x, y, width, height, TidalTheme.Surface.PANEL,
                ((fillColor >>> 24) & 255) / 255.0f);
    }

    /** Submit one shared material token and its matching one-pixel border. */
    public static boolean surface(int x, int y, int width, int height,
                                  TidalTheme.Surface style, float alpha) {
        return surface(x, y, width, height, style, alpha, alpha);
    }

    /** Submits a material and border with independent fade amounts. */
    public static boolean surface(int x, int y, int width, int height,
                                  TidalTheme.Surface style, float alpha,
                                  float borderOpacity) {
        if (disabledForSession || TidalConfig.glassQuality <= QUALITY_OFF
                || width <= 0 || height <= 0) return false;
        float boundedAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        int surfaceIndex = -1;
        for (int i = 0; i < surfaceCount; i++) {
            Surface surface = SURFACES[i];
            if (surface.x == x && surface.y == y && surface.width == width
                    && surface.height == height && surface.radius == style.radius) {
                surfaceIndex = i;
                break;
            }
        }
        if (surfaceIndex < 0) {
            if (surfaceCount >= MAX_SURFACES) return false;
            surfaceIndex = surfaceCount++;
        }
        SURFACES[surfaceIndex].set(x, y, width, height, style.radius,
                style.tintColor, style.tintAlpha * boundedAlpha, style.blur,
                style.topHighlight, style.borderAlpha);
        float boundedBorderOpacity = Math.max(0.0f, Math.min(1.0f, borderOpacity));
        outline(x, y, width, height, style.radius,
                TidalUi.withAlpha(TidalTheme.BORDER_ELEVATED, Math.round(
                        style.borderAlpha * boundedBorderOpacity * 255.0f)), 0);
        return true;
    }

    /** Called after the world and before HUD/chat extraction for Tidal screens. */
    public static void captureBackdrop(Minecraft client) {
        if (!isTidalGlassScreen(client) || disabledForSession
                || TidalConfig.glassQuality <= QUALITY_OFF) return;
        try {
            RenderSystem.assertOnRenderThread();
            RenderTarget main = FrameGenTargetAccess.getMainTarget(client);
            if (!FrameGenRenderTargets.supports(main)) {
                disable("OpenGL render targets are unavailable", null);
                return;
            }
            int width = main.width;
            int height = main.height;
            int divider = TidalConfig.glassQuality >= QUALITY_HIGH ? 1 : 2;
            int mainTexture = FrameGenRenderTargets.textureId(main.getColorTexture());
            ensureTargets(width, height, divider);
            GlPostCore post = GlPostCore.get();
            Object screen = client.gui.screen();
            if (isMainWallpaperScreen(screen)) {
                ensureWallpaperTexture();
                post.runPass(post.program("glass_wallpaper"),
                        FrameGenRenderTargets.framebuffer(main), width, height,
                        new String[]{"uWallpaper"}, new int[]{wallpaperTexture},
                        true, false, program -> GL20.glUniform1f(
                                GL20.glGetUniformLocation(program, "uScreenAspect"),
                                width / (float) height));
            }
            if (frameCaptured && width == sourceWidth && height == sourceHeight
                    && divider == capturedDivider && mainTexture == capturedMainTexture) return;
            frameCaptured = false;
            ensureTargets(width, height, divider);

            if (screen != debugDumpScreen) {
                debugDumpScreen = screen;
                debugDumpWritten = false;
            }
            if (debugDumpEnabled() && !debugDumpWritten) {
                dumpStage("01-raw-capture", FrameGenRenderTargets.framebuffer(main), width, height);
            }
            SOURCE_TEXTURES[0] = mainTexture;
            post.runPass(post.program("glass_downsample"), blurPyramid[0].fbo(),
                    blurPyramid[0].width(), blurPyramid[0].height(),
                    SOURCE_SAMPLERS, SOURCE_TEXTURES, true, false, null);
            copyRawBackdrop(FrameGenRenderTargets.framebuffer(main), width, height);
            int downProgram = post.program("glass_kawase_down");
            for (int level = 1; level < BLUR_LEVELS; level++) {
                GlTarget source = blurPyramid[level - 1];
                GlTarget destination = blurPyramid[level];
                SOURCE_TEXTURES[0] = source.colorTexture();
                kawaseUniformSource = source;
                post.runPass(downProgram, destination.fbo(), destination.width(),
                        destination.height(), SOURCE_SAMPLERS, SOURCE_TEXTURES,
                        true, false, KAWASE_UNIFORM_WRITER);
            }
            int upProgram = post.program("glass_kawase_up");
            for (int level = BLUR_LEVELS - 2; level >= 0; level--) {
                GlTarget source = blurPyramid[level + 1];
                GlTarget destination = blurPyramid[level];
                SOURCE_TEXTURES[0] = source.colorTexture();
                kawaseUniformSource = source;
                post.runPass(upProgram, destination.fbo(), destination.width(),
                        destination.height(), SOURCE_SAMPLERS, SOURCE_TEXTURES,
                        true, false, KAWASE_UNIFORM_WRITER);
            }
            blurredTexture = blurPyramid[0].colorTexture();
            frameCaptured = true;
            capturedMainTexture = mainTexture;
            capturedDivider = divider;
            logBackdropLuminanceOnce(post, mainTexture, blurredTexture,
                    client.gui.screen());
            if (debugDumpEnabled() && !debugDumpWritten) {
                dumpStage("glass-blurred-world-only", blurPyramid[0].fbo(),
                        blurPyramid[0].width(), blurPyramid[0].height());
                debugDumpWritten = true;
            }
        } catch (Throwable error) {
            disable("glass backdrop capture failed", error);
        }
    }

    /** Called at the head of GuiRenderer.render, after the world and before GUI quads. */
    public static void renderSurfaces(Minecraft client) {
        if (client.gui.screen() == null) {
            surfaceCount = 0;
            frameCaptured = false;
            if (outlineCount == 0) return;
        }
        if ((surfaceCount == 0 && outlineCount == 0) || disabledForSession) return;
        // Screen extraction can cancel vanilla's blur hook entirely. Capture here
        // as a frame-local fallback after render state extraction, so Tidal panels
        // still composite on title screens and other non-world-backed screens.
        if (surfaceCount > 0 && !frameCaptured) captureBackdrop(client);
        try {
            RenderSystem.assertOnRenderThread();
            RenderTarget main = FrameGenTargetAccess.getMainTarget(client);
            if (!FrameGenRenderTargets.supports(main)) return;
            GlPostCore post = GlPostCore.get();
            int guiWidth = client.getWindow().getGuiScaledWidth();
            int guiHeight = client.getWindow().getGuiScaledHeight();
            if (guiWidth <= 0 || guiHeight <= 0) return;

            float scaleX = main.width / (float) guiWidth;
            float scaleY = main.height / (float) guiHeight;
            for (int i = 0; i < surfaceCount; i++) {
                Surface surface = SURFACES[i];
                float left = Math.round(surface.x * scaleX);
                float top = Math.round(surface.y * scaleY);
                float right = Math.round((surface.x + surface.width) * scaleX);
                float bottomEdge = Math.round((surface.y + surface.height) * scaleY);
                float bottom = main.height - bottomEdge;
                float width = Math.max(1.0f, right - left);
                float height = Math.max(1.0f, bottomEdge - top);
                putShapeData(i, 0, left, bottom, width, height);
                putShapeData(i, 1, surface.radius * Math.min(scaleX, scaleY),
                        surface.opacity, surface.blurStrength, surface.topHighlight);
                putShapeData(i, 2, ((surface.baseColor >>> 16) & 255) / 255.0f,
                        ((surface.baseColor >>> 8) & 255) / 255.0f,
                        (surface.baseColor & 255) / 255.0f, surface.borderAlpha);
            }
            for (int i = 0; i < outlineCount; i++) {
                Outline outline = OUTLINES[i];
                float left = Math.round(outline.x * scaleX);
                float top = Math.round(outline.y * scaleY);
                float right = Math.round((outline.x + outline.width) * scaleX);
                float bottomEdge = Math.round((outline.y + outline.height) * scaleY);
                float bottom = main.height - bottomEdge;
                float width = Math.max(1.0f, right - left);
                float height = Math.max(1.0f, bottomEdge - top);
                float scale = Math.min(scaleX, scaleY);
                putShapeData(i, 3, left, bottom, width, height);
                putShapeData(i, 4, outline.radius * scale, scale,
                        outline.borderAlpha, outline.fillAlpha);
                putShapeData(i, 5, ((outline.borderColor >>> 16) & 255) / 255.0f,
                        ((outline.borderColor >>> 8) & 255) / 255.0f,
                        (outline.borderColor & 255) / 255.0f, 1.0f);
                putShapeData(i, 6, ((outline.fillColor >>> 16) & 255) / 255.0f,
                        ((outline.fillColor >>> 8) & 255) / 255.0f,
                        (outline.fillColor & 255) / 255.0f, 1.0f);
            }

            int mainFbo = FrameGenRenderTargets.framebuffer(main);
            if (surfaceCount > 0 && !frameCaptured) return;
            int backdropTexture = surfaceCount == 0 ? 0 : blurredTexture;
            COMPOSITE_TEXTURES[0] = backdropTexture;
            uploadShapeData();
            COMPOSITE_TEXTURES[1] = shapeDataTexture;
            COMPOSITE_TEXTURES[2] = sourceBackdropTexture;
            compositeSurfaceCount = surfaceCount;
            compositeOutlineCount = outlineCount;
            compositeWidth = main.width;
            compositeHeight = main.height;
            post.runPass(post.program("glass_composite"), mainFbo, main.width,
                    main.height, COMPOSITE_SAMPLERS, COMPOSITE_TEXTURES,
                    true, true, COMPOSITE_UNIFORM_WRITER);
            if (debugDumpEnabled() && !debugDumpWritten) {
                dumpStage("05-final-composite", mainFbo, main.width, main.height);
                debugDumpWritten = true;
            }
        } catch (Throwable error) {
            disable("glass material composite failed", error);
        }
    }

    public static String statusLine() {
        if (disabledForSession) return "Fallback · " + disableReason;
        if (TidalConfig.glassQuality <= QUALITY_OFF) return "Disabled";
        return frameCaptured ? "Native · shared backdrop blur" : "Native · warming up";
    }

    public static boolean nativeMaterialsAvailable() {
        return !disabledForSession && TidalConfig.glassQuality > QUALITY_OFF;
    }

    public static void close() {
        if (!RenderSystem.isOnRenderThread()) return;
        for (GlTarget target : blurPyramid) {
            if (target != null) target.destroy();
        }
        if (rawBackdropTarget != null) {
            rawBackdropTarget.destroy();
            rawBackdropTarget = null;
        }
        if (shapeDataTexture != 0) {
            GL11.glDeleteTextures(shapeDataTexture);
            shapeDataTexture = 0;
            shapeDataAllocated = false;
        }
        if (wallpaperTexture != 0) {
            GL11.glDeleteTextures(wallpaperTexture);
            wallpaperTexture = 0;
        }
        java.util.Arrays.fill(blurPyramid, null);
        if (luminanceDiagnostic != null) luminanceDiagnostic.destroy();
        luminanceDiagnostic = null;
        blurredTexture = 0;
        sourceBackdropTexture = 0;
        capturedMainTexture = 0;
        capturedDivider = -1;
        sourceWidth = sourceHeight = targetWidth = targetHeight = targetDivider = -1;
        frameCaptured = false;
    }

    private static void ensureTargets(int width, int height, int divider) {
        int scaledWidth = Math.max(1, (width + divider - 1) / divider);
        int scaledHeight = Math.max(1, (height + divider - 1) / divider);
        if (blurPyramid[0] == null || width != sourceWidth || height != sourceHeight
                || divider != targetDivider) {
            close();
            int levelWidth = scaledWidth;
            int levelHeight = scaledHeight;
            for (int level = 0; level < BLUR_LEVELS; level++) {
                blurPyramid[level] = new GlTarget("Tidal Glass Kawase " + level,
                        levelWidth, levelHeight, false);
                levelWidth = Math.max(1, (levelWidth + 1) / 2);
                levelHeight = Math.max(1, (levelHeight + 1) / 2);
            }
            rawBackdropTarget = new GlTarget("Tidal Glass Raw Backdrop",
                    scaledWidth, scaledHeight, false);
            sourceWidth = width;
            sourceHeight = height;
            targetWidth = scaledWidth;
            targetHeight = scaledHeight;
            targetDivider = divider;
        }
    }

    private static void copyRawBackdrop(int sourceFramebuffer, int sourceWidth,
                                        int sourceHeight) {
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sourceFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, rawBackdropTarget.fbo());
            GL30.glBlitFramebuffer(0, 0, sourceWidth, sourceHeight,
                    0, 0, rawBackdropTarget.width(), rawBackdropTarget.height(),
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            sourceBackdropTexture = rawBackdropTarget.colorTexture();
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
        }
    }

    private static void writeKawaseUniforms(int program) {
        setKawaseUniforms(program, kawaseUniformSource);
    }

    private static void setKawaseUniforms(int program, GlTarget source) {
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "uTexelSize"),
                1.0f / source.width(), 1.0f / source.height());
        float screenScale = Math.max(1.0f, mainFramebufferScaleY());
        float radius = BLUR_RADIUS_1080P / screenScale;
        float pyramidCoverage = 1.5f * (float) (1 << (BLUR_LEVELS - 1));
        float offset = Math.max(0.25f, Math.min(2.0f,
                radius / (pyramidCoverage * Math.max(1, targetDivider))));
        GL20.glUniform1f(GL20.glGetUniformLocation(program, "uOffset"), offset);
    }

    private static void writeCompositeUniforms(int program) {
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "uSurfaceCount"),
                compositeSurfaceCount);
        GL20.glUniform2f(GL20.glGetUniformLocation(program, "uScreenSize"),
                compositeWidth, compositeHeight);
        GL20.glUniform1f(GL20.glGetUniformLocation(program, "uTime"), 0.0f);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "uOutlineCount"),
                compositeOutlineCount);
    }

    private static void putShapeData(int row, int column, float x, float y, float z, float w) {
        int index = (row * SHAPE_DATA_COLUMNS + column) * 4;
        SHAPE_DATA.put(index, x);
        SHAPE_DATA.put(index + 1, y);
        SHAPE_DATA.put(index + 2, z);
        SHAPE_DATA.put(index + 3, w);
    }

    private static void uploadShapeData() {
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousUnpackBuffer =
                GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int previousAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int previousRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int previousSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int previousSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, Float.BYTES);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            if (shapeDataTexture == 0) {
                shapeDataTexture = GL11.glGenTextures();
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, shapeDataTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            SHAPE_DATA.position(0);
            SHAPE_DATA.limit(SHAPE_DATA.capacity());
            if (!shapeDataAllocated) {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F,
                        SHAPE_DATA_COLUMNS, MAX_SURFACES, 0, GL11.GL_RGBA,
                        GL11.GL_FLOAT, SHAPE_DATA);
                shapeDataAllocated = true;
            } else {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0,
                        SHAPE_DATA_COLUMNS, MAX_SURFACES, GL11.GL_RGBA,
                        GL11.GL_FLOAT, SHAPE_DATA);
            }
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, previousUnpackBuffer);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, previousAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, previousRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, previousSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, previousSkipPixels);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private static float mainFramebufferScaleY() {
        Minecraft client = Minecraft.getInstance();
        return client.getWindow().getHeight() / 1080.0f;
    }

    public static boolean isTidalGlassScreen(Object screen) {
        return screen != null && screen.getClass().getName().startsWith("cc.tidal.tidal.");
    }

    private static boolean isMainWallpaperScreen(Object screen) {
        return screen instanceof TidalTitleScreen || screen instanceof TidalScreen
                || screen instanceof TidalProfileScreen;
    }

    private static void ensureWallpaperTexture() throws Exception {
        if (wallpaperTexture != 0) return;
        BufferedImage image;
        try (var input = GlassRenderer.class.getResourceAsStream(
                "/assets/tidal/textures/gui/background/main.png")) {
            if (input == null) throw new IllegalStateException("main.png wallpaper is missing");
            image = ImageIO.read(input);
        }
        if (image == null) throw new IllegalStateException("main.png wallpaper is invalid");
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int previousRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int previousSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int previousSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int previousUnpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        try {
            ByteBuffer pixels = BufferUtils.createByteBuffer(image.getWidth()
                    * image.getHeight() * 4).order(ByteOrder.nativeOrder());
            for (int y = image.getHeight() - 1; y >= 0; y--) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int argb = image.getRGB(x, y);
                    pixels.put((byte) (argb >>> 16));
                    pixels.put((byte) (argb >>> 8));
                    pixels.put((byte) argb);
                    pixels.put((byte) (argb >>> 24));
                }
            }
            pixels.flip();
            wallpaperTexture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, wallpaperTexture);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER,
                    GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER,
                    GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S,
                    GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T,
                    GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                    image.getWidth(), image.getHeight(), 0, GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            image.flush();
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, previousAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, previousRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, previousSkipPixels);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, previousSkipRows);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, previousUnpackBuffer);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private static boolean isTidalGlassScreen(Minecraft client) {
        return isTidalGlassScreen(client.gui.screen());
    }

    /** One-time GPU-side average check; the 1x1 readback is not part of the frame loop. */
    private static void logBackdropLuminanceOnce(GlPostCore post, int worldTexture,
                                                  int blurredTexture, Object screen) {
        if (screen == luminanceScreen) return;
        if (luminanceDiagnostic == null) {
            luminanceDiagnostic = new GlTarget("Tidal Glass Luminance Diagnostic", 1, 1, false);
        }
        LUMINANCE_TEXTURES[0] = worldTexture;
        LUMINANCE_TEXTURES[1] = blurredTexture;
        post.runPass(post.program("glass_luminance"), luminanceDiagnostic.fbo(), 1, 1,
                LUMINANCE_SAMPLERS, LUMINANCE_TEXTURES, true, false, null);
        int previousReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        ByteBuffer pixel = BufferUtils.createByteBuffer(4);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, luminanceDiagnostic.fbo());
            GL11.glReadPixels(0, 0, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
            float world = (pixel.get(0) & 255) / 255.0f;
            float blurred = (pixel.get(1) & 255) / 255.0f;
            LOGGER.info("Glass backdrop average luminance: live world={}, captured/blurred={}",
                    String.format(java.util.Locale.ROOT, "%.3f", world),
                    String.format(java.util.Locale.ROOT, "%.3f", blurred));
            luminanceScreen = screen;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFbo);
        }
    }

    private static boolean debugDumpEnabled() {
        return Boolean.getBoolean("tidal.glass.dumpStages")
                || "1".equals(System.getenv("TIDAL_GLASS_DUMP"));
    }

    /** Writes one opt-in frame only; never reads pixels in the normal render loop. */
    private static void dumpStage(String name, int framebuffer, int width, int height) {
        int previousReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousPackAlignment = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE, pixels);
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                int destY = height - 1 - y;
                for (int x = 0; x < width; x++) {
                    int index = (y * width + x) * 4;
                    int r = pixels.get(index) & 255;
                    int g = pixels.get(index + 1) & 255;
                    int b = pixels.get(index + 2) & 255;
                    int a = pixels.get(index + 3) & 255;
                    image.setRGB(x, destY, a << 24 | r << 16 | g << 8 | b);
                }
            }
            Path directory = Path.of(System.getProperty("tidal.glass.dumpDir", "glass-debug"));
            Files.createDirectories(directory);
            Path output = directory.resolve(name + ".png");
            ImageIO.write(image, "png", output.toFile());
            image.flush();
            LOGGER.info("Dumped glass stage {} ({}x{}) to {}", name, width, height,
                    output.toAbsolutePath());
        } catch (Exception error) {
            LOGGER.warn("Unable to dump glass stage {}", name, error);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFbo);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, previousPackAlignment);
        }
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

    private static final class Surface {
        int x;
        int y;
        int width;
        int height;
        float radius;
        int baseColor;
        float opacity;
        float blurStrength;
        float topHighlight;
        float borderAlpha;

        void set(int x, int y, int width, int height, float radius, int baseColor,
                 float opacity, float blurStrength, float topHighlight,
                 float borderAlpha) {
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
        }
    }

    private static final class Outline {
        int x;
        int y;
        int width;
        int height;
        int radius;
        int borderColor;
        int fillColor;
        float borderAlpha;
        float fillAlpha;

        void set(int x, int y, int width, int height, int radius, int borderColor,
                 int fillColor, float borderAlpha, float fillAlpha) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.radius = radius;
            this.borderColor = borderColor;
            this.fillColor = fillColor;
            this.borderAlpha = borderAlpha;
            this.fillAlpha = fillAlpha;
        }
    }

}
