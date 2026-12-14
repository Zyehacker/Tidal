/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class TidalBeamTexture {
    private static final Identifier ID =
            Identifier.fromNamespaceAndPath("tidal", "beam/white");
    private static DynamicTexture texture;

    private TidalBeamTexture() {}

    public static Identifier get() {
        if (texture == null) {
            NativeImage image = new NativeImage(1, 1, false);
            image.setPixelABGR(0, 0, 0xFFFFFFFF);
            texture = new DynamicTexture(() -> "Tidal beam", image);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
        }
        return ID;
    }
}
