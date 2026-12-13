package cc.tidal.tidal;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class TidalNametags {
    private static final int MAX_EFFECT_COMPONENTS = 512;
    private static final Map<EffectCacheKey, Component> EFFECT_COMPONENTS =
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<EffectCacheKey, Component> eldest) {
                    return size() > MAX_EFFECT_COMPONENTS;
                }
            };

    private record EffectCacheKey(String source, TidalSupabaseClient.NameEffect effect,
                                  long frame) {}

    private TidalNametags() {}

    public static Component withIconSpace(Component name) {
        return TidalNametagIconRenderer.withIconSpace(name);
    }

    public static Component withNameEffect(Component source, UUID playerId) {
        if (source == null || playerId == null) return source;
        TidalModule module = TidalModules.byId("username_effects");
        if (module == null || !module.enabled) return source;
        TidalSupabaseClient.NameEffect effect = TidalClient.nameEffect(playerId);
        if (effect == null) return source;

        long frame = System.currentTimeMillis() / 50;
        EffectCacheKey key = new EffectCacheKey(source.toString(), effect, frame);
        synchronized (EFFECT_COMPONENTS) {
            Component cached = EFFECT_COMPONENTS.get(key);
            if (cached != null) return cached;
            MutableComponent result = Component.literal("");
            int[] index = {0};
            int[] length = {0};
            source.getVisualOrderText().accept((position, style, codePoint) -> {
                length[0]++;
                return true;
            });
            source.getVisualOrderText().accept((position, style, codePoint) -> {
                int color = effectColor(effect, index[0]++, length[0], frame);
                result.append(Component.literal(new String(Character.toChars(codePoint)))
                        .withStyle(style.withColor(TextColor.fromRgb(color))));
                return true;
            });
            EFFECT_COMPONENTS.put(key, result);
            return result;
        }
    }

    public static Component withRankBadge(Component name, UUID playerId) {
        TidalSupabaseClient.RankBadge badge = TidalClient.rankBadge(playerId);
        if (badge == null) return name;
        TextColor color = TextColor.fromRgb(
                badge.color() == null ? 0xD0D0D0 : badge.color());
        return Component.literal("[" + badge.rankName() + "] ")
                .withStyle(Style.EMPTY.withColor(color))
                .append(name);
    }

    private static int effectColor(TidalSupabaseClient.NameEffect effect, int index,
                                   int length, long frame) {
        float phase = (frame % 100) / 100.0f;
        float progress = length <= 1 ? 0.0f : index / (float) (length - 1);
        return switch (effect) {
            case ANIMATED_GRADIENT -> mix(0x55DDF2, 0xD96BFF,
                    0.5f + 0.5f * (float) Math.sin((progress + phase) * Math.PI * 2));
            case RAINBOW -> hue(progress + phase);
            case SHIMMER -> {
                float distance = Math.abs(progress - phase);
                distance = Math.min(distance, 1.0f - distance);
                float highlight = Math.max(0.0f, 1.0f - distance / 0.18f);
                yield mix(0xAFC3D7, 0xFFFFFF, highlight);
            }
            case GLOW -> mix(0x3185D5, 0xE2F8FF,
                    0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2));
            case PULSE -> mix(0x7288FF, 0xFF9BE5,
                    0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2));
        };
    }

    private static int hue(float value) {
        float hue = value - (float) Math.floor(value);
        float scaled = hue * 6.0f;
        int sector = (int) scaled;
        float fraction = scaled - sector;
        float q = 1.0f - fraction;
        float r;
        float g;
        float b;
        switch (sector) {
            case 0 -> { r = 1; g = fraction; b = 0; }
            case 1 -> { r = q; g = 1; b = 0; }
            case 2 -> { r = 0; g = 1; b = fraction; }
            case 3 -> { r = 0; g = q; b = 1; }
            case 4 -> { r = fraction; g = 0; b = 1; }
            default -> { r = 1; g = 0; b = q; }
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8)
                | Math.round(b * 255);
    }

    private static int mix(int from, int to, float amount) {
        float bounded = Math.max(0.0f, Math.min(1.0f, amount));
        int red = Math.round(((from >>> 16) & 255)
                + (((to >>> 16) & 255) - ((from >>> 16) & 255)) * bounded);
        int green = Math.round(((from >>> 8) & 255)
                + (((to >>> 8) & 255) - ((from >>> 8) & 255)) * bounded);
        int blue = Math.round((from & 255) + ((to & 255) - (from & 255)) * bounded);
        return (red << 16) | (green << 8) | blue;
    }
}
