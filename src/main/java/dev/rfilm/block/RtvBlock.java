package dev.rfilm.block;

import dev.rfilm.RfilmHooks;
import dev.rfilm.block.entity.RtvBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.item.RemoteItem;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

/// The size is a subclass rather than a constructor argument because the block state definition, whose offset
/// properties depend on the size, is built in [Block]'s constructor, before any field could be set.
public abstract sealed class RtvBlock extends MultiCellBlock implements LitScreen permits RtvBlock.Small, RtvBlock.Large {
    public static final EnumProperty<Orientation> ORIENTATION = EnumProperty.create("orientation", Orientation.class);

    public enum Orientation implements StringRepresentable {
        LANDSCAPE("landscape"),
        PORTRAIT("portrait");

        private final String name;

        Orientation(String name) {
            this.name = name;
        }

        public Orientation turned() {
            return this == LANDSCAPE ? PORTRAIT : LANDSCAPE;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public enum Size {
        SMALL(3, 2),
        LARGE(6, 4);

        public final int longSide;
        public final int shortSide;
        /// Which part of the TV's model a cell shows. Only for the model: the controller is still what ties the cells
        /// together. Measured along the TV's own sides so the ranges don't depend on the orientation.
        public final IntegerProperty offsetLong;
        public final IntegerProperty offsetShort;

        Size(int longSide, int shortSide) {
            this.longSide = longSide;
            this.shortSide = shortSide;
            this.offsetLong = IntegerProperty.create("offset_long", 0, longSide - 1);
            this.offsetShort = IntegerProperty.create("offset_short", 0, shortSide - 1);
        }
    }

    public static final class Small extends RtvBlock {
        public Small(Properties properties) {
            super(properties);
        }

        @Override
        public Size size() {
            return Size.SMALL;
        }
    }

    public static final class Large extends RtvBlock {
        public Large(Properties properties) {
            super(properties);
        }

        @Override
        public Size size() {
            return Size.LARGE;
        }
    }

    private RtvBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ORIENTATION, Orientation.LANDSCAPE).setValue(CONTROLLER, true)
            .setValue(size().offsetLong, 0).setValue(size().offsetShort, 0).setValue(LIT, false));
    }

    public abstract Size size();

    public static boolean isPortrait(BlockState state) {
        return state.getValue(ORIENTATION) == Orientation.PORTRAIT;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ORIENTATION, size().offsetLong, size().offsetShort, LIT);
    }

    @Override
    protected BlockState cellState(BlockState controllerState, BlockPos anchor, int x, int y) {
        boolean portrait = isPortrait(controllerState);
        return super.cellState(controllerState, anchor, x, y)
            .setValue(size().offsetLong, portrait ? y : x)
            .setValue(size().offsetShort, portrait ? x : y);
    }

    @Override
    public List<BlockPos> screenCells(Level level, BlockPos controller, BlockState controllerState) {
        return cells(controllerState, controller);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        // The small TV only touches the wall with its mount. Claiming its whole back would cull the wall around it.
        return size() == Size.SMALL ? Shapes.empty() : slabShape(state.getValue(FACING), 1);
    }

    @Override
    public int width(BlockState state) {
        return isPortrait(state) ? size().shortSide : size().longSide;
    }

    @Override
    public int height(BlockState state) {
        return isPortrait(state) ? size().longSide : size().shortSide;
    }

    @Override
    protected int maxWidth() {
        return size().longSide;
    }

    @Override
    protected int maxHeight() {
        return size().longSide;
    }

    @Override
    protected int depthPixels() {
        return 4;
    }

    public boolean toggleOrientation(Level level, BlockPos controllerPos) {
        BlockState state = level.getBlockState(controllerPos);
        if (!state.is(this) || !isController(state)) {
            return false;
        }
        BlockState rotated = state.setValue(ORIENTATION, state.getValue(ORIENTATION).turned());
        return relayout(level, controllerPos, state, rotated);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            RfilmHooks.client().useScreen(pos, hit, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof RemoteItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isController(state) ? new RtvBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.RTV, ScreenBlockEntity::serverTick);
    }
}
