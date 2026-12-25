package dev.rfilm.block;

import dev.rfilm.RfilmHooks;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/// A redstone torch whose flame, and the dust it gives off, can be any color.
public class TechnicolorTorchBlock extends RedstoneTorchBlock implements EntityBlock {
    public static final int LIGHT_LEVEL = 7;

    public TechnicolorTorchBlock(Properties properties) {
        super(properties);
    }

    public static int lightOf(BlockState state) {
        return state.getValue(LIT) ? LIGHT_LEVEL : 0;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TechnicolorTorchBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return openColorPicker(level, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) {
            addDust(level, pos, random, Vec3.ZERO);
        }
    }

    static InteractionResult openColorPicker(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            RfilmHooks.client().openTorchColor(pos);
        }
        return InteractionResult.SUCCESS;
    }

    static int colorAt(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TechnicolorTorchBlockEntity torch ? torch.color() : TechnicolorTorchBlockEntity.DEFAULT_COLOR;
    }

    /// Matches where vanilla redstone torches put their dust, shifted by `offset` for wall torches.
    static void addDust(Level level, BlockPos pos, RandomSource random, Vec3 offset) {
        double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.2 + offset.x;
        double y = pos.getY() + 0.7 + (random.nextDouble() - 0.5) * 0.2 + offset.y;
        double z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.2 + offset.z;
        level.addParticle(new DustParticleOptions(colorAt(level, pos), 1.0F), x, y, z, 0.0, 0.0, 0.0);
    }
}
