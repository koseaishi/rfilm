package dev.rfilm.client.media;

import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import org.jspecify.annotations.Nullable;

/// The phone's personal, unsynchronised playback. Audio is not positional and plays only while the phone is open.
public final class PhoneSession {
    private static PlaybackState state = PlaybackState.EMPTY;
    private static @Nullable MediaPlayer player;
    private static boolean open;

    private PhoneSession() {
    }

    public static long clock() {
        return System.currentTimeMillis();
    }

    public static PlaybackState state() {
        return state;
    }

    public static void setState(PlaybackState newState) {
        state = newState;
    }

    public static @Nullable MediaPlayer player() {
        return player;
    }

    public static void setOpen(boolean isOpen) {
        open = isOpen;
        if (!isOpen) {
            state = state.pause(clock());
        }
    }

    static void tick(float masterVolume) {
        if (state.hasFinishedAt(clock())) {
            state = state.end();
        }
        MediaSource source = state.source();
        if (source == null) {
            close();
            return;
        }
        if (player != null && !player.source().equals(source)) {
            close();
        }
        if (player == null) {
            if (!open) {
                return;
            }
            player = new MediaPlayer(source, PhoneSession::clock, () -> false);
        }
        player.update(state, open, open, open ? masterVolume * state.volume() : 0.0F);
    }

    /// Uploads the due frame; called while the phone screen renders.
    public static void render() {
        if (player != null) {
            player.uploadFrame();
        }
    }

    public static void close() {
        if (player != null) {
            player.close();
            player = null;
        }
    }
}
