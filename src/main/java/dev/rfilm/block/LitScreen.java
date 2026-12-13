package dev.rfilm.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.List;

/// A screen block whose cells give off light while it shows a picture. The light leaves through the front and the
/// sides only: the block's occlusion shape is the slab against its back, which the light engine does not pass.
public interface LitScreen {
    BooleanProperty LIT = BooleanProperty.create("lit");
    int LIGHT_LEVEL = 15;

    /// Light level of a state (for `BlockBehaviour.Properties#lightLevel`).
    static int lightOf(BlockState state) {
        return state.hasProperty(LIT) && state.getValue(LIT) ? LIGHT_LEVEL : 0;
    }

    /// Every cell of the screen whose controller (the block entity holding the playback) is at `controller`.
    List<BlockPos> screenCells(Level level, BlockPos controller, BlockState controllerState);
}
