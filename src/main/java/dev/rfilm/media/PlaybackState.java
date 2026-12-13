package dev.rfilm.media;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/// Authoritative playback state of a screen.
///
/// Playback is described by an anchor: "the video was at `anchorOffsetMs` at server wall clock time
/// `anchorWallMs`". While playing, every client derives the current position from the same anchor and its
/// own estimate of the server wall clock, so clients never drift apart and no periodic resync is necessary. The
/// state is only re-sent when it changes.
public record PlaybackState(
    @Nullable MediaSource source,
    Status status,
    long anchorOffsetMs,
    long anchorWallMs,
    float volume,
    boolean loop
) {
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

    /// The video position (ms) at the given server wall clock time.
    public long positionAt(long wallMs) {
        long pos = switch (status) {
            case PLAYING -> anchorOffsetMs + Math.max(0L, wallMs - anchorWallMs);
            case PAUSED, ENDED -> anchorOffsetMs;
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

    /// True once a non-looping playing state has run past the end of the media.
    public boolean hasFinishedAt(long wallMs) {
        long duration = durationMs();
        return status == Status.PLAYING && !loop && duration > 0L
            && anchorOffsetMs + (wallMs - anchorWallMs) >= duration;
    }

    public PlaybackState withSource(@Nullable MediaSource newSource, long wallMs) {
        return new PlaybackState(newSource, newSource == null ? Status.STOPPED : Status.PLAYING, 0L, wallMs, volume, loop);
    }

    public PlaybackState play(long wallMs) {
        if (source == null) {
            return this;
        }
        long start = status == Status.ENDED || status == Status.STOPPED ? 0L : positionAt(wallMs);
        return new PlaybackState(source, Status.PLAYING, start, wallMs, volume, loop);
    }

    public PlaybackState pause(long wallMs) {
        if (source == null || status != Status.PLAYING) {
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
        Status newStatus = status == Status.PLAYING ? Status.PLAYING : Status.PAUSED;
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
        // Re-anchor so the position stays continuous when the looping behaviour changes.
        long pos = positionAt(wallMs);
        return new PlaybackState(source, status, pos, wallMs, volume, newLoop);
    }

    public enum Status implements StringRepresentable {
        STOPPED("stopped"),
        PLAYING("playing"),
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
