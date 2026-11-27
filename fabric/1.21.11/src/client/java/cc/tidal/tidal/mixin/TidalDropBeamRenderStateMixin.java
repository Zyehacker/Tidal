package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalDropBeamRenderStateAccess;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemEntityRenderState.class)
public abstract class TidalDropBeamRenderStateMixin implements TidalDropBeamRenderStateAccess {
    @Unique
    private int tidal$entityId = -1;

    @Override
    public int tidal$getEntityId() {
        return tidal$entityId;
    }

    @Override
    public void tidal$setEntityId(int entityId) {
        tidal$entityId = entityId;
    }
}
