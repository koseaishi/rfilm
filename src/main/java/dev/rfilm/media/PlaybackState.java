package dev.rfilm.media;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/// Playback is described by an anchor: "the video was at `anchorOffsetMs` at server wall clock time
/// `anchorWallMs`". While playing, every client derives the current position from the same anchor and its
/// own estimate of the server wall clock, so clients never drift apart and no periodic resync is necessary. The
/// state is only re-sent when it changes.
///
/// Online media starts in [Status#WAITING] rather than playing straight away: fetching a stream takes long enough that
/// players nearby would otherwise miss its beginning. While waiting, `anchorWallMs` is the time the wait began, which
/// also identifies the wait in the clients' readiness reports.
public record PlaybackState(
    @Nullable MediaSource source,
    Status status,
    long anchorOffsetMs,
    long anchorWallMs,
    float volume,
    boolean loop
) {
    /// How long a wait for players to buffer may last before the media plays without the stragglers.
    public static final long WAIT_TIMEOUT_MS = 15_000L;
    /// Starting a little after the last player is ready gives the start time a moment to reach every client, so none of
    /// them begins late.
    private static final long START_LEAD_MS = 250L;

    public static final PlaybackState EMPTY = new PlaybackState(null, Status.STOPPED, 0L, 0L, 1.0F, false);

    public static final Codec<PlaybackState> CODEC = RecordCodecBuilder.create(i -> i.group(
        MediaSource.CODEC.optionalFieldOf("source").forGetter(s -> Optional.ofNullable(s.source())),
        Status.CODEC.optionalFieldOf("status", Status.STOPPED).forGetter(PlaybackState::status),
        Codec.LONG.optionalFieldOf("anchor_offset", 0L).forGetter(PlaybackState::anchorOffsetMs),
        Codec.LONG.optionalFieldOf("anchor_wall", 0L).forGetter(PlaybackState::anchorWallMs),
        Codec.FLOAT.optionalFieldOf("volume", 1.0F).forGetter(PlaybackState::volume),
        Codec.BOOL.optionalFieldOf("loop", false).forGetter(PlaybackState::loop)
    ).apply(i, (src, st, off, wall, vol, loop) -> new PlaybackState(src.orElse(null), st, off, wall, vol, loop)));

    public PlaybackState {
        volume = Math.clamp(volume, 0.0F, 1.0F);
        anchorOffsetMs = Math.max(0L, anchorOffsetMs);
        if (source == null) {
            status = Status.STOPPED;
        }
    }

    public long durationMs() {
        return source == null ? 0L : source.durationMs();
    }

    public long positionAt(long wallMs) {
        long pos = switch (status) {
            case PLAYING -> anchorOffsetMs + Math.max(0L, wallMs - anchorWallMs);
            case WAITING, PAUSED, ENDED -> anchorOffsetMs;
            case STOPPED -> 0L;
        };
        long duration = durationMs();
        if (duration > 0L) {
            if (status == Status.PLAYING && loop) {
                pos = pos % duration;
            } else {
                pos = Math.min(pos, duration);
            }
        }
        return pos;
    }

    public boolean hasFinishedAt(long wallMs) {
        long duration = durationMs();
        return status == Status.PLAYING && !loop && duration > 0L
            && anchorOffsetMs + (wallMs - anchorWallMs) >= duration;
    }

    /// Whether playback is running or about to, which the controls show the same way.
    public boolean isPlayingOrWaiting() {
        return status == Status.PLAYING || status == Status.WAITING;
    }

    public boolean waitExpiredAt(long wallMs) {
        return status == Status.WAITING && wallMs - anchorWallMs >= WAIT_TIMEOUT_MS;
    }

    private static Status startingStatus(MediaSource source) {
        // A local file is read from disk on every client, which is fast enough not to wait for.
        return source.kind() == MediaSource.Kind.ONLINE ? Status.WAITING : Status.PLAYING;
    }

    public PlaybackState withSource(@Nullable MediaSource newSource, long wallMs) {
        return new PlaybackState(newSource, newSource == null ? Status.STOPPED : startingStatus(newSource), 0L, wallMs, volume, loop);
    }

    public PlaybackState play(long wallMs) {
        if (source == null || status == Status.WAITING) {
            return this;
        }
        long start = status == Status.ENDED || status == Status.STOPPED ? 0L : positionAt(wallMs);
        return new PlaybackState(source, startingStatus(source), start, wallMs, volume, loop);
    }

    public PlaybackState finishWaiting(long wallMs) {
        if (status != Status.WAITING) {
            return this;
        }
        return new PlaybackState(source, Status.PLAYING, anchorOffsetMs, wallMs + START_LEAD_MS, volume, loop);
    }

    public PlaybackState pause(long wallMs) {
        if (source == null || !isPlayingOrWaiting()) {
            return this;
        }
        return new PlaybackState(source, Status.PAUSED, positionAt(wallMs), wallMs, volume, loop);
    }

    public PlaybackState seek(long positionMs, long wallMs) {
        if (source == null) {
            return this;
        }
        long duration = durationMs();
        long clamped = duration > 0L ? Math.clamp(positionMs, 0L, duration) : Math.max(0L, positionMs);
        Status newStatus = isPlayingOrWaiting() ? status : Status.PAUSED;
        return new PlaybackState(source, newStatus, clamped, wallMs, volume, loop);
    }

    public PlaybackState stop() {
        return new PlaybackState(source, Status.STOPPED, 0L, 0L, volume, loop);
    }

    public PlaybackState end() {
        return new PlaybackState(source, Status.ENDED, durationMs(), 0L, volume, loop);
    }

    public PlaybackState withVolume(float newVolume) {
        return new PlaybackState(source, status, anchorOffsetMs, anchorWallMs, newVolume, loop);
    }

    public PlaybackState withLoop(boolean newLoop, long wallMs) {
        if (status == Status.WAITING) {
            // Keeps the wait going: the players' readiness doesn't depend on looping.
            return new PlaybackState(source, status, anchorOffsetMs, anchorWallMs, volume, newLoop);
        }
        // Re-anchor so the position stays continuous when the looping behavior changes.
        long pos = positionAt(wallMs);
        return new PlaybackState(source, status, pos, wallMs, volume, newLoop);
    }

    public enum Status implements StringRepresentable {
        STOPPED("stopped"),
        PLAYING("playing"),
        WAITING("waiting"),
        PAUSED("paused"),
        ENDED("ended");

        public static final Codec<Status> CODEC = StringRepresentable.fromEnum(Status::values);
        private final String name;

        Status(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
