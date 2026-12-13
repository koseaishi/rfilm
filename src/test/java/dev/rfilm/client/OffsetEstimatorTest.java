package dev.rfilm.client;

import dev.rfilm.client.media.ClientClock;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OffsetEstimatorTest {
    private static final long MS = 1_000_000L;

    @Test
    void picksLowestRoundTrip() {
        ClientClock.OffsetEstimator e = new ClientClock.OffsetEstimator();
        // Server clock is client monotonic ms + 5000. A symmetric 20 ms round trip gives an exact estimate.
        e.addSample(1_000 * MS, 1_020 * MS, 1_010 + 5_000);
        assertEquals(5_000 + 2_000, e.serverNowMs(2_000 * MS));
        // A slow, asymmetric sample (200 ms, reply sent late) must be ignored.
        e.addSample(3_000 * MS, 3_200 * MS, 3_190 + 5_000);
        assertEquals(5_000 + 4_000, e.serverNowMs(4_000 * MS));
        // A faster sample replaces it.
        e.addSample(5_000 * MS, 5_004 * MS, 5_002 + 5_001);
        assertEquals(5_001 + 6_000, e.serverNowMs(6_000 * MS));
    }

    @Test
    void newRoundAcceptsFreshSamples() {
        ClientClock.OffsetEstimator e = new ClientClock.OffsetEstimator();
        e.addSample(0, 2 * MS, 1 + 100);
        e.startRound();
        e.addSample(10_000 * MS, 10_050 * MS, 10_025 + 200);
        assertEquals(200 + 20_000, e.serverNowMs(20_000 * MS));
        assertTrue(e.hasSample());
    }

    @Test
    void unsyncedFallsBackToWallClock() {
        ClientClock.OffsetEstimator e = new ClientClock.OffsetEstimator();
        long before = System.currentTimeMillis();
        long v = e.serverNowMs(0);
        assertTrue(v >= before && v <= System.currentTimeMillis());
    }
}
