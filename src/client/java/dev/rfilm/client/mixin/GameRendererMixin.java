package dev.rfilm.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rfilm.client.render.ScreenEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    /// No block outline over a picture that is being shown (the back and edges of the screen still get one).
    @Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void rfilm$hideOutlineOverPicture(CallbackInfoReturnable<Boolean> cir) {
        if (ScreenEffects.isHoveringPicture()) {
            cir.setReturnValue(false);
        }
    }

    /// Loud large speakers shake the view, applied with the other camera effects (hurt tilt, view bobbing).
    @Inject(method = "bobHurt", at = @At("TAIL"))
    private void rfilm$speakerShake(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        ScreenEffects.applyShake(poseStack);
    }
}
