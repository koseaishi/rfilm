package dev.rfilm.registry;

import dev.rfilm.Rfilm;
import dev.rfilm.block.entity.PanelBlockEntity;
import dev.rfilm.block.entity.ProjectorBlockEntity;
import dev.rfilm.block.entity.RtvBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Set;

public final class ModBlockEntities {
    public static final BlockEntityType<RtvBlockEntity> RTV = register("rtv", RtvBlockEntity::new, ModBlocks.RTV_SMALL, ModBlocks.RTV_LARGE);
    public static final BlockEntityType<PanelBlockEntity> PANEL = register("screen_panel", PanelBlockEntity::new, ModBlocks.SCREEN_PANEL);
    public static final BlockEntityType<ProjectorBlockEntity> PROJECTOR = register("projector", ProjectorBlockEntity::new, ModBlocks.PROJECTOR);
    public static final BlockEntityType<SpeakerBlockEntity> SPEAKER = register("speaker", SpeakerBlockEntity::new,
        ModBlocks.SPEAKER_SMALL, ModBlocks.SPEAKER_MEDIUM, ModBlocks.SPEAKER_LARGE);
    public static final BlockEntityType<TechnicolorTorchBlockEntity> TECHNICOLOR_TORCH = register("technicolor_torch",
        TechnicolorTorchBlockEntity::new, ModBlocks.TECHNICOLOR_TORCH, ModBlocks.TECHNICOLOR_WALL_TORCH);

    private ModBlockEntities() {
    }

    private static <T extends BlockEntity> BlockEntityType<T> register(String name, BlockEntityType.BlockEntitySupplier<T> factory, Block... blocks) {
        return Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, Rfilm.id(name), new BlockEntityType<>(factory, Set.of(blocks)));
    }

    public static void init() {
    }
}
