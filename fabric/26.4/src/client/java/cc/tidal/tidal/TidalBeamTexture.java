/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class TidalBeamTexture {
    private static final Identifier ID =
            Identifier.fromNamespaceAndPath("tidal", "beam/white");
    private static TidalTextureProvider texture;

    private TidalBeamTexture() {}

    public static Identifier get() {
        if (texture == null) {
            NativeImage image = new NativeImage(1, 1, false);
            image.setPixelABGR(0, 0, 0xFFFFFFFF);
            texture = new TidalTextureProvider(() -> "Tidal beam", image);
            texture.register(ID);
        }
        return ID;
    }
}
