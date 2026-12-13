package dev.rfilm.client.mixin;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.projection.ProjectionManager;
import dev.rfilm.client.projection.ProjectionQuality;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;
import java.util.List;

/// Adds the "Projections" setting (fancy/fast) to the quality section of the video settings.
@Mixin(VideoSettingsScreen.class)
abstract class VideoSettingsScreenMixin {
    @Inject(method = "qualityOptions", at = @At("RETURN"), cancellable = true)
    private static void rfilm$addProjectionOption(Options options, CallbackInfoReturnable<OptionInstance<?>[]> cir) {
        OptionInstance<?>[] vanilla = cir.getReturnValue();
        OptionInstance<?>[] withOurs = Arrays.copyOf(vanilla, vanilla.length + 1);
        withOurs[vanilla.length] = new OptionInstance<>(
            "options.rfilm.projection",
            OptionInstance.cachedConstantTooltip(Component.translatable("options.rfilm.projection.tooltip")),
            (caption, value) -> value.caption(),
            new OptionInstance.Enum<>(List.of(ProjectionQuality.values()), ProjectionQuality.CODEC),
            ClientConfig.get().projection,
            value -> {
                ClientConfig.get().projection = value;
                ClientConfig.get().save();
                ProjectionManager.invalidateAll();
            });
        cir.setReturnValue(withOurs);
    }
}
