package dev.rfilm.block;

import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.item.RemoteItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public class SpeakerBlock extends MultiCellBlock {
    public static final int VARIANTS = 3;
    /// Which part of the speaker's model a cell shows. Only for the model: the controller is still what ties the cells
    /// together.
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, 1);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, 2);
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 1, VARIANTS);

    private static final VoxelShape SMALL_ACROSS_X = Block.box(2, 0, 0, 14, 16, 16);
    private static final VoxelShape SMALL_ACROSS_Z = Block.box(0, 0, 2, 16, 16, 14);

    public enum Size {
        SMALL(1, 1, 32.0),
        MEDIUM(1, 2, 64.0),
        LARGE(2, 3, 128.0);

        public final int width;
        public final int height;
        public final double range;

        Size(int width, int height, double range) {
            this.width = width;
            this.height = height;
            this.range = range;
        }
    }

    private final Size size;

    public SpeakerBlock(Size size, Properties properties) {
        super(properties);
        this.size = size;
        registerDefaultState(stateDefinition.any().setValue(CONTROLLER, true).setValue(PX, 0).setValue(PY, 0).setValue(VARIANT, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(PX, PY, VARIANT);
    }

    /// The variant comes from the position rather than a random source so the client's predicted placement matches
    /// the server's. The placed cell is the controller, which is the anchor, so this agrees with [#cellState].
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) {
            return null;
        }
        return state.setValue(VARIANT, variantAt(context.getClickedPos()));
    }

    /// Large speakers are stacked tiers that each pick their own variant; the art of the other sizes spans the whole
    /// speaker, so it must not mix variants.
    @Override
    protected BlockState cellState(BlockState controllerState, BlockPos anchor, int x, int y) {
        BlockState state = super.cellState(controllerState, anchor, x, y).setValue(PX, x).setValue(PY, y);
        if (size != Size.LARGE) {
            return state;
        }
        return state.setValue(VARIANT, variantAt(frame(controllerState).cell(anchor, 0, y)));
    }

    public static int variantAt(BlockPos pos) {
        return (int) Math.floorMod(Mth.getSeed(pos), (long) VARIANTS) + 1;
    }

    public Size size() {
        return size;
    }

    @Override
    public int width(BlockState state) {
        return size.width;
    }

    @Override
    public int height(BlockState state) {
        return size.height;
    }

    @Override
    protected int maxWidth() {
        return size.width;
    }

    @Override
    protected int maxHeight() {
        return size.height;
    }

    @Override
    protected int depthPixels() {
        return 16;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (size != Size.SMALL) {
            return Shapes.block();
        }
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SMALL_ACROSS_X : SMALL_ACROSS_Z;
    }

    @Override
    protected int placedCellX(BlockState state) {
        return 0;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof RemoteItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isController(state) ? new SpeakerBlockEntity(pos, state) : null;
    }
}
