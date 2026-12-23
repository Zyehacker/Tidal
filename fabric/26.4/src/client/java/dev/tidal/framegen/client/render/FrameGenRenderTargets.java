package dev.tidal.framegen.client.render;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

public final class FrameGenRenderTargets {
    private static final GlStateManager GL_STATE = new GlStateManager();
    private record Attachment(GpuTexture color, GpuTexture depth, int framebuffer) {}
    private static final Map<RenderTarget, Attachment> FRAMEBUFFERS = new WeakHashMap<>();
    private static final ByteBuffer COLOR_MASK_SCRATCH = BufferUtils.createByteBuffer(4);
    private static final boolean VULKAN_MOD_LOADED =
            FabricLoader.getInstance().isModLoaded("vulkanmod");

    private FrameGenRenderTargets() {}

    public static boolean isVulkanBackend() {
        if (VULKAN_MOD_LOADED) return true;
        try {
            GpuDevice device = RenderSystem.tryGetDevice();
            if (device != null && device.getDeviceInfo() != null) {
                String backend = device.getDeviceInfo().backendName();
                if (backend != null && backend.toLowerCase(Locale.ROOT).contains("vulkan")) {
                    return true;
                }
            }
            String desc = RenderSystem.getBackendDescription();
            if (desc != null && desc.toLowerCase(Locale.ROOT).contains("vulkan")) {
                return true;
            }
        } catch (Throwable ignored) {
            return true;
        }
        return false;
    }

    public static boolean supports(RenderTarget target) {
        if (isVulkanBackend() || target == null) return false;
        try {
            if (GL.getCapabilities() == null) return false;
            return textureId(target.getColorTexture()) >= 0
                    && (target.getDepthTexture() == null
                    || textureId(target.getDepthTexture()) >= 0);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int textureId(GpuTexture texture) {
        RenderSystem.assertOnRenderThread();
        if (texture == null) {
            throw new IllegalStateException("FrameGen requires an OpenGL texture");
        }
        try {
            java.lang.reflect.Method glId = texture.getClass().getMethod("glId");
            Object value = glId.invoke(texture);
            return value instanceof Integer id ? id : -1;
        } catch (ReflectiveOperationException | SecurityException exception) {
            throw new IllegalStateException("FrameGen requires Minecraft's OpenGL texture backend",
                    exception);
        }
    }

    public static int framebuffer(RenderTarget target) {
        RenderSystem.assertOnRenderThread();
        if (!supports(target)) {
            throw new IllegalStateException("Render target is missing OpenGL color/depth textures");
        }
        GpuTexture color = target.getColorTexture();
        GpuTexture depth = target.getDepthTexture();
        Attachment cached = FRAMEBUFFERS.get(target);
        if (cached != null && cached.color() == color && cached.depth() == depth) {
            return cached.framebuffer();
        }
        if (cached != null) GL30.glDeleteFramebuffers(cached.framebuffer());

        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int framebuffer = GL30.glGenFramebuffers();
        try {
            GL_STATE._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, textureId(color), 0);
            if (depth != null) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                        GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
                        textureId(depth), 0);
            }
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                GL30.glDeleteFramebuffers(framebuffer);
                throw new IllegalStateException("FrameGen render target framebuffer incomplete: 0x"
                        + Integer.toHexString(status));
            }
            FRAMEBUFFERS.put(target, new Attachment(color, depth, framebuffer));
            return framebuffer;
        } finally {
            GL_STATE._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL_STATE._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        }
    }

    public static void clear(RenderTarget target) {
        RenderSystem.assertOnRenderThread();
        int framebuffer = framebuffer(target);
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        float[] clearColor = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        COLOR_MASK_SCRATCH.clear();
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, COLOR_MASK_SCRATCH);
        try {
            GL_STATE._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDepthMask(true);
            GL11.glColorMask(true, true, true, true);
            GL11.glClearColor(0, 0, 0, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT
                    | (target.getDepthTexture() == null ? 0 : GL11.GL_DEPTH_BUFFER_BIT));
        } finally {
            GL11.glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
            GL11.glDepthMask(depthMask);
            GL11.glColorMask(COLOR_MASK_SCRATCH.get(0) != 0, COLOR_MASK_SCRATCH.get(1) != 0,
                    COLOR_MASK_SCRATCH.get(2) != 0, COLOR_MASK_SCRATCH.get(3) != 0);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL_STATE._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL_STATE._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        }
    }

    public static void invalidate(RenderTarget target) {
        Attachment attachment = FRAMEBUFFERS.remove(target);
        if (attachment != null) GL30.glDeleteFramebuffers(attachment.framebuffer());
    }

    public static void destroyAll() {
        if (FRAMEBUFFERS.isEmpty()) return;
        RenderSystem.assertOnRenderThread();
        for (Attachment attachment : FRAMEBUFFERS.values()) {
            GL30.glDeleteFramebuffers(attachment.framebuffer());
        }
        FRAMEBUFFERS.clear();
    }
}
