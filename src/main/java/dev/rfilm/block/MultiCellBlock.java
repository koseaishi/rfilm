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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public abstract class MultiCellBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /// Only the controller (the anchor cell) has a block entity, and the game creates block entities from the block
    /// state alone, so this has to be part of the state. The other cells find the controller by looking for it.
    public static final BooleanProperty CONTROLLER = BooleanProperty.create("controller");

    /// Set while the structure itself rearranges its cells, to stop the removal cascade.
    private static boolean rearranging = false;

    protected MultiCellBlock(Properties properties) {
        super(properties);
    }

    public abstract int width(BlockState state);

    public abstract int height(BlockState state);

    /// The largest width and height in any orientation, which bound how far a cell can be from its controller.
    protected abstract int maxWidth();

    protected abstract int maxHeight();

    protected abstract int depthPixels();

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CONTROLLER);
    }

    public static boolean isController(BlockState state) {
        return state.getValue(CONTROLLER);
    }

    public ScreenFrame frame(BlockState state) {
        return ScreenFrame.of(state.getValue(FACING));
    }

    /// Structures never overlap, so the first controller whose area contains `pos` is the one.
    public @Nullable BlockPos controllerOf(BlockGetter level, BlockState state, BlockPos pos) {
        if (isController(state)) {
            return pos;
        }
        ScreenFrame frame = frame(state);
        Direction facing = state.getValue(FACING);
        for (int x = 0; x < maxWidth(); x++) {
            for (int y = 0; y < maxHeight(); y++) {
                BlockPos candidate = frame.anchorFrom(pos, x, y);
                BlockState candidateState = level.getBlockState(candidate);
                if (candidateState.is(this) && isController(candidateState) && candidateState.getValue(FACING) == facing
                    && x < width(candidateState) && y < height(candidateState)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private BlockPos anchorFromPlaced(BlockState state, BlockPos placed) {
        return frame(state).anchorFrom(placed, placedCellX(state), 0);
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

    protected BlockState cellState(BlockState controllerState, BlockPos anchor, int x, int y) {
        return controllerState.setValue(CONTROLLER, x == 0 && y == 0);
    }

    protected int placedCellX(BlockState state) {
        return (width(state) - 1) / 2;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction facing = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();
        BlockState state = this.defaultBlockState().setValue(FACING, facing);
        BlockPos placed = context.getClickedPos();
        BlockPos anchor = anchorFromPlaced(state, placed);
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
        return cellState(state, anchor, placedCellX(state), 0);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack itemStack) {
        super.setPlacedBy(level, pos, state, by, itemStack);
        // Runs on both sides (like doors), so the client shows the whole structure immediately instead of waiting
        // for the server to send the other cells.
        BlockPos anchor = anchorFromPlaced(state, pos);
        ScreenFrame frame = frame(state);
        for (int x = 0; x < width(state); x++) {
            for (int y = 0; y < height(state); y++) {
                BlockPos cell = frame.cell(anchor, x, y);
                if (cell.equals(pos)) {
                    continue;
                }
                level.setBlock(cell, cellState(state, anchor, x, y), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // Only the controller has loot. When another cell is broken in survival, drop the item here instead.
        if (!level.isClientSide() && !player.isCreative() && !isController(state)) {
            if (controllerOf(level, state, pos) != null) {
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
        // The removed cell's state still tells whether it was the controller. Otherwise the controller is still there.
        BlockPos controller = controllerOf(level, state, pos);
        if (controller != null) {
            removeStructure(level, state, controller);
        }
    }

    /// Doesn't use [#controllerOf] for the cells, since removing the controller first is what triggers this.
    protected void removeStructure(Level level, BlockState anyCellState, BlockPos anchor) {
        Direction facing = anyCellState.getValue(FACING);
        for (BlockPos cell : cells(anyCellState, anchor)) {
            BlockState cellState = level.getBlockState(cell);
            if (cellState.is(this) && cellState.getValue(FACING) == facing && (cell.equals(anchor) || !isController(cellState))) {
                level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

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
                    level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            level.setBlock(anchor, newControllerState, Block.UPDATE_ALL);
            ScreenFrame frame = frame(newControllerState);
            for (int x = 0; x < width(newControllerState); x++) {
                for (int y = 0; y < height(newControllerState); y++) {
                    if (x == 0 && y == 0) {
                        continue;
                    }
                    level.setBlock(frame.cell(anchor, x, y), cellState(newControllerState, anchor, x, y), Block.UPDATE_ALL);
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
