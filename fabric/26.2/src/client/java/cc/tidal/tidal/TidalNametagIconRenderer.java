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

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

public final class TidalNametagIconRenderer {
    private static final Logger LOGGER = LoggerFactory.getLogger(TidalNametagIconRenderer.class);
    private static final Identifier ICON_TEXTURE =
            Identifier.fromNamespaceAndPath("tidal", "textures/menu/plain.png");
    private static final String ICON_SPACES = "   ";
    private static final int OPACITY_SEE_THROUGH = 128;

    private static volatile ResourceManager checkedManager;
    private static volatile boolean textureChecked;
    private static volatile boolean textureAvailable;
    private static volatile int textureWidth;
    private static volatile int textureHeight;

    private TidalNametagIconRenderer() {}

    public static void preload() {
        ensureTexture();
    }

    public static Component withIconSpace(Component name) {
        if (name == null || !ensureTexture()) return name;
        return Component.literal(ICON_SPACES)
                .withStyle(Style.EMPTY.withFont(FontDescription.DEFAULT))
                .append(name);
    }

    public static void drawTabIcon(GuiGraphicsExtractor graphics, Font font,
                                   FormattedCharSequence text, int x, int y) {
        if (!hasIconSpace(text) || !ensureTexture()) return;
        int height = Math.max(1, font.lineHeight);
        int width = Math.max(1, Math.round((float) height * textureWidth / textureHeight));
        int iconY = y + (font.lineHeight - height) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED, ICON_TEXTURE, x, iconY,
                0, 0, width, height, textureWidth, textureHeight,
                textureWidth, textureHeight, 0xFFFFFFFF);
    }

    public static void submitWorldIcon(SubmitNodeCollector collector, PoseStack poses,
                                       Vec3 offset, Component name, boolean normalPass,
                                       int light, CameraRenderState camera) {
        if (!hasIconSpace(name) || !ensureTexture()) return;

        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        int height = Math.max(1, font.lineHeight);
        float width = Math.max(1.0F, (float) height * textureWidth / textureHeight);
        float left = -font.width(name) / 2.0F;
        poses.pushPose();
        poses.translate(offset.x, offset.y + 0.5, offset.z);
        poses.mulPose(camera.orientation);
        poses.scale(0.025F, -0.025F, 0.025F);
        if (normalPass) {
            submitQuad(collector, poses, RenderTypes.text(ICON_TEXTURE),
                    left, height, width, 255,
                    LightCoordsUtil.lightCoordsWithEmission(light, 2));
        }
        submitQuad(collector, poses, RenderTypes.textSeeThrough(ICON_TEXTURE),
                left, height, width, OPACITY_SEE_THROUGH, light);
        poses.popPose();
    }

    private static boolean hasIconSpace(Component component) {
        return component != null && component.getString().startsWith(ICON_SPACES);
    }

    private static boolean hasIconSpace(FormattedCharSequence sequence) {
        if (sequence == null) return false;
        int[] seen = {0};
        boolean[] matches = {true};
        sequence.accept((index, style, codePoint) -> {
            if (seen[0] < ICON_SPACES.length()) {
                if (codePoint != ' ' || !FontDescription.DEFAULT.equals(style.getFont())) {
                    matches[0] = false;
                }
                seen[0]++;
            }
            return true;
        });
        return matches[0] && seen[0] == ICON_SPACES.length();
    }

    private static void submitQuad(SubmitNodeCollector collector, PoseStack poses,
                                  RenderType renderType, float left, int height,
                                  float width, int alpha, int light) {
        collector.submitCustomGeometry(poses, renderType, (pose, consumer) -> {
            vertex(pose, consumer, left, 0, 0, 0, 0, alpha, light);
            vertex(pose, consumer, left, height, 0, 0, 1, alpha, light);
            vertex(pose, consumer, left + width, height, 0, 1, 1, alpha, light);
            vertex(pose, consumer, left + width, 0, 0, 1, 0, alpha, light);
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer,
                               float x, float y, float z, float u, float v,
                               int alpha, int light) {
        consumer.addVertex(pose, x, y, z)
                .setColor(255, 255, 255, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light);
    }

    private static boolean ensureTexture() {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        if (textureChecked && checkedManager == manager) return textureAvailable;
        synchronized (TidalNametagIconRenderer.class) {
            if (textureChecked && checkedManager == manager) return textureAvailable;
            textureAvailable = false;
            textureWidth = 0;
            textureHeight = 0;
            try {
                Optional<Resource> resource = manager.getResource(ICON_TEXTURE);
                if (resource.isEmpty()) {
                    LOGGER.warn("Nametag icon texture {} is missing.", ICON_TEXTURE);
                } else {
                    try (InputStream input = resource.get().open();
                         NativeImage image = NativeImage.read(input)) {
                        textureWidth = image.getWidth();
                        textureHeight = image.getHeight();
                        textureAvailable = textureWidth > 0 && textureHeight > 0;
                    }
                }
            } catch (IOException | RuntimeException exception) {
                LOGGER.warn("Could not load nametag icon texture {}.", ICON_TEXTURE, exception);
            }
            checkedManager = manager;
            textureChecked = true;
            return textureAvailable;
        }
    }
}
