/*
 * tidal – proprietary source-viewing license
 * maintained by graphine studios
 */
package cc.tidal.tidal;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.TntRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Client-side world overlays for damage numbers, TNT fuses, and projectile trails. */
public final class TidalCombatOverlay {
    private static final int DAMAGE_LIFETIME_TICKS = 24;
    private static final int MAX_NUMBERS_PER_ENTITY = 4;
    private static final double MAX_RENDER_DISTANCE_SQ = 64.0 * 64.0;

    private static final Map<Integer, Float> LAST_HEALTH = new HashMap<>();
    private static final Map<Integer, List<DamageNumber>> DAMAGE_NUMBERS = new HashMap<>();
    private static final Map<Object, Integer> STATE_ENTITIES = new WeakHashMap<>();
    private static final Map<Integer, Vec3> TRAIL_POSITIONS = new HashMap<>();

    private TidalCombatOverlay() {}

    static void tick(Minecraft client) {
        if (client == null || client.level == null || client.player == null) {
            reset();
            return;
        }
        TidalModule indicators = TidalModules.byId("damage_indicators");
        TidalModule trails = TidalModules.byId("projectile_trail");
        boolean showIndicators = indicators != null && indicators.enabled;
        boolean showTrails = trails != null && trails.enabled;

        if (showIndicators) {
            tickDamage(client);
        } else {
            LAST_HEALTH.clear();
            DAMAGE_NUMBERS.clear();
        }
        if (showTrails) {
            tickTrails(client);
        } else {
            TRAIL_POSITIONS.clear();
        }
    }

    private static void tickDamage(Minecraft client) {
        Set<Integer> seen = new HashSet<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == client.player) continue;
            int id = entity.getId();
            seen.add(id);
            float health = living.getHealth();
            Float previous = LAST_HEALTH.put(id, health);
            if (previous == null) continue;
            float damage = previous - health;
            if (damage > 0.01F) {
                recordDamage(id, damage);
            }
        }
        LAST_HEALTH.keySet().removeIf(id -> !seen.contains(id));
        ageDamageNumbers();
    }

    private static void recordDamage(int entityId, float damage) {
        List<DamageNumber> numbers = DAMAGE_NUMBERS.computeIfAbsent(entityId, id -> new ArrayList<>());
        numbers.add(new DamageNumber(damage));
        while (numbers.size() > MAX_NUMBERS_PER_ENTITY) numbers.remove(0);
    }

    private static void ageDamageNumbers() {
        var iterator = DAMAGE_NUMBERS.entrySet().iterator();
        while (iterator.hasNext()) {
            List<DamageNumber> numbers = iterator.next().getValue();
            for (DamageNumber number : numbers) number.age++;
            numbers.removeIf(number -> number.age > DAMAGE_LIFETIME_TICKS);
            if (numbers.isEmpty()) iterator.remove();
        }
    }

    private static void tickTrails(Minecraft client) {
        Set<Integer> seen = new HashSet<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof Projectile projectile)) continue;
            int id = entity.getId();
            seen.add(id);
            Vec3 current = projectile.position();
            Vec3 previous = TRAIL_POSITIONS.put(id, current);
            if (previous != null && previous.distanceToSqr(current) > 1.0E-4
                    && client.player != null
                    && current.distanceToSqr(client.player.position()) < 48.0 * 48.0) {
                spawnTrail(client, previous, current);
            }
        }
        TRAIL_POSITIONS.keySet().removeIf(id -> !seen.contains(id));
    }

    private static void spawnTrail(Minecraft client, Vec3 from, Vec3 to) {
        double distance = from.distanceTo(to);
        if (distance <= 0.0 || distance > 8.0) return;
        int steps = Math.max(1, Math.min(12, (int) Math.ceil(distance / 0.5)));
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            client.level.addParticle(ParticleTypes.END_ROD,
                    from.x + (to.x - from.x) * t,
                    from.y + (to.y - from.y) * t,
                    from.z + (to.z - from.z) * t,
                    0.0, 0.0, 0.0);
        }
    }

    public static void captureLiving(LivingEntityRenderState state, LivingEntity entity) {
        STATE_ENTITIES.put(state, entity.getId());
    }

    public static void submitLiving(LivingEntityRenderState state, PoseStack poses,
                             SubmitNodeCollector collector, CameraRenderState camera) {
        TidalModule module = TidalModules.byId("damage_indicators");
        if (module == null || !module.enabled) return;
        if (state.isInvisible || state.distanceToCameraSq > MAX_RENDER_DISTANCE_SQ) return;
        Integer entityId = STATE_ENTITIES.get(state);
        if (entityId == null) return;
        List<DamageNumber> numbers = DAMAGE_NUMBERS.get(entityId);
        if (numbers == null || numbers.isEmpty()) return;
        double base = state.boundingBoxHeight + 0.35;
        for (int i = 0; i < numbers.size(); i++) {
            DamageNumber number = numbers.get(i);
            float rise = Math.min(0.9F, number.age * 0.035F);
            Component label = Component.literal(formatDamage(number.value))
                    .withStyle(ChatFormatting.RED);
            collector.submitNameTag(poses,
                    new Vec3(0.0, base + rise + i * 0.22, 0.0), 0, label, false,
                    0x40000000, camera);
        }
    }

    public static void submitTnt(TntRenderState state, PoseStack poses,
                          SubmitNodeCollector collector, CameraRenderState camera) {
        TidalModule module = TidalModules.byId("tnt_countdown");
        if (module == null || !module.enabled) return;
        if (state.distanceToCameraSq > MAX_RENDER_DISTANCE_SQ) return;
        float remaining = state.fuseRemainingInTicks;
        if (remaining <= 0.0F) return;
        float seconds = remaining / 20.0F;
        Component label = Component.literal(String.format(Locale.ROOT, "%.1fs", seconds))
                .withStyle(seconds <= 1.0F ? ChatFormatting.RED : ChatFormatting.YELLOW);
        collector.submitNameTag(poses, new Vec3(0.0, 1.15, 0.0), 0, label, false,
                0x40000000, camera);
    }

    private static String formatDamage(float damage) {
        if (damage >= 10.0F) return String.format(Locale.ROOT, "%.0f", damage);
        return String.format(Locale.ROOT, "%.1f", damage);
    }

    private static void reset() {
        LAST_HEALTH.clear();
        DAMAGE_NUMBERS.clear();
        STATE_ENTITIES.clear();
        TRAIL_POSITIONS.clear();
    }

    private static final class DamageNumber {
        final float value;
        int age;

        DamageNumber(float value) {
            this.value = value;
        }
    }
}
