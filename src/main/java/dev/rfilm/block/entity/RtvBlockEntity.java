package dev.rfilm.block.entity;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public class RtvBlockEntity extends ScreenBlockEntity {
    public RtvBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RTV, pos, state);
    }

    @Override
    public @Nullable ScreenRect screenRect() {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof RtvBlock rtv)) {
            return null;
        }
        return ScreenRect.ofCells(worldPosition, rtv.frame(state), rtv.width(state), rtv.height(state), RfilmConstants.RTV_DEPTH);
    }

    public boolean isPortrait() {
        BlockState state = getBlockState();
        return state.hasProperty(RtvBlock.PORTRAIT) && state.getValue(RtvBlock.PORTRAIT);
    }
}
