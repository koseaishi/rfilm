package dev.rfilm.client.datagen;

import dev.rfilm.registry.ModBlocks;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;

import java.util.concurrent.CompletableFuture;

public class RfilmBlockTagProvider extends FabricTagsProvider.BlockTagsProvider {
    public RfilmBlockTagProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        builder(BlockTags.MINEABLE_WITH_PICKAXE)
            .add(key(ModBlocks.RTV_SMALL), key(ModBlocks.RTV_LARGE), key(ModBlocks.SCREEN_PANEL), key(ModBlocks.PROJECTOR));
        builder(BlockTags.MINEABLE_WITH_AXE)
            .add(key(ModBlocks.SPEAKER_SMALL), key(ModBlocks.SPEAKER_MEDIUM), key(ModBlocks.SPEAKER_LARGE));
    }

    private static ResourceKey<Block> key(Block block) {
        return BuiltInRegistries.BLOCK.getResourceKey(block).orElseThrow();
    }
}
