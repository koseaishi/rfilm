package dev.rfilm;

public final class RfilmConstants {
    public static final double SCREEN_AUDIO_RANGE = 16.0;
    public static final double SPEAKER_LINK_RANGE = 16.0;
    public static final double REMOTE_RANGE = 64.0;
    public static final double DIRECT_CONTROL_RANGE = 12.0;
    /// Clients can show screens from farther away (their screen view distance setting), but waiting for players that far
    /// off would hold up those watching up close for the sake of a picture too small to follow.
    public static final double PLAY_WAIT_RANGE = 64.0;
    public static final int PROJECTOR_MIN_DISTANCE = 2;
    public static final int PROJECTOR_MAX_DISTANCE = 15;
    public static final double PROJECTOR_WIDTH_PER_BLOCK = 0.6;
    public static final int PANEL_MAX_SIZE = 32;
    public static final double RTV_DEPTH = 4.0 / 16.0;
    public static final double PANEL_DEPTH = 2.0 / 16.0;

    private RfilmConstants() {
    }
}
