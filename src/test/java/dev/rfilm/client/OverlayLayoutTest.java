package dev.rfilm.client;

import dev.rfilm.client.interact.OverlayLayout;
import dev.rfilm.client.render.TimeFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OverlayLayoutTest {
    @Test
    void regions() {
        assertEquals(OverlayLayout.Region.PLAY, OverlayLayout.regionAt(0.05, 0.08));
        assertEquals(OverlayLayout.Region.SETTINGS, OverlayLayout.regionAt(0.95, 0.08));
        assertEquals(OverlayLayout.Region.TIMELINE, OverlayLayout.regionAt(0.5, 0.08));
        assertEquals(OverlayLayout.Region.SCREEN, OverlayLayout.regionAt(0.5, 0.5));
    }

    @Test
    void timelineFraction() {
        assertEquals(0.0, OverlayLayout.timelineFraction(0.0));
        assertEquals(0.5, OverlayLayout.timelineFraction(0.5), 1e-9);
        assertEquals(1.0, OverlayLayout.timelineFraction(1.0));
    }

    @Test
    void timeFormat() {
        assertEquals("0:00", TimeFormat.format(0));
        assertEquals("1:05", TimeFormat.format(65_999));
        assertEquals("1:01:01", TimeFormat.format(3_661_000));
    }
}
