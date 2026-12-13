package dev.rfilm.block.entity;

import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.multiblock.ProjectorGeometry;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public class ProjectorBlockEntity extends ScreenBlockEntity {
    private static final int RECOMPUTE_INTERVAL_TICKS = 10;
    // Far enough in the past to force a computation without overflowing "now - lastComputedTick".
    private static final long NEVER = Long.MIN_VALUE / 2;
    private long lastComputedTick = NEVER;
    private ProjectorGeometry.@Nullable Projection cached;

    public ProjectorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PROJECTOR, pos, state);
    }

    public ProjectorGeometry.@Nullable Projection projection() {
        if (level == null) {
            return null;
        }
        long now = level.getGameTime();
        if (now - lastComputedTick >= RECOMPUTE_INTERVAL_TICKS || now < lastComputedTick) {
            lastComputedTick = now;
            BlockState state = getBlockState();
            cached = state.hasProperty(ProjectorBlock.FACING)
                ? ProjectorGeometry.compute(level, worldPosition, state.getValue(ProjectorBlock.FACING))
                : null;
        }
        return cached;
    }

    /// Forces the projection to be recomputed on next access.
    public void invalidateProjection() {
        lastComputedTick = NEVER;
    }

    @Override
    public @Nullable ScreenRect screenRect() {
        ProjectorGeometry.Projection p = projection();
        return p == null ? null : p.rect();
    }
}
