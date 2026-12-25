package dev.rfilm.registry;

import dev.rfilm.Rfilm;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTab {
    public static final CreativeModeTab TAB = Registry.register(
        BuiltInRegistries.CREATIVE_MODE_TAB,
        Rfilm.id("rfilm"),
        FabricCreativeModeTab.builder()
            .title(Component.translatable("itemGroup.rfilm"))
            .icon(() -> new ItemStack(ModItems.RTV_SMALL))
            .displayItems((_, output) -> {
                output.accept(ModItems.RTV_SMALL);
                output.accept(ModItems.RTV_LARGE);
                output.accept(ModItems.SCREEN_PANEL);
                output.accept(ModItems.PROJECTOR);
                output.accept(ModItems.SPEAKER_SMALL);
                output.accept(ModItems.SPEAKER_MEDIUM);
                output.accept(ModItems.SPEAKER_LARGE);
                output.accept(ModItems.TECHNICOLOR_TORCH);
                output.accept(ModItems.ZILLION_TECHNICOLOR_TORCHES);
                output.accept(ModItems.RREMOTE);
                output.accept(ModItems.RHONE);
            })
            .build()
    );

    private ModCreativeTab() {
    }

    public static void init() {
    }
}
