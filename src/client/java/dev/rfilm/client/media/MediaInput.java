package dev.rfilm.client.media;

import org.jspecify.annotations.Nullable;

public record MediaInput(String video, @Nullable String audio, String headers) {
    public String audioOrVideo() {
        return audio != null ? audio : video;
    }

    public boolean isNetwork() {
        return video.startsWith("http://") || video.startsWith("https://");
    }
}
