package dev.rfilm.client.datagen;

import dev.rfilm.Rfilm;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModCreativeTab;
import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/// The datagen run passes in the hand-written template's location, since the template lives outside the resources so that it
/// doesn't ship alongside the generated file.
public class RfilmLanguageProvider extends FabricLanguageProvider {
    private static final String TEMPLATE_PROPERTY = "rfilm.datagen.langTemplate";

    public RfilmLanguageProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder builder) {
        builder.addCreativeModeTab(BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(ModCreativeTab.TAB).orElseThrow(), "Redstone Film");

        builder.add(ModBlocks.RTV_SMALL, "RTV (3x2)");
        builder.add(ModBlocks.RTV_LARGE, "RTV (6x4)");
        builder.add(ModBlocks.SCREEN_PANEL, "Screen Panel");
        builder.add(ModBlocks.PROJECTOR, "Projector");
        builder.add(ModBlocks.SPEAKER_SMALL, "Small Speaker");
        builder.add(ModBlocks.SPEAKER_MEDIUM, "Medium Speaker");
        builder.add(ModBlocks.SPEAKER_LARGE, "Large Speaker");
        builder.add(ModBlocks.TECHNICOLOR_TORCH, "Technicolor Torch");

        builder.add(ModItems.RHONE, "Rhone");
        builder.add(ModItems.RREMOTE, "RRemote");
        builder.add(ModItems.ZILLION_TECHNICOLOR_TORCHES, "A Zillion Technicolor Torches");

        String template = Objects.requireNonNull(System.getProperty(TEMPLATE_PROPERTY), TEMPLATE_PROPERTY + " is not set");
        try {
            builder.overwriteWith(Path.of(template));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        for (Block block : BuiltInRegistries.BLOCK) {
            if (BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Rfilm.MOD_ID)) {
                requireTranslated(builder, block.getDescriptionId());
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Rfilm.MOD_ID)) {
                requireTranslated(builder, item.getDescriptionId());
            }
        }
    }

    private static void requireTranslated(TranslationBuilder builder, String key) {
        if (!builder.has(key)) {
            throw new IllegalStateException("Missing translation for " + key);
        }
    }
}
