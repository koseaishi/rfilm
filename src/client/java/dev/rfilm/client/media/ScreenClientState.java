package dev.rfilm.client.media;

import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.media.PlaybackState;
import org.jspecify.annotations.Nullable;

public final class ScreenClientState implements ScreenBlockEntity.ClientData {
    /// A wait that ends this soon after this client is ready was only for this client (always so in singleplayer).
    private static final long WAITING_FOR_OTHERS_AFTER_NANOS = 1_000_000_000L;

    private @Nullable MediaPlayer player;
    long lastRenderedTick = Long.MIN_VALUE / 2;
    /// Rendered since the last tick while no player existed, so the next tick starts one.
    boolean renderRequested;
    /// The wait start time of the waiting state last reported ready, so each wait is reported once.
    long readyReportedFor = Long.MIN_VALUE;
    long readyReportedAtNanos;
    public long overlayUntilMs = Long.MIN_VALUE;

    private ScreenClientState() {
    }

    public static @Nullable ScreenClientState get(ScreenBlockEntity be) {
        return be.clientData() instanceof ScreenClientState state ? state : null;
    }

    public static ScreenClientState getOrCreate(ScreenBlockEntity be) {
        ScreenClientState state = get(be);
        if (state == null) {
            state = new ScreenClientState();
            be.setClientData(state);
        }
        return state;
    }

    public boolean isWaitingForOthers(PlaybackState playback) {
        return playback.status() == PlaybackState.Status.WAITING && readyReportedFor == playback.anchorWallMs()
            && System.nanoTime() - readyReportedAtNanos > WAITING_FOR_OTHERS_AFTER_NANOS;
    }

    public @Nullable MediaPlayer player() {
        return player;
    }

    void setPlayer(MediaPlayer player) {
        stopPlayer();
        this.player = player;
    }

    void stopPlayer() {
        if (player != null) {
            player.close();
            player = null;
        }
    }

    @Override
    public void close() {
        stopPlayer();
    }
}
