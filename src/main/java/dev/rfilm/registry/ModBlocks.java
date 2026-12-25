package dev.rfilm.registry;

import dev.rfilm.Rfilm;
import dev.rfilm.block.LitScreen;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.block.TechnicolorTorchBlock;
import dev.rfilm.block.TechnicolorWallTorchBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.function.Function;

public final class ModBlocks {
    public static final Block RTV_SMALL = register("rtv_small", p -> new RtvBlock(RtvBlock.Size.SMALL, p), screenProperties());
    public static final Block RTV_LARGE = register("rtv_large", p -> new RtvBlock(RtvBlock.Size.LARGE, p), screenProperties());
    public static final Block SCREEN_PANEL = register("screen_panel", PanelBlock::new, screenProperties());
    public static final Block PROJECTOR = register("projector", ProjectorBlock::new, screenProperties().noOcclusion());
    public static final Block SPEAKER_SMALL = register("speaker_small", p -> new SpeakerBlock(SpeakerBlock.Size.SMALL, p), speakerProperties());
    public static final Block SPEAKER_MEDIUM = register("speaker_medium", p -> new SpeakerBlock(SpeakerBlock.Size.MEDIUM, p), speakerProperties());
    public static final Block SPEAKER_LARGE = register("speaker_large", p -> new SpeakerBlock(SpeakerBlock.Size.LARGE, p), speakerProperties());
    public static final Block TECHNICOLOR_TORCH = register("technicolor_torch", TechnicolorTorchBlock::new, BlockBehaviour.Properties.of()
        .noCollision().instabreak().lightLevel(TechnicolorTorchBlock::lightOf).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED));
    public static final Block TECHNICOLOR_WALL_TORCH = register("technicolor_wall_torch", TechnicolorWallTorchBlock::new,
        BlockBehaviour.Properties.ofFullCopy(TECHNICOLOR_TORCH).overrideLootTable(TECHNICOLOR_TORCH.getLootTable())
            .overrideDescription(TECHNICOLOR_TORCH.getDescriptionId()));

    private ModBlocks() {
    }

    /// Screens occlude with the slab against their back (see [dev.rfilm.block.LitScreen]), and glow while showing a picture.
    private static BlockBehaviour.Properties screenProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F).sound(BlockSoundSets.METAL)
            .lightLevel(LitScreen::lightOf);
    }

    private static BlockBehaviour.Properties speakerProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.0F).sound(BlockSoundSets.WOOD).noOcclusion();
    }

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Rfilm.id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
    }

    public static void init() {
    }
}
