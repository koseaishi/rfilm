package dev.rfilm.client.media;

import dev.rfilm.media.MediaSource;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/// The subtitle track chosen for each media, and how much later than written it is shown (negative for earlier). Kept
/// outside [MediaPlayer], as players are discarded when out of view.
///
/// Render thread only.
public final class SubtitleChoices {
    public static final long OFFSET_STEP_MS = 100;

    private static final Map<String, String> TRACK_IDS = new HashMap<>();
    private static final Object2LongMap<String> OFFSETS = new Object2LongOpenHashMap<>();

    private SubtitleChoices() {
    }

    static @Nullable String trackId(MediaSource source) {
        return TRACK_IDS.get(source.cacheKey());
    }

    /// Also resets the offset, as the error it corrects belongs to the previous track.
    static void chooseTrack(MediaSource source, String id) {
        TRACK_IDS.put(source.cacheKey(), id);
        resetOffset(source);
    }

    public static long offsetMs(MediaSource source) {
        return OFFSETS.getLong(source.cacheKey());
    }

    public static void shift(MediaSource source, long deltaMs) {
        OFFSETS.put(source.cacheKey(), offsetMs(source) + deltaMs);
    }

    public static void resetOffset(MediaSource source) {
        OFFSETS.removeLong(source.cacheKey());
    }
}
