package dev.rfilm.media;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;
import java.util.regex.Pattern;

/// Identifies a piece of media shared by every viewer of a screen.
///
/// For [Kind#ONLINE] sources `location` is the page/stream URL (resolved client side with yt-dlp).
/// For [Kind#LOCAL] sources `location` is the lowercase hex SHA-256 of the file; every client must
/// provide a file with a matching hash.
public record MediaSource(Kind kind, String location, String title, long durationMs, long sizeBytes) {
    public static final int MAX_URL_LENGTH = 2048;
    public static final int MAX_TITLE_LENGTH = 256;
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    public static final Codec<MediaSource> CODEC = RecordCodecBuilder.create(i -> i.group(
        Kind.CODEC.fieldOf("kind").forGetter(MediaSource::kind),
        Codec.STRING.fieldOf("location").forGetter(MediaSource::location),
        Codec.STRING.optionalFieldOf("title", "").forGetter(MediaSource::title),
        Codec.LONG.optionalFieldOf("duration_ms", 0L).forGetter(MediaSource::durationMs),
        Codec.LONG.optionalFieldOf("size", 0L).forGetter(MediaSource::sizeBytes)
    ).apply(i, MediaSource::new));

    public static final StreamCodec<ByteBuf, MediaSource> STREAM_CODEC = StreamCodec.composite(
        Kind.STREAM_CODEC, MediaSource::kind,
        ByteBufCodecs.stringUtf8(MAX_URL_LENGTH), MediaSource::location,
        ByteBufCodecs.stringUtf8(MAX_TITLE_LENGTH), MediaSource::title,
        ByteBufCodecs.VAR_LONG, MediaSource::durationMs,
        ByteBufCodecs.VAR_LONG, MediaSource::sizeBytes,
        MediaSource::new
    );

    public static MediaSource online(String url, String title, long durationMs) {
        return new MediaSource(Kind.ONLINE, url.trim(), truncate(title), durationMs, 0L);
    }

    public static MediaSource local(String sha256, String fileName, long sizeBytes, long durationMs) {
        return new MediaSource(Kind.LOCAL, sha256.toLowerCase(Locale.ROOT), truncate(fileName), durationMs, sizeBytes);
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_TITLE_LENGTH ? s.substring(0, MAX_TITLE_LENGTH) : s;
    }

    /// Server-side sanity check of a client supplied source.
    public boolean isValid() {
        if (durationMs < 0 || sizeBytes < 0 || title.length() > MAX_TITLE_LENGTH) {
            return false;
        }
        return switch (kind) {
            case ONLINE -> location.length() <= MAX_URL_LENGTH
                && (location.startsWith("https://") || location.startsWith("http://"));
            case LOCAL -> SHA256.matcher(location).matches();
        };
    }

    /// A stable identity used for caching (two sources with the same key decode the same media).
    public String cacheKey() {
        return kind.getSerializedName() + ":" + location;
    }

    public enum Kind implements StringRepresentable {
        ONLINE("online"),
        LOCAL("local");

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> values()[i], Kind::ordinal);

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
