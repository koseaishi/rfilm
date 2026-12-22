package dev.rfilm.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.List;

/// The light leaves through the front and the
/// sides only: the block's occlusion shape is the slab against its back, which the light engine does not pass.
public interface LitScreen {
    BooleanProperty LIT = BlockStateProperties.LIT;
    int LIGHT_LEVEL = 15;

    static int lightOf(BlockState state) {
        return state.hasProperty(LIT) && state.getValue(LIT) ? LIGHT_LEVEL : 0;
    }

    List<BlockPos> screenCells(Level level, BlockPos controller, BlockState controllerState);
}
