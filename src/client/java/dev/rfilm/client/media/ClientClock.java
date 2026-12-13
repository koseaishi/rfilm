package dev.rfilm.client.media;

import dev.rfilm.network.RfilmPayloads;
import dev.rfilm.util.ServerClock;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/// The client's estimate of the server wall clock.
///
/// Several ping/pong round trips are made on join (and occasionally afterwards). The sample with the lowest round
/// trip time gives the offset `serverWall + rtt / 2 - clientMonotonic`. Between samples the estimate advances on
/// [System#nanoTime()], so changes to the client's own wall clock do not matter.
public final class ClientClock {
    private static final int SAMPLES_PER_ROUND = 5;
    private static final long RESYNC_INTERVAL_TICKS = 20L * 60 * 5;

    private static final OffsetEstimator estimator = new OffsetEstimator();
    private static int pingsToSend;
    private static long ticksSinceRound;

    private ClientClock() {
    }

    public static long serverNowMs() {
        // The integrated server runs in this JVM: read its clock directly (it also stops while the game is paused).
        if (Minecraft.getInstance().hasSingleplayerServer()) {
            return ServerClock.nowMs();
        }
        return estimator.serverNowMs(System.nanoTime());
    }

    /// Whether the server clock currently stands still (singleplayer game paused).
    public static boolean isFrozen() {
        return Minecraft.getInstance().hasSingleplayerServer() && ServerClock.isPaused();
    }

    public static boolean isSynced() {
        return estimator.hasSample();
    }

    public static void onJoin() {
        estimator.reset();
        startRound();
    }

    public static void onDisconnect() {
        estimator.reset();
        pingsToSend = 0;
    }

    private static void startRound() {
        pingsToSend = SAMPLES_PER_ROUND;
        ticksSinceRound = 0;
        estimator.startRound();
    }

    public static void tick() {
        if (!ClientPlayNetworking.canSend(RfilmPayloads.ClockPing.TYPE)) {
            return;
        }
        if (pingsToSend > 0) {
            pingsToSend--;
            ClientPlayNetworking.send(new RfilmPayloads.ClockPing(System.nanoTime()));
        }
        if (++ticksSinceRound >= RESYNC_INTERVAL_TICKS) {
            startRound();
        }
    }

    public static void onPong(RfilmPayloads.ClockPong pong) {
        estimator.addSample(pong.clientSendNanos(), System.nanoTime(), pong.serverWallMs());
    }

    /// Pure offset bookkeeping, separated for unit tests.
    public static final class OffsetEstimator {
        private long bestRttNanos = Long.MAX_VALUE;
        private long offsetMs;
        private boolean hasSample;

        public void reset() {
            hasSample = false;
            bestRttNanos = Long.MAX_VALUE;
        }

        /// A new round keeps the current offset but lets fresher samples replace it.
        public void startRound() {
            bestRttNanos = Long.MAX_VALUE;
        }

        public boolean hasSample() {
            return hasSample;
        }

        public void addSample(long sendNanos, long receiveNanos, long serverWallMs) {
            long rtt = receiveNanos - sendNanos;
            if (rtt < 0 || rtt >= bestRttNanos) {
                return;
            }
            bestRttNanos = rtt;
            long midpointMs = (sendNanos + rtt / 2) / 1_000_000L;
            offsetMs = serverWallMs - midpointMs;
            hasSample = true;
        }

        public long serverNowMs(long nowNanos) {
            if (!hasSample) {
                return System.currentTimeMillis();
            }
            return nowNanos / 1_000_000L + offsetMs;
        }
    }
}
