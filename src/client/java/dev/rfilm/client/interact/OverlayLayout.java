package dev.rfilm.client.interact;

/// Layout of the in-world screen overlay in normalized screen coordinates (u to the right, v upwards, both 0..1).
/// Shared by the renderer and the click handling so they always agree.
public final class OverlayLayout {
    /// Height of the control strip along the bottom edge.
    public static final double STRIP_TOP = 0.16;
    /// Play/pause button: left end of the strip.
    public static final double PLAY_RIGHT = 0.11;
    /// Settings button: right end of the strip.
    public static final double SETTINGS_LEFT = 0.89;
    /// Timeline bar.
    public static final double TIMELINE_LEFT = 0.15;
    public static final double TIMELINE_RIGHT = 0.85;
    public static final double TIMELINE_BOTTOM = 0.06;
    public static final double TIMELINE_TOP = 0.10;

    public enum Region {
        PLAY,
        SETTINGS,
        TIMELINE,
        SCREEN
    }

    private OverlayLayout() {
    }

    public static Region regionAt(double u, double v) {
        if (v >= 0 && v <= STRIP_TOP && u >= 0 && u <= 1) {
            if (u <= PLAY_RIGHT) {
                return Region.PLAY;
            }
            if (u >= SETTINGS_LEFT) {
                return Region.SETTINGS;
            }
            return Region.TIMELINE;
        }
        return Region.SCREEN;
    }

    /// Fraction (0..1) of the timeline at horizontal position u.
    public static double timelineFraction(double u) {
        return Math.clamp((u - TIMELINE_LEFT) / (TIMELINE_RIGHT - TIMELINE_LEFT), 0.0, 1.0);
    }
}
