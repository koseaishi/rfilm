package dev.rfilm.client.media;

import dev.rfilm.block.entity.ScreenBlockEntity;
import org.jspecify.annotations.Nullable;

public final class ScreenClientState implements ScreenBlockEntity.ClientData {
    private @Nullable MediaPlayer player;
    long lastRenderedTick = Long.MIN_VALUE / 2;
    /// Rendered since the last tick while no player existed, so the next tick starts one.
    boolean renderRequested;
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
