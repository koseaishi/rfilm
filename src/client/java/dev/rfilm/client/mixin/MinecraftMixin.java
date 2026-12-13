package dev.rfilm.client.mixin;

import dev.rfilm.client.interact.ScreenInteraction;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// While the player drags a screen's playhead, holding the use key must not keep re-using blocks or items.
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void rfilm$suppressUseWhileDragging(CallbackInfo ci) {
        if (ScreenInteraction.isDragging()) {
            ci.cancel();
        }
    }
}
