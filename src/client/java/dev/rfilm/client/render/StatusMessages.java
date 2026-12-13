package dev.rfilm.client.render;

import dev.rfilm.client.media.MediaPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public final class StatusMessages {
    private StatusMessages() {
    }

    /// A message to show instead of the picture, or null when the media is playing normally.
    public static @Nullable Component forPlayer(MediaPlayer player) {
        return switch (player.status()) {
            case RESOLVING -> Component.translatable("screen.rfilm.status.loading");
            case READY -> player.texture() == null ? Component.translatable("screen.rfilm.status.buffering") : null;
            case NEEDS_LOCAL_FILE -> Component.translatable("screen.rfilm.status.needs_local_file", player.source().title());
            case MISSING_FFMPEG -> Component.translatable("screen.rfilm.status.missing_binary", "ffmpeg");
            case MISSING_YTDLP -> Component.translatable("screen.rfilm.status.missing_binary", "yt-dlp");
            case ERROR -> player.error() != null ? player.error() : Component.translatable("message.rfilm.playback_error");
        };
    }
}
