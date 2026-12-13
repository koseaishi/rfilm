package dev.rfilm.block;

import dev.rfilm.multiblock.ScreenFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/// A rectangular, upright multi-block structure (RTV screens and speakers). Every cell is the same block; the
/// `px`/`py` properties store the cell's position in the structure and cell (0, 0) is the controller that
/// owns the block entity. The item places the bottom-centre cell and [#setPlacedBy] fills in the rest on both
/// the client and the server. Breaking
/// any cell removes the whole structure; only the controller has loot, so exactly one item drops.
public abstract class MultiCellBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, 5);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, 5);

    /// Set while the structure itself rearranges its cells, to stop the removal cascade.
    private static boolean rearranging = false;

    protected MultiCellBlock(Properties properties) {
        super(properties);
    }

    public abstract int width(BlockState state);

    public abstract int height(BlockState state);

    /// Thickness of the cells in pixels.
    protected abstract int depthPixels();

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PX, PY);
    }

    public static boolean isController(BlockState state) {
        return state.getValue(PX) == 0 && state.getValue(PY) == 0;
    }

    public ScreenFrame frame(BlockState state) {
        return ScreenFrame.of(state.getValue(FACING));
    }

    public BlockPos anchorOf(BlockState state, BlockPos pos) {
        return frame(state).anchorFrom(pos, state.getValue(PX), state.getValue(PY));
    }

    public List<BlockPos> cells(BlockState state, BlockPos anchor) {
        ScreenFrame frame = frame(state);
        List<BlockPos> list = new ArrayList<>();
        for (int x = 0; x < width(state); x++) {
            for (int y = 0; y < height(state); y++) {
                list.add(frame.cell(anchor, x, y));
            }
        }
        return list;
    }

    /// The cell the item places directly: bottom row, horizontally centred.
    protected int placedCellX(BlockState state) {
        return (width(state) - 1) / 2;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        BlockState state = this.defaultBlockState().setValue(FACING, facing).setValue(PY, 0);
        state = state.setValue(PX, placedCellX(state));
        BlockPos placed = context.getClickedPos();
        BlockPos anchor = anchorOf(state, placed);
        Level level = context.getLevel();
        for (BlockPos cell : cells(state, anchor)) {
            if (!level.isInsideBuildHeight(cell)) {
                return null;
            }
            if (cell.equals(placed)) {
                continue;
            }
            if (!level.getBlockState(cell).canBeReplaced()) {
                return null;
            }
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack itemStack) {
        super.setPlacedBy(level, pos, state, by, itemStack);
        // Runs on both sides (like doors), so the client shows the whole structure immediately instead of waiting
        // for the server to send the other cells.
        BlockPos anchor = anchorOf(state, pos);
        ScreenFrame frame = frame(state);
        for (int x = 0; x < width(state); x++) {
            for (int y = 0; y < height(state); y++) {
                BlockPos cell = frame.cell(anchor, x, y);
                if (cell.equals(pos)) {
                    continue;
                }
                level.setBlock(cell, state.setValue(PX, x).setValue(PY, y), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // Only the controller has loot. When another cell is broken in survival, drop the item here instead.
        if (!level.isClientSide() && !player.isCreative() && !isController(state)) {
            BlockPos controller = anchorOf(state, pos);
            if (level.getBlockState(controller).is(this)) {
                Block.popResource(level, pos, new ItemStack(this));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        if (rearranging) {
            return;
        }
        removeStructure(level, state, anchorOf(state, pos));
    }

    /// Removes every remaining cell of the structure without drops.
    protected void removeStructure(Level level, BlockState anyCellState, BlockPos anchor) {
        for (BlockPos cell : cells(anyCellState, anchor)) {
            BlockState cellState = level.getBlockState(cell);
            if (cellState.is(this) && anchorOf(cellState, cell).equals(anchor)) {
                level.setBlock(cell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    /// Replaces the structure's cells with a new layout given by `newControllerState`, keeping the controller
    /// (and its block entity) in place. Returns false, changing nothing, if the new layout does not fit.
    protected boolean relayout(Level level, BlockPos anchor, BlockState oldControllerState, BlockState newControllerState) {
        List<BlockPos> oldCells = cells(oldControllerState, anchor);
        List<BlockPos> newCells = cells(newControllerState, anchor);
        for (BlockPos cell : newCells) {
            if (oldCells.contains(cell)) {
                continue;
            }
            if (!level.isInsideBuildHeight(cell) || !level.getBlockState(cell).canBeReplaced()) {
                return false;
            }
        }
        rearranging = true;
        try {
            for (BlockPos cell : oldCells) {
                if (!cell.equals(anchor) && !newCells.contains(cell)) {
                    level.setBlock(cell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            level.setBlock(anchor, newControllerState, Block.UPDATE_ALL);
            ScreenFrame frame = frame(newControllerState);
            for (int x = 0; x < width(newControllerState); x++) {
                for (int y = 0; y < height(newControllerState); y++) {
                    if (x == 0 && y == 0) {
                        continue;
                    }
                    level.setBlock(frame.cell(anchor, x, y), newControllerState.setValue(PX, x).setValue(PY, y), Block.UPDATE_ALL);
                }
            }
        } finally {
            rearranging = false;
        }
        return true;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return slabShape(state.getValue(FACING), depthPixels());
    }

    /// A slab of the given thickness against the back of the cell (opposite the facing direction).
    public static VoxelShape slabShape(Direction facing, int d) {
        return switch (facing) {
            case NORTH -> Block.box(0, 0, 16 - d, 16, 16, 16);
            case SOUTH -> Block.box(0, 0, 0, 16, 16, d);
            case WEST -> Block.box(16 - d, 0, 0, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, d, 16, 16);
            case UP -> Block.box(0, 0, 0, 16, d, 16);
            case DOWN -> Block.box(0, 16 - d, 0, 16, 16, 16);
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }
}
