package dev.rfilm.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// The orientation of a flat screen made of block cells.
///
/// `normal` points from the screen towards the viewer, `right` and `up` are the viewer's right and
/// up directions while looking at the screen. Cell (x, y) is `anchor + right * x + up * y`, so the anchor is the
/// bottom-left cell as seen by the viewer. The frame always satisfies `right x up = normal`.
public record ScreenFrame(Direction normal, Direction right, Direction up) {
    public static ScreenFrame of(Direction facing) {
        return switch (facing) {
            case UP -> new ScreenFrame(Direction.UP, Direction.EAST, Direction.NORTH);
            case DOWN -> new ScreenFrame(Direction.DOWN, Direction.EAST, Direction.SOUTH);
            default -> new ScreenFrame(facing, facing.getCounterClockWise(), Direction.UP);
        };
    }

    public BlockPos cell(BlockPos anchor, int x, int y) {
        return anchor.relative(right, x).relative(up, y);
    }

    public BlockPos anchorFrom(BlockPos cell, int x, int y) {
        return cell.relative(right, -x).relative(up, -y);
    }

    /// Coordinates (x, y) of `cell` relative to `anchor` along right/up.
    public int[] coordsOf(BlockPos anchor, BlockPos cell) {
        BlockPos d = cell.subtract(anchor);
        int x = d.getX() * right.getStepX() + d.getY() * right.getStepY() + d.getZ() * right.getStepZ();
        int y = d.getX() * up.getStepX() + d.getY() * up.getStepY() + d.getZ() * up.getStepZ();
        return new int[]{x, y};
    }

    /// Whether `cell` lies in the same screen plane as `anchor`.
    public boolean isCoplanar(BlockPos anchor, BlockPos cell) {
        BlockPos d = cell.subtract(anchor);
        return d.getX() * normal.getStepX() + d.getY() * normal.getStepY() + d.getZ() * normal.getStepZ() == 0;
    }
}
