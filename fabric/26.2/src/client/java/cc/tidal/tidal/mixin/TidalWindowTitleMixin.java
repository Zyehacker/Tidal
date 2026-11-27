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

package cc.tidal.tidal.mixin;

import net.minecraft.SharedConstants;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Window.class)
public abstract class TidalWindowTitleMixin {
    @ModifyArg(
            method = "createGlfwWindow",
            at = @At(value = "INVOKE",
                    target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"),
            index = 2
    )
    private static CharSequence tidal$brandInitialTitle(CharSequence title) {
        return tidal$brandTitle(title);
    }

    @ModifyArg(
            method = "setTitle",
            at = @At(value = "INVOKE",
                    target = "Lorg/lwjgl/glfw/GLFW;glfwSetWindowTitle(JLjava/lang/CharSequence;)V"),
            index = 1
    )
    private CharSequence tidal$brandUpdatedTitle(CharSequence title) {
        return tidal$brandTitle(title);
    }

    private static CharSequence tidal$brandTitle(CharSequence vanillaTitle) {
        if (vanillaTitle == null) return null;
        String title = vanillaTitle.toString();
        if (!title.startsWith("Minecraft")) return vanillaTitle;

        String suffix = title.substring("Minecraft".length());
        if (suffix.startsWith("*")) suffix = suffix.substring(1);
        String version = SharedConstants.getCurrentVersion().name();
        String versionPrefix = " " + version;
        if (suffix.startsWith(versionPrefix)) {
            suffix = suffix.substring(versionPrefix.length());
        }
        return "Aqua Client (" + version + ")" + suffix;
    }
}
