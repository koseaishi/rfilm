package dev.rfilm.client.datagen;

import dev.rfilm.Rfilm;
import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalItemTags;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;

import java.util.concurrent.CompletableFuture;

public class RfilmRecipeProvider extends FabricRecipeProvider {
    public RfilmRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
        return new RecipeProvider(recipes, advancements) {
            @Override
            public void buildRecipes() {
                shaped(RecipeCategory.REDSTONE, ModItems.TECHNICOLOR_TORCH)
                    .pattern("RGB")
                    .pattern(" | ")
                    .define('R', Items.STAINED_GLASS.red())
                    .define('G', Items.STAINED_GLASS.green())
                    .define('B', Items.STAINED_GLASS.blue())
                    .define('|', Items.REDSTONE_TORCH)
                    .unlockedBy(getHasName(Items.REDSTONE_TORCH), has(Items.REDSTONE_TORCH))
                    .save(output);
                shapeless(RecipeCategory.REDSTONE, ModItems.ZILLION_TECHNICOLOR_TORCHES)
                    .requires(ModItems.TECHNICOLOR_TORCH)
                    .requires(ConventionalItemTags.BLAZE_RODS)
                    .unlockedBy(getHasName(ModItems.TECHNICOLOR_TORCH), has(ModItems.TECHNICOLOR_TORCH))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SCREEN_PANEL)
                    .pattern("GGG")
                    .pattern("TTT")
                    .pattern("IRI")
                    .define('G', ConventionalItemTags.GLASS_BLOCKS_COLORLESS)
                    .define('T', ModItems.ZILLION_TECHNICOLOR_TORCHES)
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('R', ConventionalItemTags.REDSTONE_DUSTS)
                    .unlockedBy(getHasName(ModItems.ZILLION_TECHNICOLOR_TORCHES), has(ModItems.ZILLION_TECHNICOLOR_TORCHES))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.RTV_SMALL)
                    .pattern(" I ")
                    .pattern("IPI")
                    .pattern(" R ")
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('P', ModItems.SCREEN_PANEL)
                    .define('R', ConventionalItemTags.REDSTONE_DUSTS)
                    .unlockedBy(getHasName(ModItems.SCREEN_PANEL), has(ModItems.SCREEN_PANEL))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.RTV_LARGE)
                    .pattern("SIS")
                    .pattern("IPI")
                    .pattern("SRS")
                    .define('S', ConventionalItemTags.STONES)
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('P', ModItems.SCREEN_PANEL)
                    .define('R', ConventionalItemTags.REDSTONE_DUSTS)
                    .unlockedBy(getHasName(ModItems.SCREEN_PANEL), has(ModItems.SCREEN_PANEL))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_SMALL)
                    .pattern("S S")
                    .pattern("ISI")
                    .pattern("INI")
                    .define('S', ConventionalItemTags.STONES)
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('N', Items.NOTE_BLOCK)
                    .unlockedBy(getHasName(Items.NOTE_BLOCK), has(Items.NOTE_BLOCK))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_MEDIUM)
                    .pattern("S")
                    .pattern("S")
                    .define('S', ModItems.SPEAKER_SMALL)
                    .unlockedBy(getHasName(ModItems.SPEAKER_SMALL), has(ModItems.SPEAKER_SMALL))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_LARGE)
                    .pattern("S")
                    .pattern("S")
                    .pattern("S")
                    .define('S', ModItems.SPEAKER_SMALL)
                    .unlockedBy(getHasName(ModItems.SPEAKER_SMALL), has(ModItems.SPEAKER_SMALL))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_LARGE)
                    .pattern("S")
                    .pattern("M")
                    .define('S', ModItems.SPEAKER_SMALL)
                    .define('M', ModItems.SPEAKER_MEDIUM)
                    .unlockedBy(getHasName(ModItems.SPEAKER_MEDIUM), has(ModItems.SPEAKER_MEDIUM))
                    .save(output, Rfilm.MOD_ID + ":speaker_large_small_medium");
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_LARGE)
                    .pattern("M")
                    .pattern("S")
                    .define('M', ModItems.SPEAKER_MEDIUM)
                    .define('S', ModItems.SPEAKER_SMALL)
                    .unlockedBy(getHasName(ModItems.SPEAKER_MEDIUM), has(ModItems.SPEAKER_MEDIUM))
                    .save(output, Rfilm.MOD_ID + ":speaker_large_medium_small");
                shaped(RecipeCategory.REDSTONE, ModItems.RREMOTE)
                    .pattern(" | ")
                    .pattern("SBS")
                    .pattern("SBS")
                    .define('|', Items.REDSTONE_TORCH)
                    .define('S', ConventionalItemTags.STONES)
                    .define('B', Items.STONE_BUTTON)
                    .unlockedBy(getHasName(Items.STONE_BUTTON), has(Items.STONE_BUTTON))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.PROJECTOR)
                    .pattern("IGI")
                    .pattern("ITI")
                    .pattern("ILI")
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('G', ConventionalItemTags.GLASS_BLOCKS_COLORLESS)
                    .define('T', ModItems.ZILLION_TECHNICOLOR_TORCHES)
                    .define('L', Items.REDSTONE_LAMP)
                    .unlockedBy(getHasName(ModItems.ZILLION_TECHNICOLOR_TORCHES), has(ModItems.ZILLION_TECHNICOLOR_TORCHES))
                    .save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.RHONE)
                    .pattern("IGI")
                    .pattern("ITI")
                    .pattern("IRI")
                    .define('I', ConventionalItemTags.IRON_INGOTS)
                    .define('G', ConventionalItemTags.GLASS_BLOCKS_COLORLESS)
                    .define('T', ModItems.ZILLION_TECHNICOLOR_TORCHES)
                    .define('R', ConventionalItemTags.REDSTONE_DUSTS)
                    .unlockedBy(getHasName(ModItems.ZILLION_TECHNICOLOR_TORCHES), has(ModItems.ZILLION_TECHNICOLOR_TORCHES))
                    .save(output);
            }
        };
    }

    @Override
    public String getName() {
        return "rfilm recipes";
    }
}
