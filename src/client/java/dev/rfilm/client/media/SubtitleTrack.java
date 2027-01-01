package dev.rfilm.client.media;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;

/// Subtitles that can be shown with some media: a local file, or a WebVTT file online. `id` stays the same when the
/// media is resolved again, unlike an online track's `location`.
public record SubtitleTrack(String id, String name, boolean automatic, String location) {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL).build();

    public static SubtitleTrack ofFile(Path file) {
        String name = file.getFileName().toString();
        return new SubtitleTrack(name, name, false, file.toString());
    }

    Subtitles load() throws IOException, InterruptedException {
        if (!location.startsWith("http://") && !location.startsWith("https://")) {
            return Subtitles.load(Path.of(location));
        }
        HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create(location)).timeout(Duration.ofSeconds(20)).build(),
            HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP status " + response.statusCode());
        }
        return Subtitles.parse(response.body(), "vtt");
    }
}
