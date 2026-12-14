package dev.screamix.framegen.mixin;

import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import dev.screamix.framegen.client.ClientEvents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers only the runtime toggle key; the settings key has been removed with the UI. */
@Mixin(Options.class)
abstract class OptionsMixin {
    @Shadow @Final @Mutable public KeyMapping[] keyMappings;
    @Unique private boolean framegen$keysRegistered;

    @Inject(method = "load", at = @At("HEAD"))
    private void framegen$registerKeys(CallbackInfo ci) {
        if (this.framegen$keysRegistered) return;
        int count = this.keyMappings.length;
        this.keyMappings = Arrays.copyOf(this.keyMappings, count + 1);
        this.keyMappings[count] = ClientEvents.TOGGLE_KEY;
        this.framegen$keysRegistered = true;
    }
}
