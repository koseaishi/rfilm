package dev.rfilm.block;

import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.item.RemoteItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

public class SpeakerBlock extends MultiCellBlock {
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
        registerDefaultState(stateDefinition.any().setValue(CONTROLLER, true));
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
        return 8;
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
