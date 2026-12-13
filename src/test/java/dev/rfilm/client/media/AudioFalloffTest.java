package dev.rfilm.client.media;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AudioFalloffTest {
    @Test
    void fullAtSourceSilentAtRange() {
        assertEquals(1.0F, AudioFalloff.gain(0, 16), 1e-6);
        assertEquals(0.0F, AudioFalloff.gain(16, 16));
        assertEquals(0.0F, AudioFalloff.gain(20, 16));
        assertEquals(0.25F, AudioFalloff.gain(8, 16), 1e-6);
    }

    @Test
    void monotonic() {
        float last = 2;
        for (double d = 0; d <= 128; d += 0.5) {
            float g = AudioFalloff.gain(d, 128);
            assertTrue(g <= last);
            last = g;
        }
    }
}
