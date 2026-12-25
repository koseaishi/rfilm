package dev.rfilm.client.render;

import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Set;

/// Tints the flame of a technicolor torch (tint index 0 of its models) with the torch's color, darkened while it is off
/// as a redstone torch's flame is.
public final class TechnicolorTorchTint implements BlockTintSource {
    private static final float UNLIT_BRIGHTNESS = 0.35F;

    @Override
    public int color(BlockState state) {
        return tint(state, TechnicolorTorchBlockEntity.DEFAULT_COLOR);
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        int rgb = level.getBlockEntity(pos) instanceof TechnicolorTorchBlockEntity torch ? torch.color() : TechnicolorTorchBlockEntity.DEFAULT_COLOR;
        return tint(state, rgb);
    }

    @Override
    public Set<Property<?>> relevantProperties() {
        return Set.of(RedstoneTorchBlock.LIT);
    }

    private static int tint(BlockState state, int rgb) {
        int color = ARGB.opaque(rgb);
        return state.getValue(RedstoneTorchBlock.LIT) ? color : ARGB.scaleRGB(color, UNLIT_BRIGHTNESS);
    }
}
