package dev.rfilm.util;

/// The authoritative clock playback anchors are expressed in: the server's wall clock, minus any time a singleplayer
/// game spent paused. Excluding paused time makes every playing screen stand still while the integrated server is
/// paused and continue where it was afterwards, without having to re-anchor (and re-send) each screen's state.
public final class ServerClock {
    private static long pausedTotalMs;
    private static long pausedSinceMs = -1L;

    private ServerClock() {
    }

    public static synchronized long nowMs() {
        long wall = System.currentTimeMillis();
        long paused = pausedTotalMs + (pausedSinceMs >= 0 ? wall - pausedSinceMs : 0L);
        return wall - paused;
    }

    public static synchronized boolean isPaused() {
        return pausedSinceMs >= 0;
    }

    /// Called by the client of a singleplayer game whenever its pause state is known.
    public static synchronized void setPaused(boolean paused) {
        long wall = System.currentTimeMillis();
        if (paused && pausedSinceMs < 0) {
            pausedSinceMs = wall;
        } else if (!paused && pausedSinceMs >= 0) {
            pausedTotalMs += wall - pausedSinceMs;
            pausedSinceMs = -1L;
        }
    }
}
