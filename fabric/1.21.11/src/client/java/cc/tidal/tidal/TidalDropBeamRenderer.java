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
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TidalDropBeamRenderer {
    private static final float[][] UNIT_CORNERS = {
            {-1.0F, -1.0F}, {1.0F, -1.0F}, {1.0F, 1.0F}, {-1.0F, 1.0F}
    };
    private static final int RING_SEGMENTS = 16;
    private static final float[][] RING_POINTS = createRingPoints();
    private record BeamData(int color, Component label, int height) {}
    private record Candidate(int entityId, BeamData beam, double distanceSq, int rarity) {}

    private static volatile Map<Integer, BeamData> selectedBeams = Map.of();
    private static Level lastLevel;
    private static long lastScanTick = Long.MIN_VALUE;

    private TidalDropBeamRenderer() {}

    public static void tick(Minecraft client) {
        Level level = client.level;
        if (level == null || client.player == null || !isEnabled()) {
            selectedBeams = Map.of();
            lastLevel = null;
            lastScanTick = Long.MIN_VALUE;
            return;
        }
        if (level != lastLevel) {
            lastLevel = level;
            lastScanTick = Long.MIN_VALUE;
        }
        long gameTick = level.getGameTime();
        if (lastScanTick != Long.MIN_VALUE && gameTick - lastScanTick < 10) return;
        lastScanTick = gameTick;

        int maxDistance = TidalDropBeamSettings.maxDistance;
        double maxDistanceSq = (double) maxDistance * maxDistance;
        AABB bounds = client.player.getBoundingBox().inflate(maxDistance);
        Set<String> filter = parseFilter(TidalDropBeamSettings.itemFilter);
        List<Candidate> candidates = new ArrayList<>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, bounds,
                item -> !item.getItem().isEmpty())) {
            ItemStack stack = entity.getItem();
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (!passesFilter(itemId, filter)) continue;
            double distanceSq = entity.distanceToSqr(client.player);
            if (distanceSq > maxDistanceSq) continue;
            int rarity = rarityOrder(stack.getRarity());
            int height = TidalDropBeamSettings.skyMode
                    ? Math.max(1, level.getMaxY() - (int) Math.floor(entity.getY()))
                    : TidalDropBeamSettings.beamHeight;
            candidates.add(new Candidate(entity.getId(),
                    new BeamData(colorFor(stack.getRarity()),
                            createLabel(stack.getHoverName().getString(), stack.getCount()), height),
                    distanceSq, rarity));
        }

        Comparator<Candidate> priority = "RARITY".equals(TidalDropBeamSettings.priorityMode)
                ? Comparator.comparingInt(Candidate::rarity).reversed()
                        .thenComparingDouble(Candidate::distanceSq)
                : Comparator.comparingDouble(Candidate::distanceSq);
        int cap = TidalDropBeamSettings.maxBeams;
        Map<Integer, BeamData> next = new java.util.HashMap<>();
        candidates.stream().sorted(priority).limit(cap)
                .forEach(candidate -> next.put(candidate.entityId(), candidate.beam()));
        selectedBeams = Map.copyOf(next);
    }

    public static void capture(ItemEntity entity, ItemEntityRenderState state) {
        int id = entity.getId();
        ((TidalDropBeamRenderStateAccess) state).tidal$setEntityId(
                selectedBeams.containsKey(id) ? id : -1);
    }

    public static void submit(ItemEntityRenderState state, PoseStack poses,
                              SubmitNodeCollector collector, CameraRenderState camera) {
        int entityId = ((TidalDropBeamRenderStateAccess) state).tidal$getEntityId();
        if (entityId < 0) return;
        BeamData beam = selectedBeams.get(entityId);
        if (beam == null) return;

        double labelDistance = TidalDropBeamSettings.maxLabelDistance;
        if (beam.label() != null && state.distanceToCameraSq <= labelDistance * labelDistance) {
            collector.submitNameTag(poses, new Vec3(0.0, 0.65, 0.0), 0,
                    beam.label(), false, 0x40000000, state.distanceToCameraSq, camera);
        }

        int height = Math.max(1, beam.height());
        int color = beam.color();
        float size = TidalDropBeamSettings.beamSize / 100.0F;
        float coreRadius = Math.max(0.012F, size * 0.07F);
        float glowScale = TidalDropBeamSettings.glowSize / 200.0F;
        float glowRadius = Math.max(coreRadius, size * glowScale * 0.22F);
        int glowAlpha = Math.round(TidalDropBeamSettings.glowIntensity * 1.65F);
        float fadeStart = TidalDropBeamSettings.fadeStart / 100.0F;

        poses.pushPose();
        poses.translate(0.0, 0.08, 0.0);
        submitBeam(poses, collector, color, coreRadius, glowRadius, height, fadeStart,
                Math.min(190, glowAlpha));
        if (TidalDropBeamSettings.groundRing) {
            submitGroundRing(poses, collector, color,
                    Math.max(0.16F, 0.22F + size * 0.35F));
        }
        poses.popPose();
    }

    private static boolean isEnabled() {
        TidalModule module = TidalModules.byId("ddrop_beam");
        return module != null && module.enabled;
    }

    private static Component createLabel(String name, int count) {
        StringBuilder text = new StringBuilder();
        if (TidalDropBeamSettings.showName) text.append(name);
        if (TidalDropBeamSettings.showCount && count > 1) {
            if (!text.isEmpty()) text.append(' ');
            text.append('x').append(count);
        }
        return text.isEmpty() ? null : Component.literal(text.toString());
    }

    private static Set<String> parseFilter(String value) {
        Set<String> result = new HashSet<>();
        for (String token : value.toLowerCase(java.util.Locale.ROOT).split("[,\\s]+")) {
            String id = token.trim();
            if (id.isEmpty()) continue;
            result.add(id.indexOf(':') < 0 ? "minecraft:" + id : id);
        }
        return result;
    }

    private static boolean passesFilter(String itemId, Set<String> filter) {
        return switch (TidalDropBeamSettings.filterMode) {
            case "WHITELIST" -> filter.contains(itemId);
            case "BLACKLIST" -> !filter.contains(itemId);
            default -> true;
        };
    }

    private static int rarityOrder(Rarity rarity) {
        return switch (rarity) {
            case COMMON -> 0;
            case UNCOMMON -> 1;
            case RARE -> 2;
            case EPIC -> 3;
        };
    }

    private static int colorFor(Rarity rarity) {
        int tier = rarityOrder(rarity);
        return switch (TidalDropBeamSettings.colorScheme) {
            case "TIDAL" -> switch (tier) {
                case 0 -> 0x72D8C4;
                case 1 -> 0x43B8E8;
                case 2 -> 0x8B76FF;
                default -> 0xFF79B4;
            };
            case "MONOCHROME" -> 0xE2E8F0;
            case "CUSTOM" -> switch (tier) {
                case 0 -> TidalDropBeamSettings.commonColor;
                case 1 -> TidalDropBeamSettings.uncommonColor;
                case 2 -> TidalDropBeamSettings.rareColor;
                default -> TidalDropBeamSettings.epicColor;
            };
            default -> switch (tier) {
                case 0 -> 0xC8D2DF;
                case 1 -> 0x55FF55;
                case 2 -> 0x5555FF;
                default -> 0xAA00AA;
            };
        };
    }

    private static void submitBeam(PoseStack poses, SubmitNodeCollector collector, int color,
                                   float coreRadius, float glowRadius, int height,
                                   float fadeStart, int glowAlpha) {
        collector.submitCustomGeometry(poses,
                RenderTypes.entityTranslucent(TidalBeamTexture.get()),
                (pose, consumer) -> drawBeam(pose, consumer, color, coreRadius, glowRadius,
                        height, fadeStart, glowAlpha));
    }

    private static void drawBeam(Pose pose, VertexConsumer consumer, int color,
                                 float coreRadius, float glowRadius, int height,
                                 float fadeStart, int glowAlpha) {
        if (glowAlpha > 0) {
            drawBeamLayer(pose, consumer, color, glowRadius, height, fadeStart, glowAlpha);
        }
        drawBeamLayer(pose, consumer, color, coreRadius, height, fadeStart, 245);
    }

    private static void drawBeamLayer(Pose pose, VertexConsumer consumer, int color,
                                      float radius, int height, float fadeStart, int alpha) {
        float fadeY = height * Math.max(0.0F, Math.min(1.0F, fadeStart));
        int r = color >> 16 & 0xFF;
        int g = color >> 8 & 0xFF;
        int b = color & 0xFF;
        for (int side = 0; side < UNIT_CORNERS.length; side++) {
            int next = (side + 1) % UNIT_CORNERS.length;
            if (fadeY > 0.001F) {
                beamQuad(pose, consumer, UNIT_CORNERS[side][0] * radius,
                        UNIT_CORNERS[side][1] * radius,
                        UNIT_CORNERS[next][0] * radius, UNIT_CORNERS[next][1] * radius, 0, fadeY,
                        r, g, b, alpha, alpha);
            }
            if (fadeY < height - 0.001F) {
                beamQuad(pose, consumer, UNIT_CORNERS[side][0] * radius,
                        UNIT_CORNERS[side][1] * radius,
                        UNIT_CORNERS[next][0] * radius, UNIT_CORNERS[next][1] * radius,
                        fadeY, height,
                        r, g, b, alpha, 0);
            }
        }
    }

    private static void beamQuad(Pose pose, VertexConsumer consumer,
                                 float ax, float az, float bx, float bz,
                                 float bottom, float top,
                                 int red, int green, int blue, int bottomAlpha, int topAlpha) {
        float v0 = bottom / 16.0F;
        float v1 = top / 16.0F;
        vertex(pose, consumer, ax, bottom, az, 0, v0,
                red, green, blue, bottomAlpha);
        vertex(pose, consumer, bx, bottom, bz, 1, v0,
                red, green, blue, bottomAlpha);
        vertex(pose, consumer, bx, top, bz, 1, v1,
                red, green, blue, topAlpha);
        vertex(pose, consumer, ax, top, az, 0, v1,
                red, green, blue, topAlpha);
    }

    private static void vertex(Pose pose, VertexConsumer consumer, float x, float y, float z,
                               float u, float v, int red, int green, int blue, int alpha) {
        consumer.addVertex(pose, x, y, z)
                .setColor(red, green, blue, Math.max(0, Math.min(255, alpha)))
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    private static void submitGroundRing(PoseStack poses, SubmitNodeCollector collector,
                                         int color, float radius) {
        int red = color >> 16 & 0xFF;
        int green = color >> 8 & 0xFF;
        int blue = color & 0xFF;
        collector.submitCustomGeometry(poses,
                RenderTypes.entityTranslucent(TidalBeamTexture.get()),
                (pose, consumer) -> {
                    float innerRadius = radius * 0.78F;
                    for (int i = 0; i < RING_SEGMENTS; i++) {
                        float outerAx = RING_POINTS[i][0] * radius;
                        float outerAz = RING_POINTS[i][1] * radius;
                        float outerBx = RING_POINTS[i + 1][0] * radius;
                        float outerBz = RING_POINTS[i + 1][1] * radius;
                        float innerAx = RING_POINTS[i][0] * innerRadius;
                        float innerAz = RING_POINTS[i][1] * innerRadius;
                        float innerBx = RING_POINTS[i + 1][0] * innerRadius;
                        float innerBz = RING_POINTS[i + 1][1] * innerRadius;
                        vertex(pose, consumer, outerAx, 0.025F, outerAz, 0.0F, 0.0F,
                                red, green, blue, 190);
                        vertex(pose, consumer, outerBx, 0.025F, outerBz, 1.0F, 0.0F,
                                red, green, blue, 190);
                        vertex(pose, consumer, innerBx, 0.025F, innerBz, 1.0F, 1.0F,
                                red, green, blue, 190);
                        vertex(pose, consumer, innerAx, 0.025F, innerAz, 0.0F, 1.0F,
                                red, green, blue, 190);
                    }
                });
    }

    private static float[][] createRingPoints() {
        float[][] points = new float[RING_SEGMENTS + 1][2];
        for (int i = 0; i <= RING_SEGMENTS; i++) {
            double angle = i * (Math.PI * 2.0) / RING_SEGMENTS;
            points[i][0] = (float) Math.cos(angle);
            points[i][1] = (float) Math.sin(angle);
        }
        return points;
    }

}
