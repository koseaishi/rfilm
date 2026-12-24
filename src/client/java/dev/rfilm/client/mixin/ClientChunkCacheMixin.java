package dev.rfilm.client.mixin;

import dev.rfilm.client.projection.ProjectorTracker;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Light settles after the block change that caused it, so it needs its own notification.
@Mixin(ClientChunkCache.class)
abstract class ClientChunkCacheMixin {
    @Shadow
    @Final
    private ClientLevel level;

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void rfilm$onLightUpdate(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        ProjectorTracker.of(level).onLightChanged(pos);
    }
}
