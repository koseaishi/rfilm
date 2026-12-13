package dev.rfilm.client.mixin;

import com.mojang.blaze3d.audio.Library;
import dev.rfilm.client.media.OpenAlGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Tells media audio threads when the OpenAL context goes away and comes back (see [OpenAlGuard]).
@Mixin(Library.class)
abstract class LibraryMixin {
    @Inject(method = "cleanup", at = @At("HEAD"))
    private void rfilm$contextClosing(CallbackInfo ci) {
        OpenAlGuard.contextClosing();
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void rfilm$contextOpened(CallbackInfo ci) {
        OpenAlGuard.contextOpened();
    }
}
