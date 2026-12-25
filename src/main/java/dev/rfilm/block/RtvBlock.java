package dev.rfilm.block;

import dev.rfilm.RfilmHooks;
import dev.rfilm.block.entity.RtvBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.item.RemoteItem;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class RtvBlock extends MultiCellBlock implements LitScreen {
    public static final BooleanProperty PORTRAIT = BooleanProperty.create("portrait");
    /// Which part of the TV's model a cell shows. Only for the model: the controller is still what ties the cells together.
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, 5);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, 5);

    public enum Size {
        SMALL(3, 2),
        LARGE(6, 4);

        public final int longSide;
        public final int shortSide;

        Size(int longSide, int shortSide) {
            this.longSide = longSide;
            this.shortSide = shortSide;
        }
    }

    private final Size size;

    public RtvBlock(Size size, Properties properties) {
        super(properties);
        this.size = size;
        registerDefaultState(stateDefinition.any().setValue(PORTRAIT, false).setValue(CONTROLLER, true).setValue(PX, 0).setValue(PY, 0).setValue(LIT, false));
    }

    public Size size() {
        return size;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PORTRAIT, PX, PY, LIT);
    }

    @Override
    protected BlockState cellState(BlockState controllerState, BlockPos anchor, int x, int y) {
        return super.cellState(controllerState, anchor, x, y).setValue(PX, x).setValue(PY, y);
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
        return size == Size.SMALL ? Shapes.empty() : slabShape(state.getValue(FACING), 1);
    }

    @Override
    public int width(BlockState state) {
        return state.getValue(PORTRAIT) ? size.shortSide : size.longSide;
    }

    @Override
    public int height(BlockState state) {
        return state.getValue(PORTRAIT) ? size.longSide : size.shortSide;
    }

    @Override
    protected int maxWidth() {
        return size.longSide;
    }

    @Override
    protected int maxHeight() {
        return size.longSide;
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
        BlockState rotated = state.setValue(PORTRAIT, !state.getValue(PORTRAIT));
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
