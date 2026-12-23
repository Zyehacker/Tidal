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
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Client-side emote wheel state and procedural player-model animation poses. */
public final class TidalEmotes {
    public enum Emote {
        WAVE("Wave", "icons/ui/emote_wave", 2.4f, false),
        HI("Hi", "icons/ui/emote_hi", 2.2f, false),
        BACKFLIP("Backflip", "icons/ui/refresh", 1.15f, false),
        SALUTE("Salute", "icons/ui/emote_salute", 2.2f, false),
        RUN("Run", "icons/ui/emote_run", 0.0f, true),
        REST("Rest", "icons/ui/emote_rest", 0.0f, true);

        final String label;
        final String icon;
        final float durationSeconds;
        final boolean looping;

        Emote(String label, String icon, float durationSeconds, boolean looping) {
            this.label = label;
            this.icon = icon;
            this.durationSeconds = durationSeconds;
            this.looping = looping;
        }
    }

    private static volatile Emote activeEmote;
    private static volatile long startedAtNanos;
    private static double startPosX;
    private static double startPosZ;
    private static boolean hasStartPos;

    private TidalEmotes() {}

    public static Emote active() {
        return activeEmote;
    }

    public static void play(Emote emote) {
        if (emote == null) {
            stop();
            return;
        }
        activeEmote = emote;
        startedAtNanos = System.nanoTime();
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null) {
            startPosX = client.player.getX();
            startPosZ = client.player.getZ();
            hasStartPos = true;
            String hint = emote.looping ? " · Press B or move to stop" : "";
            client.player.sendOverlayMessage(Component.literal("Emote: " + emote.label + hint));
        } else {
            hasStartPos = false;
        }
    }

    public static void stop() {
        if (activeEmote == null) return;
        activeEmote = null;
        startedAtNanos = 0L;
        hasStartPos = false;
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.empty());
        }
    }

    public static void tick(Minecraft client) {
        Emote emote = activeEmote;
        if (emote == null) return;
        if (client == null || client.player == null || client.level == null) {
            activeEmote = null;
            hasStartPos = false;
            return;
        }
        float elapsed = elapsedSeconds();
        if (!emote.looping && elapsed >= emote.durationSeconds) {
            activeEmote = null;
            hasStartPos = false;
            return;
        }
        if (emote == Emote.REST && hasStartPos && elapsed > 0.25f) {
            double dx = client.player.getX() - startPosX;
            double dz = client.player.getZ() - startPosZ;
            if (dx * dx + dz * dz > 0.04 || client.options.keyJump.isDown()) {
                stop();
            }
        }
    }

    public static float elapsedSeconds() {
        if (activeEmote == null || startedAtNanos == 0L) return 0.0f;
        return Math.max(0.0f, (System.nanoTime() - startedAtNanos) / 1_000_000_000.0f);
    }

    private static boolean isLocalPlayer(AvatarRenderState state) {
        if (state == null || activeEmote == null) return false;
        Minecraft client = Minecraft.getInstance();
        return client != null && client.player != null && client.player.getId() == state.id;
    }

    public static void applyModelPose(PlayerModel model, AvatarRenderState state) {
        if (!isLocalPlayer(state)) return;
        Emote emote = activeEmote;
        if (emote == null) return;
        float t = elapsedSeconds();
        float blend = Mth.clamp(t / 0.16f, 0.0f, 1.0f);
        if (!emote.looping) {
            float out = Mth.clamp((emote.durationSeconds - t) / 0.22f, 0.0f, 1.0f);
            blend = Math.min(blend, out);
        }

        switch (emote) {
            case WAVE -> {
                float wave = Mth.sin(t * 9.5f);
                model.rightArm.xRot = Mth.lerp(blend, model.rightArm.xRot, -2.65f);
                model.rightArm.yRot = Mth.lerp(blend, model.rightArm.yRot, -0.18f);
                model.rightArm.zRot = Mth.lerp(blend, model.rightArm.zRot, -0.22f + wave * 0.44f);
                model.leftArm.xRot = Mth.lerp(blend, model.leftArm.xRot, 0.10f);
                model.leftArm.zRot = Mth.lerp(blend, model.leftArm.zRot, -0.16f);
                model.head.zRot = Mth.lerp(blend, model.head.zRot, wave * 0.09f);
                model.body.zRot = Mth.lerp(blend, model.body.zRot, wave * 0.04f);
            }
            case HI -> {
                float nod = Mth.sin(t * 6.0f);
                model.rightArm.xRot = Mth.lerp(blend, model.rightArm.xRot, -2.35f + nod * 0.18f);
                model.rightArm.yRot = Mth.lerp(blend, model.rightArm.yRot, 0.22f);
                model.rightArm.zRot = Mth.lerp(blend, model.rightArm.zRot, 0.28f + nod * 0.22f);
                model.leftArm.xRot = Mth.lerp(blend, model.leftArm.xRot, -0.55f);
                model.leftArm.zRot = Mth.lerp(blend, model.leftArm.zRot, -0.30f);
                model.head.xRot = Mth.lerp(blend, model.head.xRot, nod * 0.14f);
            }
            case BACKFLIP -> {
                float p = Mth.clamp(t / emote.durationSeconds, 0.0f, 1.0f);
                if (p < 0.18f) {
                    float c = p / 0.18f;
                    model.body.xRot = 0.28f * c;
                    model.rightLeg.xRot = -0.38f * c;
                    model.leftLeg.xRot = -0.38f * c;
                    model.rightArm.xRot = 0.70f * c;
                    model.leftArm.xRot = 0.70f * c;
                } else if (p < 0.84f) {
                    float tuck = Mth.sin(((p - 0.18f) / 0.66f) * (float) Math.PI);
                    model.rightLeg.xRot = -1.25f * tuck;
                    model.leftLeg.xRot = -1.25f * tuck;
                    model.rightArm.xRot = -1.45f * tuck;
                    model.leftArm.xRot = -1.45f * tuck;
                    model.rightArm.zRot = 0.35f * tuck;
                    model.leftArm.zRot = -0.35f * tuck;
                    model.head.xRot = -0.40f * tuck;
                } else {
                    float land = 1.0f - (p - 0.84f) / 0.16f;
                    model.body.xRot = 0.22f * land;
                    model.rightLeg.xRot = -0.28f * land;
                    model.leftLeg.xRot = -0.28f * land;
                    model.rightArm.zRot = 0.35f * land;
                    model.leftArm.zRot = -0.35f * land;
                }
            }
            case SALUTE -> {
                model.rightArm.xRot = Mth.lerp(blend, model.rightArm.xRot, -2.05f);
                model.rightArm.yRot = Mth.lerp(blend, model.rightArm.yRot, -0.58f);
                model.rightArm.zRot = Mth.lerp(blend, model.rightArm.zRot, 0.14f);
                model.leftArm.xRot = Mth.lerp(blend, model.leftArm.xRot, 0.0f);
                model.leftArm.yRot = Mth.lerp(blend, model.leftArm.yRot, 0.0f);
                model.leftArm.zRot = Mth.lerp(blend, model.leftArm.zRot, -0.04f);
                model.body.xRot = Mth.lerp(blend, model.body.xRot, 0.0f);
                model.head.xRot = Mth.lerp(blend, model.head.xRot, -0.06f);
            }
            case RUN -> {
                float swing = Mth.sin(t * 14.0f);
                model.rightArm.xRot = Mth.lerp(blend, model.rightArm.xRot, -swing * 1.15f);
                model.leftArm.xRot = Mth.lerp(blend, model.leftArm.xRot, swing * 1.15f);
                model.rightArm.zRot = Mth.lerp(blend, model.rightArm.zRot, 0.12f);
                model.leftArm.zRot = Mth.lerp(blend, model.leftArm.zRot, -0.12f);
                model.rightLeg.xRot = Mth.lerp(blend, model.rightLeg.xRot, swing * 1.05f);
                model.leftLeg.xRot = Mth.lerp(blend, model.leftLeg.xRot, -swing * 1.05f);
                model.body.xRot = Mth.lerp(blend, model.body.xRot, 0.22f);
                model.head.xRot = Mth.lerp(blend, model.head.xRot, -0.10f);
            }
            case REST -> {
                float breathe = Mth.sin(t * 1.8f);
                model.rightLeg.xRot = Mth.lerp(blend, model.rightLeg.xRot, -1.42f);
                model.leftLeg.xRot = Mth.lerp(blend, model.leftLeg.xRot, -1.42f);
                model.rightLeg.yRot = Mth.lerp(blend, model.rightLeg.yRot, -0.18f);
                model.leftLeg.yRot = Mth.lerp(blend, model.leftLeg.yRot, 0.18f);
                model.body.xRot = Mth.lerp(blend, model.body.xRot, -0.14f + breathe * 0.025f);
                model.rightArm.xRot = Mth.lerp(blend, model.rightArm.xRot, 0.30f);
                model.leftArm.xRot = Mth.lerp(blend, model.leftArm.xRot, 0.30f);
                model.rightArm.zRot = Mth.lerp(blend, model.rightArm.zRot, 0.22f);
                model.leftArm.zRot = Mth.lerp(blend, model.leftArm.zRot, -0.22f);
                model.head.xRot = Mth.lerp(blend, model.head.xRot, 0.06f + breathe * 0.03f);
            }
        }
    }

    public static void applyBodyTransform(AvatarRenderState state, PoseStack poseStack) {
        if (!isLocalPlayer(state)) return;
        Emote emote = activeEmote;
        if (emote == null) return;
        float t = elapsedSeconds();

        if (emote == Emote.BACKFLIP) {
            float p = Mth.clamp(t / emote.durationSeconds, 0.0f, 1.0f);
            if (p > 0.12f && p < 0.88f) {
                float arc = (p - 0.12f) / 0.76f;
                float eased = arc * arc * (3.0f - 2.0f * arc);
                float lift = Mth.sin(arc * (float) Math.PI) * 0.85f;
                poseStack.translate(0.0f, lift + 0.9f, 0.0f);
                poseStack.mulPose(Axis.XP.rotationDegrees(-360.0f * eased));
                poseStack.translate(0.0f, -0.9f, 0.0f);
            }
        } else if (emote == Emote.REST) {
            float blend = Mth.clamp(t / 0.20f, 0.0f, 1.0f);
            poseStack.translate(0.0f, -0.56f * blend, 0.0f);
        } else if (emote == Emote.RUN) {
            float bounce = Math.abs(Mth.sin(t * 14.0f)) * 0.07f;
            float blend = Mth.clamp(t / 0.16f, 0.0f, 1.0f);
            poseStack.translate(0.0f, bounce * blend, 0.0f);
        }
    }
}
