package dev.rfilm.block;

import dev.rfilm.block.entity.PanelBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public final class ScreenResolver {
    private ScreenResolver() {
    }

    public static @Nullable ScreenBlockEntity findScreen(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RtvBlock rtv) {
            BlockPos controller = rtv.controllerOf(level, state, pos);
            return controller != null && level.getBlockEntity(controller) instanceof ScreenBlockEntity be ? be : null;
        }
        if (state.getBlock() instanceof PanelBlock) {
            if (!(level.getBlockEntity(pos) instanceof PanelBlockEntity panel) || !panel.isFormed()) {
                return null;
            }
            return level.getBlockEntity(panel.masterPos()) instanceof PanelBlockEntity master && master.isMaster() ? master : null;
        }
        if (level.getBlockEntity(pos) instanceof ScreenBlockEntity be && be.isActiveScreen()) {
            return be;
        }
        return null;
    }

    public static @Nullable SpeakerBlockEntity findSpeaker(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SpeakerBlock speaker) {
            BlockPos controller = speaker.controllerOf(level, state, pos);
            return controller != null && level.getBlockEntity(controller) instanceof SpeakerBlockEntity be ? be : null;
        }
        return null;
    }
}
