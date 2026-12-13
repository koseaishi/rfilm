package dev.rfilm.client.media;

import org.jspecify.annotations.Nullable;

/// What ffmpeg should read for a piece of media.
///
/// @param video   file path or URL of the video (or combined) stream
/// @param audio   file path or URL of a separate audio stream, or null to take audio from `video`
/// @param headers HTTP headers for network inputs (`-headers` format), empty for files
public record MediaInput(String video, @Nullable String audio, String headers) {
    public String audioOrVideo() {
        return audio != null ? audio : video;
    }

    public boolean isNetwork() {
        return video.startsWith("http://") || video.startsWith("https://");
    }
}
