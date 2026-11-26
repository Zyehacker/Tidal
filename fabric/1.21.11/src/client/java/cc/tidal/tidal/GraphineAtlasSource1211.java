package cc.tidal.tidal;

import com.mojang.blaze3d.platform.NativeImage;
import dev.tidal.graphine.core.Graphine;
import dev.tidal.graphine.draw.JsonAtlasSources;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.InputStream;

public final class GraphineAtlasSource1211 {
    private static final Identifier FONT_ATLAS =
            Identifier.fromNamespaceAndPath("tidal", "graphine/font_atlas");
    private static final Identifier ICON_ATLAS =
            Identifier.fromNamespaceAndPath("tidal", "graphine/icons_atlas");
    private static DynamicTexture fontTexture;
    private static DynamicTexture iconTexture;
    private static boolean initialized;

    private GraphineAtlasSource1211() {}

    public static void initialize() {
        if (initialized) return;
        try (InputStream fontJson = resource("font_atlas.json");
             InputStream iconJson = resource("icons_atlas.json")) {
            Graphine.INSTANCE.setGlyphs(JsonAtlasSources.INSTANCE.loadFont(fontJson));
            Graphine.INSTANCE.setIcons(JsonAtlasSources.INSTANCE.loadIcons(iconJson));
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not load Graphine atlases", exception);
        }
        upload(FONT_ATLAS, "font_atlas.png");
        upload(ICON_ATLAS, "icons_atlas.png");
        initialized = true;
    }

    public static Identifier fontAtlas() { return FONT_ATLAS; }
    public static Identifier iconAtlas() { return ICON_ATLAS; }

    public static void release() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            if (fontTexture != null) minecraft.getTextureManager().release(FONT_ATLAS);
            if (iconTexture != null) minecraft.getTextureManager().release(ICON_ATLAS);
        }
        if (fontTexture != null) fontTexture.close();
        if (iconTexture != null) iconTexture.close();
        fontTexture = null;
        iconTexture = null;
        initialized = false;
    }

    private static InputStream resource(String name) {
        InputStream input = GraphineAtlasSource1211.class.getResourceAsStream(
                "/assets/tidal/graphine/" + name);
        if (input == null) throw new IllegalStateException("Missing Graphine atlas resource " + name);
        return input;
    }

    private static void upload(Identifier id, String name) {
        try (InputStream input = resource(name)) {
            NativeImage image = NativeImage.read(input);
            DynamicTexture texture = new DynamicTexture(() -> "Graphine " + name, image);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            if (name.startsWith("font")) fontTexture = texture;
            else iconTexture = texture;
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not upload Graphine atlas " + name, exception);
        }
    }
}
