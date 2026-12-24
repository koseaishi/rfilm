package dev.rfilm.client.mixin;

import dev.rfilm.client.projection.ProjectorTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin implements ProjectorTracker.Holder {
    @Unique
    private final ProjectorTracker rfilm$projectorTracker = new ProjectorTracker((ClientLevel) (Object) this);

    @Override
    public ProjectorTracker rfilm$projectorTracker() {
        return rfilm$projectorTracker;
    }

    /// Every client-side block change goes through here (from packets and from predicted placement alike), with both
    /// states.
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void rfilm$onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        rfilm$projectorTracker.onBlockChanged(pos, oldState, newState);
    }
}
