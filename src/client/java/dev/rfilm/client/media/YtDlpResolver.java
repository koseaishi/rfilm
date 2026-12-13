package dev.rfilm.client.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rfilm.Rfilm;
import dev.rfilm.client.ClientConfig;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/// Resolves online media (YouTube and anything else yt-dlp supports) into direct stream URLs ffmpeg can read.
public final class YtDlpResolver {
    private static final long CACHE_MS = TimeUnit.MINUTES.toMillis(60);
    private static final Map<String, CompletableFuture<Resolved>> CACHE = new ConcurrentHashMap<>();

    private YtDlpResolver() {
    }

    /// @param videoUrl  direct URL of the video stream (or of the combined stream)
    /// @param audioUrl  direct URL of a separate audio stream, or null when `videoUrl` carries audio too
    /// @param headers   HTTP headers ffmpeg must send, formatted for `-headers`
    /// @param subtitles subtitle track URLs (WebVTT) by language, manual tracks before automatic ones
    public record Resolved(String title, long durationMs, String videoUrl, @Nullable String audioUrl, String headers,
        int width, int height, double fps, Map<String, String> subtitles, long resolvedAtMs) {
        public boolean isFresh() {
            return System.currentTimeMillis() - resolvedAtMs < CACHE_MS;
        }
    }

    public static class ResolveException extends Exception {
        public ResolveException(String message) {
            super(message);
        }
    }

    public static CompletableFuture<Resolved> resolve(String url) {
        CompletableFuture<Resolved> cached = CACHE.get(url);
        if (cached != null && (!cached.isDone() || (!cached.isCompletedExceptionally() && cached.join().isFresh()))) {
            return cached;
        }
        CompletableFuture<Resolved> future = CompletableFuture.supplyAsync(() -> {
            try {
                return run(url);
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, MediaExecutors.IO);
        CACHE.put(url, future);
        return future;
    }

    /// Drops a cached resolution (e.g. after its stream URLs expired).
    public static void invalidate(String url) {
        CACHE.remove(url);
    }

    /// Thrown when yt-dlp would be needed but is not installed.
    public static final class MissingYtDlpException extends ResolveException {
        public MissingYtDlpException() {
            super("yt-dlp unavailable");
        }
    }

    private static final java.util.regex.Pattern DIRECT_MEDIA = java.util.regex.Pattern.compile(
        "(?i)\\.(png|jpe?g|gif|webp|bmp|tiff?|avif|mp4|m4v|webm|mkv|mov|avi|mp3|m4a|ogg|oga|opus|wav|flac|aac)$");

    /// Whether a URL points straight at a media file (by its extension), which ffmpeg can open without yt-dlp.
    public static boolean looksDirect(String url) {
        try {
            String path = java.net.URI.create(url).getPath();
            return path != null && DIRECT_MEDIA.matcher(path).find();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Resolved run(String url) throws IOException, InterruptedException, ResolveException {
        if (looksDirect(url)) {
            return direct(url);
        }
        try {
            return runYtDlp(url);
        } catch (MissingYtDlpException e) {
            throw e;
        } catch (ResolveException | IOException | RuntimeException e) {
            // Not a site yt-dlp knows: it may still be a plain media file (e.g. an image without a file extension).
            try {
                return direct(url);
            } catch (ResolveException ignored) {
                throw e;
            }
        }
    }

    /// Opens a URL directly with ffmpeg (images and plain media files).
    private static Resolved direct(String url) throws IOException, InterruptedException, ResolveException {
        Optional<Path> ffmpeg = BinaryLocator.find(BinaryLocator.Tool.FFMPEG);
        if (ffmpeg.isEmpty()) {
            throw new ResolveException("ffmpeg unavailable");
        }
        MediaProbe probe = MediaProbe.probe(ffmpeg.get(), url, "");
        if (!probe.hasVideo() && !probe.hasAudio()) {
            throw new ResolveException("not a media file: " + url);
        }
        String path = java.net.URI.create(url).getPath();
        String title = path == null || path.isEmpty() ? url : path.substring(path.lastIndexOf('/') + 1);
        return new Resolved(title.isEmpty() ? url : title, probe.durationMs(), url, null, "", probe.width(), probe.height(), probe.fps(),
            Map.of(), System.currentTimeMillis());
    }

    /// Resolution attempts when the stream URLs YouTube hands out turn out to be unusable.
    private static final int URL_ATTEMPTS = 3;
    private static final java.util.regex.Pattern CONTENT_LENGTH = java.util.regex.Pattern.compile("[?&]clen=(\\d+)");
    private static final java.net.http.HttpClient HTTP = java.net.http.HttpClient.newBuilder()
        .connectTimeout(java.time.Duration.ofSeconds(10)).followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();

    /// Runs yt-dlp, checking that the stream URLs it returns really serve the whole file. YouTube sometimes hands out
    /// URLs that only serve their first megabyte and refuse everything after it (403); ffmpeg then fails or stops early.
    /// Resolving again gives a working URL.
    private static Resolved runYtDlp(String url) throws IOException, InterruptedException, ResolveException {
        Resolved resolved = runYtDlpOnce(url);
        for (int attempt = 1; attempt < URL_ATTEMPTS && !servesWholeStreams(resolved); attempt++) {
            Rfilm.LOGGER.debug("Stream URLs for {} refuse requests past the start (attempt {}), resolving again", url, attempt);
            resolved = runYtDlpOnce(url);
        }
        return resolved;
    }

    private static boolean servesWholeStreams(Resolved resolved) throws IOException, InterruptedException {
        String audioUrl = resolved.audioUrl();
        return servesWholeFile(resolved.videoUrl(), resolved.headers())
            && (audioUrl == null || servesWholeFile(audioUrl, resolved.headers()));
    }

    /// Asks for the last kilobyte of a stream whose size the URL states (`clen`). True when that works, or when
    /// the size is unknown (nothing to check).
    static boolean servesWholeFile(String streamUrl, String headers) throws InterruptedException {
        java.util.regex.Matcher m = CONTENT_LENGTH.matcher(streamUrl);
        if (!m.find()) {
            return true;
        }
        long length = Long.parseLong(m.group(1));
        if (length <= 1) {
            return true;
        }
        try {
            java.net.http.HttpRequest.Builder request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(streamUrl))
                .timeout(java.time.Duration.ofSeconds(10))
                .header("Range", "bytes=" + Math.max(0, length - 1024) + "-" + (length - 1));
            for (String line : headers.split("\r\n")) {
                int colon = line.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                try {
                    request.header(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                } catch (IllegalArgumentException restricted) {
                    // Headers the client sets itself.
                }
            }
            int status = HTTP.send(request.build(), java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
            return status == 200 || status == 206;
        } catch (IOException | IllegalArgumentException e) {
            // Network trouble: let ffmpeg try (and report) rather than failing here.
            return true;
        }
    }

    private static Resolved runYtDlpOnce(String url) throws IOException, InterruptedException, ResolveException {
        Optional<Path> ytDlp = BinaryLocator.find(BinaryLocator.Tool.YT_DLP);
        if (ytDlp.isEmpty()) {
            throw new MissingYtDlpException();
        }
        int maxHeight = ClientConfig.get().maxVideoHeight;
        String format = "bv*[height<=" + maxHeight + "][vcodec!^=av01]+ba/b[height<=" + maxHeight + "]/bv*+ba/b";
        Process p = new ProcessBuilder(ytDlp.get().toString(), "-J", "--no-playlist", "--no-warnings", "-f", format, "--", url)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();
        byte[] out = p.getInputStream().readAllBytes();
        if (!p.waitFor(60, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new ResolveException("yt-dlp timed out");
        }
        if (p.exitValue() != 0 || out.length == 0) {
            throw new ResolveException("yt-dlp failed with exit code " + p.exitValue());
        }
        Resolved resolved = parse(JsonParser.parseString(new String(out, StandardCharsets.UTF_8)).getAsJsonObject(),
            ClientConfig.get().subtitleLanguage);
        Rfilm.LOGGER.debug("Resolved {} -> {} ({} ms)", url, resolved.title(), resolved.durationMs());
        return resolved;
    }

    /// Parses `yt-dlp -J` output.
    public static Resolved parse(JsonObject info, String preferredLanguage) throws ResolveException {
        String title = Objects.requireNonNullElse(str(info, "title", null), "");
        long durationMs = info.has("duration") && !info.get("duration").isJsonNull()
            ? (long) (info.get("duration").getAsDouble() * 1000.0) : 0L;
        String videoUrl;
        String audioUrl = null;
        JsonObject videoFormat;
        JsonObject headerSource;
        if (info.has("requested_formats") && info.get("requested_formats").isJsonArray()) {
            JsonArray formats = info.getAsJsonArray("requested_formats");
            JsonObject video = null;
            JsonObject audio = null;
            for (JsonElement e : formats) {
                JsonObject f = e.getAsJsonObject();
                boolean hasVideo = !"none".equals(str(f, "vcodec", "none"));
                if (hasVideo && video == null) {
                    video = f;
                } else if (audio == null) {
                    audio = f;
                }
            }
            if (video == null) {
                video = formats.get(0).getAsJsonObject();
            }
            videoUrl = str(video, "url", null);
            if (audio != null && audio != video) {
                audioUrl = str(audio, "url", null);
            }
            videoFormat = video;
            headerSource = video;
        } else {
            videoUrl = str(info, "url", null);
            videoFormat = info;
            headerSource = info;
        }
        if (videoUrl == null) {
            throw new ResolveException("no stream URL in yt-dlp output");
        }

        StringBuilder headers = new StringBuilder();
        if (headerSource.has("http_headers") && headerSource.get("http_headers").isJsonObject()) {
            for (Map.Entry<String, JsonElement> h : headerSource.getAsJsonObject("http_headers").entrySet()) {
                headers.append(h.getKey()).append(": ").append(h.getValue().getAsString()).append("\r\n");
            }
        }

        int width = intOr(videoFormat, "width", 0);
        int height = intOr(videoFormat, "height", 0);
        double fps = videoFormat.has("fps") && !videoFormat.get("fps").isJsonNull() ? videoFormat.get("fps").getAsDouble() : 0.0;

        Map<String, String> subtitles = new LinkedHashMap<>();
        collectSubtitles(info, "subtitles", preferredLanguage, subtitles);
        collectSubtitles(info, "automatic_captions", preferredLanguage, subtitles);
        return new Resolved(title, durationMs, videoUrl, audioUrl, headers.toString(), width, height, fps, subtitles, System.currentTimeMillis());
    }

    private static void collectSubtitles(JsonObject info, String key, String preferred, Map<String, String> out) {
        if (!info.has(key) || !info.get(key).isJsonObject()) {
            return;
        }
        JsonObject tracks = info.getAsJsonObject(key);
        List<String> langs = tracks.keySet().stream()
            .sorted((a, b) -> Boolean.compare(!matches(a, preferred), !matches(b, preferred)))
            .toList();
        for (String lang : langs) {
            if (out.containsKey(lang) || !tracks.get(lang).isJsonArray()) {
                continue;
            }
            for (JsonElement e : tracks.getAsJsonArray(lang)) {
                JsonObject t = e.getAsJsonObject();
                if ("vtt".equals(str(t, "ext", "")) && t.has("url")) {
                    out.put(lang, t.get("url").getAsString());
                    break;
                }
            }
        }
    }

    /// Whether a subtitle language code belongs to the preferred language ("en" matches "en", "en-GB", "en-orig").
    public static boolean matches(String lang, String preferred) {
        String l = lang.toLowerCase(Locale.ROOT);
        String p = preferred.toLowerCase(Locale.ROOT);
        return l.equals(p) || l.startsWith(p + "-") || l.startsWith(p + "_");
    }

    /// Picks the best subtitle URL for a language, if any.
    public static @Nullable String pickSubtitle(Map<String, String> subtitles, String preferred) {
        for (Map.Entry<String, String> e : subtitles.entrySet()) {
            if (matches(e.getKey(), preferred)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static @Nullable String str(JsonObject o, String key, @Nullable String fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
    }

    private static int intOr(JsonObject o, String key, int fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsInt() : fallback;
    }
}
