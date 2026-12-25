package dev.rfilm.client.datagen;

import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.tags.ItemTags;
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
                shaped(RecipeCategory.REDSTONE, ModItems.SCREEN_PANEL, 4)
                    .pattern("IGI").pattern("GRG").pattern("IGI")
                    .define('I', Items.IRON_INGOT).define('G', Items.GLASS_PANE).define('R', Items.REDSTONE)
                    .unlockedBy(getHasName(Items.REDSTONE), has(Items.REDSTONE)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.RTV_SMALL)
                    .pattern("PPP").pattern("PCP").pattern(" I ")
                    .define('P', ModItems.SCREEN_PANEL).define('C', Items.COMPARATOR).define('I', Items.IRON_INGOT)
                    .unlockedBy(getHasName(ModItems.SCREEN_PANEL), has(ModItems.SCREEN_PANEL)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.RTV_LARGE)
                    .pattern("TT").pattern("TT")
                    .define('T', ModItems.RTV_SMALL)
                    .unlockedBy(getHasName(ModItems.RTV_SMALL), has(ModItems.RTV_SMALL)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.PROJECTOR)
                    .pattern("III").pattern("GRL").pattern("III")
                    .define('I', Items.IRON_INGOT).define('G', Items.GLASS).define('R', Items.REDSTONE_LAMP).define('L', Items.SPYGLASS)
                    .unlockedBy(getHasName(Items.REDSTONE_LAMP), has(Items.REDSTONE_LAMP)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_SMALL)
                    .pattern("PWP").pattern("WNW").pattern("PWP")
                    .define('P', ItemTags.PLANKS).define('W', ItemTags.WOOL).define('N', Items.NOTE_BLOCK)
                    .unlockedBy(getHasName(Items.NOTE_BLOCK), has(Items.NOTE_BLOCK)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_MEDIUM)
                    .pattern("S").pattern("S")
                    .define('S', ModItems.SPEAKER_SMALL)
                    .unlockedBy(getHasName(ModItems.SPEAKER_SMALL), has(ModItems.SPEAKER_SMALL)).save(output);
                shaped(RecipeCategory.REDSTONE, ModItems.SPEAKER_LARGE)
                    .pattern("MMM").pattern(" R ")
                    .define('M', ModItems.SPEAKER_MEDIUM).define('R', Items.REDSTONE_BLOCK)
                    .unlockedBy(getHasName(ModItems.SPEAKER_MEDIUM), has(ModItems.SPEAKER_MEDIUM)).save(output);
                shapeless(RecipeCategory.REDSTONE, ModItems.TECHNICOLOR_TORCH)
                    .requires(Items.REDSTONE_TORCH).requires(Items.DYE.red()).requires(Items.DYE.green()).requires(Items.DYE.blue())
                    .unlockedBy(getHasName(Items.REDSTONE_TORCH), has(Items.REDSTONE_TORCH)).save(output);
                shaped(RecipeCategory.TOOLS, ModItems.RREMOTE)
                    .pattern(" T ").pattern("BRB").pattern("BBB")
                    .define('T', Items.REDSTONE_TORCH).define('B', Items.STONE_BUTTON).define('R', Items.REDSTONE)
                    .unlockedBy(getHasName(Items.REDSTONE_TORCH), has(Items.REDSTONE_TORCH)).save(output);
                shaped(RecipeCategory.TOOLS, ModItems.RHONE)
                    .pattern("IPI").pattern("IRI").pattern("III")
                    .define('I', Items.IRON_NUGGET).define('P', ModItems.SCREEN_PANEL).define('R', Items.REDSTONE)
                    .unlockedBy(getHasName(ModItems.SCREEN_PANEL), has(ModItems.SCREEN_PANEL)).save(output);
            }
        };
    }

    @Override
    public String getName() {
        return "rfilm recipes";
    }
}
