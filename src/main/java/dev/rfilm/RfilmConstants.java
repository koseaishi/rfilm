package dev.rfilm;

public final class RfilmConstants {
    /// Distance (blocks) at which a screen's own audio becomes silent.
    public static final double SCREEN_AUDIO_RANGE = 16.0;
    /// Maximum distance between a speaker and the screen it is linked to.
    public static final double SPEAKER_LINK_RANGE = 16.0;
    /// Maximum distance a remote can control its bound screen from.
    public static final double REMOTE_RANGE = 64.0;
    /// Maximum distance a player can control a screen directly (without a remote).
    public static final double DIRECT_CONTROL_RANGE = 12.0;
    /// Projector throw range, in blocks from the projector to the wall block.
    public static final int PROJECTOR_MIN_DISTANCE = 2;
    public static final int PROJECTOR_MAX_DISTANCE = 15;
    /// Projected image width per block of distance (16:9 image).
    public static final double PROJECTOR_WIDTH_PER_BLOCK = 0.6;
    /// Maximum size of a combined panel screen along each axis.
    public static final int PANEL_MAX_SIZE = 32;
    /// Depth of the visible surface measured from the back of the cell.
    public static final double RTV_DEPTH = 4.0 / 16.0;
    public static final double PANEL_DEPTH = 2.0 / 16.0;

    private RfilmConstants() {
    }
}
