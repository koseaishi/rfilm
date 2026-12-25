package dev.rfilm.block;

import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class TechnicolorWallTorchBlock extends RedstoneWallTorchBlock implements EntityBlock {
    public TechnicolorWallTorchBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TechnicolorTorchBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return TechnicolorTorchBlock.openColorPicker(level, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) {
            Direction away = state.getValue(FACING).getOpposite();
            TechnicolorTorchBlock.addDust(level, pos, random, new Vec3(0.27 * away.getStepX(), 0.22, 0.27 * away.getStepZ()));
        }
    }
}
