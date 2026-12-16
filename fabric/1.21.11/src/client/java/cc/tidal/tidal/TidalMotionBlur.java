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

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.tidal.framegen.client.render.FrameGenRenderTargets;
import dev.tidal.framegen.client.render.FrameGenTargetAccess;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import dev.tidal.framegen.client.render.gl.DepthTextureTarget;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.client.render.gl.GlTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Camera-motion world blur; the only GPU resources are one persistent scratch color target. */
public final class TidalMotionBlur {
    public static final TidalMotionBlur INSTANCE = new TidalMotionBlur();
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Motion Blur");
    private static final String[] SAMPLERS = {"InSampler", "DepthSampler"};
    private static final float[] UBO_DATA = new float[40];
    private final int[] textures = new int[2];
    private final Matrix4f previousViewRotation = new Matrix4f();
    private final Matrix4f currentViewRotation = new Matrix4f();
    private final Matrix4f nextViewRotation = new Matrix4f();
    private final Matrix4f previousProjection = new Matrix4f();
    private final Matrix4f currentProjection = new Matrix4f();
    private final Matrix4f nextProjection = new Matrix4f();
    private final Matrix4f previousVp = new Matrix4f();
    private final Matrix4f currentVp = new Matrix4f();
    private final Matrix4f inverseCurrentVp = new Matrix4f();
    private final Matrix4f scratchMatrix = new Matrix4f();
    private final Matrix4f scratchMatrixB = new Matrix4f();
    private final Quaternionf rotationConjugate = new Quaternionf();
    private final Quaternionf rotationDelta = new Quaternionf();
    private double previousX;
    private double previousY;
    private double previousZ;
    private double currentX;
    private double currentY;
    private double currentZ;
    private boolean hasCamera;
    private boolean hasPreviousCamera;
    private boolean failedForSession;
    private boolean reportedFirstPass;
    private ClientLevel lastLevel;
    private GlTarget scratchTarget;

    private TidalMotionBlur() {}

    public void render(Minecraft mc) {
        TidalModule module = TidalModules.byId("motion_blur");
        if (module == null || !module.enabled) {
            failedForSession = false;
            close();
            return;
        }
        if (failedForSession) return;
        if (mc.level == null || mc.getWindow().isMinimized()) {
            close();
            return;
        }
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            resetHistory();
        }

        RenderTarget main = FrameGenTargetAccess.getMainTarget(mc);
        if (main == null || !FrameGenRenderTargets.supports(main)
                || main.width <= 0 || main.height <= 0) {
            return;
        }
        if (scratchTarget != null
                && (scratchTarget.width() != main.width || scratchTarget.height() != main.height)) {
            close();
        }
        if (!captureCameraState(mc)) return;
        if (!hasPreviousCamera || currentVp.equals(previousVp, 1.0E-6F)) return;

        GpuTexture color = main.getColorTexture();
        GpuTexture depth;
        if (TidalFsrUpscaler.INSTANCE.fsrFrameActive()
                && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null) {
            depth = TidalFsrUpscaler.INSTANCE.sceneRenderTarget().getDepthTexture();
        } else {
            depth = main.getDepthTexture();
        }
        if (color == null || depth == null) return;

        TidalSettings.debugCheckReads(module);
        double strength = TidalSettings.numberValue(module, "blurStrength", 45.0) / 100.0;
        strength *= TidalSettings.integerValue(module, "intensity", 100) / 100.0;
        String quality = TidalSettings.stringValue(module, "sampleQuality", "medium");
        int samples = switch (quality) {
            case "low" -> 4;
            case "high" -> 12;
            default -> 8;
        };
        double sensitivity = TidalSettings.numberValue(module, "cameraSensitivity", 100.0) / 100.0;

        buildVp(previousProjection, previousViewRotation, previousX, previousY, previousZ, previousVp);
        buildVp(currentProjection, currentViewRotation, currentX, currentY, currentZ, currentVp);
        inverseCurrentVp.set(currentVp).invert();
        if (!previousVp.isFinite() || !inverseCurrentVp.isFinite()) {
            resetHistory();
            return;
        }

        UBO_DATA[0] = inverseCurrentVp.m00();
        UBO_DATA[1] = inverseCurrentVp.m01();
        UBO_DATA[2] = inverseCurrentVp.m02();
        UBO_DATA[3] = inverseCurrentVp.m03();
        UBO_DATA[4] = inverseCurrentVp.m10();
        UBO_DATA[5] = inverseCurrentVp.m11();
        UBO_DATA[6] = inverseCurrentVp.m12();
        UBO_DATA[7] = inverseCurrentVp.m13();
        UBO_DATA[8] = inverseCurrentVp.m20();
        UBO_DATA[9] = inverseCurrentVp.m21();
        UBO_DATA[10] = inverseCurrentVp.m22();
        UBO_DATA[11] = inverseCurrentVp.m23();
        UBO_DATA[12] = inverseCurrentVp.m30();
        UBO_DATA[13] = inverseCurrentVp.m31();
        UBO_DATA[14] = inverseCurrentVp.m32();
        UBO_DATA[15] = inverseCurrentVp.m33();
        UBO_DATA[16] = previousVp.m00();
        UBO_DATA[17] = previousVp.m01();
        UBO_DATA[18] = previousVp.m02();
        UBO_DATA[19] = previousVp.m03();
        UBO_DATA[20] = previousVp.m10();
        UBO_DATA[21] = previousVp.m11();
        UBO_DATA[22] = previousVp.m12();
        UBO_DATA[23] = previousVp.m13();
        UBO_DATA[24] = previousVp.m20();
        UBO_DATA[25] = previousVp.m21();
        UBO_DATA[26] = previousVp.m22();
        UBO_DATA[27] = previousVp.m23();
        UBO_DATA[28] = previousVp.m30();
        UBO_DATA[29] = previousVp.m31();
        UBO_DATA[30] = previousVp.m32();
        UBO_DATA[31] = previousVp.m33();
        UBO_DATA[32] = (float) Math.max(0.0, Math.min(1.0, strength));
        UBO_DATA[33] = samples;
        UBO_DATA[34] = (float) Math.max(0.0, Math.min(2.0, sensitivity));
        UBO_DATA[35] = 0.0F;

        try {
            if (scratchTarget == null) {
                scratchTarget = new GlTarget("Tidal Motion Blur", main.width, main.height, false);
            }
            GlPostCore core = GlPostCore.get();
            textures[0] = FrameGenRenderTargets.textureId(color);
            textures[1] = FrameGenRenderTargets.textureId(depth);
            core.uploadUbo(UBO_DATA);
            core.runPass(core.program("motion_blur"), scratchTarget.fbo(),
                    main.width, main.height, SAMPLERS, textures, true);
            GlPostCore.blitColor(scratchTarget.fbo(),
                    FrameGenRenderTargets.framebuffer(main), main.width, main.height);
            if (!reportedFirstPass) {
                reportedFirstPass = true;
                LOGGER.info("Motion blur pass active: {}x{}, {} samples, strength {}",
                        main.width, main.height, samples, String.format("%.2f", strength));
            }
        } catch (Throwable error) {
            failedForSession = true;
            close();
            LOGGER.error("Motion blur disabled for this session: {}", String.valueOf(error), error);
        }
    }

    public void close() {
        if (scratchTarget != null) {
            scratchTarget.destroy();
            scratchTarget = null;
        }
        resetHistory();
        lastLevel = null;
    }

    private void resetHistory() {
        hasCamera = false;
        hasPreviousCamera = false;
        previousVp.identity();
        currentVp.identity();
    }

    private static void buildVp(Matrix4f projection, Matrix4f rotation,
                                double x, double y, double z, Matrix4f out) {
        out.set(projection).mul(rotation).translate((float) -x, (float) -y, (float) -z);
    }

    private boolean captureCameraState(Minecraft mc) {
        Matrix4f projection = mc.gameRenderer.getProjectionMatrix(mc.options.fov().get());
        Camera camera = FrameGenTargetAccess.mainCamera(mc);
        if (projection == null || camera == null) {
            resetHistory();
            return false;
        }
        nextProjection.set(projection);
        Quaternionf cameraRotation = camera.rotation();
        rotationConjugate.set(cameraRotation).conjugate();
        nextViewRotation.rotation(rotationConjugate);
        Vec3 position = camera.position();
        double x = position.x;
        double y = position.y;
        double z = position.z;
        boolean valid = nextProjection.isFinite() && nextViewRotation.isFinite()
                && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && !(Math.abs(nextProjection.m00() - 1.0F) < 1.0E-6F
                && Math.abs(nextProjection.m11() - 1.0F) < 1.0E-6F
                && Math.abs(nextProjection.m22() - 1.0F) < 1.0E-6F);
        if (!valid) {
            resetHistory();
            return false;
        }

        boolean cut = false;
        if (hasCamera) {
            scratchMatrix.set(nextViewRotation)
                    .mul(scratchMatrixB.set(currentViewRotation).invert());
            scratchMatrix.getNormalizedRotation(rotationDelta);
            double dx = x - currentX;
            double dy = y - currentY;
            double dz = z - currentZ;
            // shortcut: ignore projection jitter/FOV changes; position/rotation cuts still catch teleports and hard turns
            cut = dx * dx + dy * dy + dz * dz > 64.0
                    || Math.abs(rotationDelta.w) < 0.70710677F;
        }
        if (cut) resetHistory();

        previousViewRotation.set(currentViewRotation);
        previousProjection.set(currentProjection);
        previousX = currentX;
        previousY = currentY;
        previousZ = currentZ;
        currentViewRotation.set(nextViewRotation);
        currentProjection.set(nextProjection);
        currentX = x;
        currentY = y;
        currentZ = z;
        hasPreviousCamera = hasCamera;
        hasCamera = true;
        return true;
    }
}
