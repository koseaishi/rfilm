package dev.rfilm.client.datagen;

import dev.rfilm.block.MultiCellBlock;
import dev.rfilm.registry.ModBlocks;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBlockLootSubProvider;
import net.minecraft.advancements.predicates.StatePropertiesPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.MatchBlock;

import java.util.concurrent.CompletableFuture;

public class RfilmBlockLootProvider extends FabricBlockLootSubProvider {
    public RfilmBlockLootProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    public void generate() {
        dropSelf(ModBlocks.SCREEN_PANEL);
        dropSelf(ModBlocks.PROJECTOR);
        controllerOnly(ModBlocks.RTV_SMALL);
        controllerOnly(ModBlocks.RTV_LARGE);
        controllerOnly(ModBlocks.SPEAKER_SMALL);
        controllerOnly(ModBlocks.SPEAKER_MEDIUM);
        controllerOnly(ModBlocks.SPEAKER_LARGE);
        add(ModBlocks.TECHNICOLOR_TORCH, LootTable.lootTable().withPool(applyExplosionCondition(ModBlocks.TECHNICOLOR_TORCH, LootPool.lootPool()
            .add(LootItem.lootTableItem(ModBlocks.TECHNICOLOR_TORCH)
                .apply(CopyComponentsFunction.copyComponentsFromBlockEntity(LootContextParams.BLOCK_ENTITY).include(DataComponents.DYED_COLOR))))));
    }

    private void controllerOnly(Block block) {
        add(block, LootTable.lootTable().withPool(applyExplosionCondition(block, LootPool.lootPool()
            .add(LootItem.lootTableItem(block)
                .when(MatchBlock.blockMatches(blocks, block, StatePropertiesPredicate.Builder.properties()
                    .hasProperty(MultiCellBlock.CONTROLLER, true)))))));
    }
}
