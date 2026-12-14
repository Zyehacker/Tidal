package dev.screamix.framegen.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Minimal key event handler retained after FrameGen's settings and HUD UI were removed.
 * B toggles the existing FrameGen runtime; no screen, overlay, toast, or UI callback is created.
 */
public final class ClientEvents {
    private static final KeyMapping.Category CATEGORY;
    public static final KeyMapping TOGGLE_KEY;

    private ClientEvents() {}

    public static void onClientTickEnd(Minecraft minecraft) {
        while (TOGGLE_KEY.consumeClick()) {
            FrameGenRuntime.toggle();
        }
    }

    static {
        CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("framegen", "controls")
        );
        TOGGLE_KEY = new KeyMapping(
            "key.framegen.toggle", InputConstants.Type.KEYBOARD, 66, CATEGORY
        );
    }
}
