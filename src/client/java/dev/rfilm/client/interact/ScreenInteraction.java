package dev.rfilm.client.interact;

import dev.rfilm.block.ScreenResolver;
import dev.rfilm.block.entity.ProjectorBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.gui.MediaControlScreen;
import dev.rfilm.client.gui.MediaTarget;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.network.RfilmPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;

/// Any click on a projector opens the control GUI, because its picture is on a wall and cannot be clicked.
public final class ScreenInteraction {
    private static final long OVERLAY_MS = 5000;

    private static final Map<BlockPos, Long> OVERLAY_UNTIL = new HashMap<>();
    private static @Nullable BlockPos dragPos;
    private static double dragFraction;

    private ScreenInteraction() {
    }

    public static boolean isDragging() {
        return dragPos != null;
    }

    public static boolean overlayVisible(BlockPos pos) {
        if (Objects.equals(pos, dragPos)) {
            return true;
        }
        Long until = OVERLAY_UNTIL.get(pos);
        return until != null && until > overlayClockMs();
    }

    public static OptionalDouble dragPreview(BlockPos pos) {
        return Objects.equals(pos, dragPos) ? OptionalDouble.of(dragFraction) : OptionalDouble.empty();
    }

    public static void showOverlay(BlockPos pos) {
        OVERLAY_UNTIL.put(pos.immutable(), overlayClockMs() + OVERLAY_MS);
    }

    /// The overlay times out on the synced clock, which stands still while a singleplayer game is paused.
    private static long overlayClockMs() {
        return dev.rfilm.client.media.ClientClock.serverNowMs();
    }

    public static void use(BlockPos controllerPos, BlockHitResult hit, Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ScreenBlockEntity screen = ScreenResolver.findScreen(mc.level, controllerPos);
        if (screen == null) {
            return;
        }
        MediaTarget target = new MediaTarget.Block(screen.getBlockPos());
        ScreenRect rect = screen.screenRect();
        if (player.isShiftKeyDown() || rect == null || screen instanceof ProjectorBlockEntity) {
            mc.gui.setScreen(new MediaControlScreen(target));
            return;
        }
        BlockPos pos = screen.getBlockPos();
        boolean overlayWasVisible = overlayVisible(pos);
        showOverlay(pos);
        double[] uv = rect.uvOf(hit.getLocation());
        OverlayLayout.Region region = overlayWasVisible ? OverlayLayout.regionAt(uv[0], uv[1]) : OverlayLayout.Region.SCREEN;
        switch (region) {
            case PLAY, SCREEN -> togglePlayback(screen, target);
            case SETTINGS -> mc.gui.setScreen(new MediaControlScreen(target));
            case TIMELINE -> {
                if (screen.playback().durationMs() > 0) {
                    dragPos = pos.immutable();
                    dragFraction = OverlayLayout.timelineFraction(uv[0]);
                }
            }
        }
    }

    private static void togglePlayback(ScreenBlockEntity screen, MediaTarget target) {
        PlaybackState state = screen.playback();
        if (state.source() == null) {
            return;
        }
        target.control(state.status() == PlaybackState.Status.PLAYING ? RfilmPayloads.Action.PAUSE : RfilmPayloads.Action.PLAY, 0);
    }

    public static void tick(Minecraft mc) {
        if (dragPos == null) {
            return;
        }
        ScreenBlockEntity screen = mc.level == null ? null : ScreenResolver.findScreen(mc.level, dragPos);
        if (screen == null || mc.player == null || mc.gui.screen() != null) {
            dragPos = null;
            return;
        }
        ScreenRect rect = screen.screenRect();
        if (rect != null) {
            double[] uv = rect.intersect(mc.player.getEyePosition(), mc.player.getViewVector(1.0F));
            if (uv != null) {
                dragFraction = OverlayLayout.timelineFraction(uv[0]);
            }
        }
        if (!mc.options.keyUse.isDown()) {
            long duration = screen.playback().durationMs();
            long seekTo = Math.round(dragFraction * duration);
            new MediaTarget.Block(screen.getBlockPos()).control(RfilmPayloads.Action.SEEK, seekTo);
            showOverlay(dragPos);
            dragPos = null;
        }
    }

    public static long position(ScreenBlockEntity screen) {
        return screen.playback().positionAt(ClientClock.serverNowMs());
    }
}
