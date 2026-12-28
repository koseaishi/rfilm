package dev.rfilm.network;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.ScreenResolver;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.item.RemoteData;
import dev.rfilm.item.RemoteItem;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.util.ServerClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class ScreenControl {
    private ScreenControl() {
    }

    public enum Result {
        OK,
        NO_SCREEN,
        NO_ACCESS,
        INVALID,
        NO_ROOM
    }

    public static boolean canControl(ServerPlayer player, ScreenBlockEntity screen) {
        Level level = screen.getLevel();
        if (level == null || player.level() != level) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        ScreenRect rect = screen.screenRect();
        double direct = rect != null ? rect.distanceTo(eye) : Vec3.atCenterOf(screen.getBlockPos()).distanceTo(eye);
        if (direct <= RfilmConstants.DIRECT_CONTROL_RANGE) {
            return true;
        }
        GlobalPos target = GlobalPos.of(level.dimension(), screen.getBlockPos());
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof RemoteItem) {
                RemoteData data = RemoteItem.data(stack);
                if (data.boundScreen().map(target::equals).orElse(false)
                    && Vec3.atCenterOf(screen.getBlockPos()).distanceTo(eye) <= RfilmConstants.REMOTE_RANGE) {
                    return true;
                }
            }
        }
        return false;
    }

    private static @Nullable ScreenBlockEntity resolve(ServerPlayer player, BlockPos pos) {
        if (!player.level().isLoaded(pos)) {
            return null;
        }
        return ScreenResolver.findScreen(player.level(), pos);
    }

    public static Result apply(ServerPlayer player, BlockPos pos, RfilmPayloads.Action action, long value) {
        ScreenBlockEntity screen = resolve(player, pos);
        if (screen == null) {
            return Result.NO_SCREEN;
        }
        if (!canControl(player, screen)) {
            return Result.NO_ACCESS;
        }
        long now = ServerClock.nowMs();
        PlaybackState state = screen.playback();
        switch (action) {
            case PLAY, PAUSE, SEEK, STOP, VOLUME, LOOP -> {
                PlaybackState next = transform(state, action, value, now);
                if (!next.equals(state)) {
                    screen.setPlayback(next);
                }
            }
            case TOGGLE_ORIENTATION -> {
                BlockState blockState = screen.getBlockState();
                if (!(blockState.getBlock() instanceof RtvBlock rtv)) {
                    return Result.INVALID;
                }
                if (!rtv.toggleOrientation(player.level(), screen.getBlockPos())) {
                    player.sendOverlayMessage(Component.translatable("message.rfilm.rtv.no_room"));
                    return Result.NO_ROOM;
                }
            }
            case UNLINK_SPEAKERS -> {
                for (BlockPos speakerPos : screen.speakers()) {
                    if (player.level().getBlockEntity(speakerPos) instanceof SpeakerBlockEntity speaker) {
                        speaker.setLinkedScreen(null);
                    }
                }
                screen.clearSpeakers();
            }
        }
        return Result.OK;
    }

    /// Shared by the server and by clients predicting the outcome of their own requests.
    public static PlaybackState transform(PlaybackState state, RfilmPayloads.Action action, long value, long now) {
        return switch (action) {
            case PLAY -> state.play(now);
            case PAUSE -> state.pause(now);
            case SEEK -> state.seek(value, now);
            case STOP -> state.stop();
            case VOLUME -> state.withVolume(value / 100.0F);
            case LOOP -> state.withLoop(value != 0, now);
            default -> state;
        };
    }

    /// Anyone near the screen may report, not only those allowed to control it: it is their own playback being waited for.
    public static void readyToPlay(ServerPlayer player, BlockPos pos, long waitStartMs) {
        if (player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof ScreenBlockEntity screen) {
            screen.markReady(player, waitStartMs);
        }
    }

    public static Result setMedia(ServerPlayer player, BlockPos pos, MediaSource source) {
        ScreenBlockEntity screen = resolve(player, pos);
        if (screen == null) {
            return Result.NO_SCREEN;
        }
        if (!canControl(player, screen)) {
            return Result.NO_ACCESS;
        }
        if (!source.isValid()) {
            return Result.INVALID;
        }
        screen.setMedia(source);
        return Result.OK;
    }
}
