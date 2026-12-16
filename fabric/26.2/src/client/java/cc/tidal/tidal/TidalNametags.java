/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.UUID;

public final class TidalNametags {
    private TidalNametags() {}

    public static Component withIconSpace(Component name) {
        return TidalNametagIconRenderer.withIconSpace(name);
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
}
