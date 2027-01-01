package dev.rfilm.client.media;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rfilm.Rfilm;
import dev.rfilm.client.ClientConfig;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class YtDlpResolver {
    private static final long CACHE_MS = TimeUnit.MINUTES.toMillis(60);
    private static final Map<String, CompletableFuture<Resolved>> CACHE = new ConcurrentHashMap<>();

    private YtDlpResolver() {
    }

    public record Resolved(String title, long durationMs, String videoUrl, @Nullable String audioUrl, String headers,
        int width, int height, double fps, List<SubtitleTrack> subtitles, long availableAtMs, long resolvedAtMs) {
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
                throw new CompletionException(e);
            }
        }, MediaExecutors.IO);
        CACHE.put(url, future);
        return future;
    }

    /// Drops a cached resolution (e.g. after its stream URLs expired).
    public static void invalidate(String url) {
        CACHE.remove(url);
    }

    public static final class MissingYtDlpException extends ResolveException {
        public MissingYtDlpException() {
            super("yt-dlp unavailable");
        }
    }

    private static final Pattern DIRECT_MEDIA = Pattern.compile(
        "(?i)\\.(png|jpe?g|gif|webp|bmp|tiff?|avif|mp4|m4v|webm|mkv|mov|avi|mp3|m4a|ogg|oga|opus|wav|flac|aac)$");

    public static boolean looksDirect(String url) {
        try {
            String path = URI.create(url).getPath();
            return path != null && DIRECT_MEDIA.matcher(path).find();
        } catch (IllegalArgumentException _) {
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
            } catch (ResolveException _) {
                throw e;
            }
        }
    }

    private static Resolved direct(String url) throws IOException, InterruptedException, ResolveException {
        Optional<Path> ffmpeg = BinaryLocator.find(BinaryLocator.Tool.FFMPEG);
        if (ffmpeg.isEmpty()) {
            throw new ResolveException("ffmpeg unavailable");
        }
        MediaProbe probe = MediaProbe.probe(ffmpeg.get(), url, "");
        if (!probe.hasVideo() && !probe.hasAudio()) {
            throw new ResolveException("not a media file: " + url);
        }
        String path = URI.create(url).getPath();
        String title = path == null || path.isEmpty() ? url : path.substring(path.lastIndexOf('/') + 1);
        return new Resolved(title.isEmpty() ? url : title, probe.durationMs(), url, null, "", probe.width(), probe.height(), probe.fps(),
            List.of(), 0L, System.currentTimeMillis());
    }

    private static final int URL_ATTEMPTS = 3;
    private static final long MAX_AVAILABILITY_WAIT_MS = TimeUnit.SECONDS.toMillis(30);
    private static final Pattern CONTENT_LENGTH = Pattern.compile("[?&]clen=(\\d+)");
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();

    /// Runs yt-dlp, checking that the stream URLs it returns really serve the whole file. YouTube sometimes hands out
    /// URLs that only serve their first megabyte and refuse everything after it (403); ffmpeg then fails or stops early.
    /// Resolving again gives a working URL.
    private static Resolved runYtDlp(String url) throws IOException, InterruptedException, ResolveException {
        Resolved resolved = runYtDlpOnce(url);
        waitUntilAvailable(resolved);
        for (int attempt = 1; attempt < URL_ATTEMPTS && !servesWholeStreams(resolved); attempt++) {
            Rfilm.LOGGER.debug("Stream URLs for {} refuse requests past the start (attempt {}), resolving again", url, attempt);
            resolved = runYtDlpOnce(url);
            waitUntilAvailable(resolved);
        }
        return resolved;
    }

    /// YouTube refuses (403) its stream URLs until a few seconds after handing them out. Whoever resolves last, e.g.
    /// the player who didn't set the media and so starts playback the moment they're ready, would otherwise always
    /// use them too early.
    private static void waitUntilAvailable(Resolved resolved) throws InterruptedException {
        long waitMs = Math.min(resolved.availableAtMs() - System.currentTimeMillis(), MAX_AVAILABILITY_WAIT_MS);
        if (waitMs > 0) {
            Thread.sleep(waitMs);
        }
    }

    private static boolean servesWholeStreams(Resolved resolved) throws IOException, InterruptedException {
        String audioUrl = resolved.audioUrl();
        return servesWholeFile(resolved.videoUrl(), resolved.headers())
            && (audioUrl == null || servesWholeFile(audioUrl, resolved.headers()));
    }

    static boolean servesWholeFile(String streamUrl, String headers) throws InterruptedException {
        Matcher m = CONTENT_LENGTH.matcher(streamUrl);
        if (!m.find()) {
            return true;
        }
        long length = Long.parseLong(m.group(1));
        if (length <= 1) {
            return true;
        }
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(streamUrl))
                .timeout(Duration.ofSeconds(10))
                .header("Range", "bytes=" + Math.max(0, length - 1024) + "-" + (length - 1));
            for (String line : headers.split("\r\n")) {
                int colon = line.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                try {
                    request.header(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                } catch (IllegalArgumentException _) {
                    // Headers the client sets itself.
                }
            }
            int status = HTTP.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            return status == 200 || status == 206;
        } catch (IOException | IllegalArgumentException _) {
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

    public static Resolved parse(JsonObject info, String preferredLanguage) throws ResolveException {
        String title = Objects.requireNonNullElse(str(info, "title", null), "");
        long durationMs = info.has("duration") && !info.get("duration").isJsonNull()
            ? (long) (info.get("duration").getAsDouble() * 1000.0) : 0L;
        String videoUrl;
        String audioUrl = null;
        JsonObject videoFormat;
        JsonObject headerSource;
        double availableAtSeconds = doubleOr(info, "available_at", 0.0);
        if (info.has("requested_formats") && info.get("requested_formats").isJsonArray()) {
            JsonArray formats = info.getAsJsonArray("requested_formats");
            JsonObject video = null;
            JsonObject audio = null;
            for (JsonElement e : formats) {
                JsonObject f = e.getAsJsonObject();
                availableAtSeconds = Math.max(availableAtSeconds, doubleOr(f, "available_at", 0.0));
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
        double fps = doubleOr(videoFormat, "fps", 0.0);

        List<SubtitleTrack> subtitles = new ArrayList<>();
        collectSubtitles(info, "subtitles", preferredLanguage, subtitles);
        collectSubtitles(info, "automatic_captions", preferredLanguage, subtitles);
        return new Resolved(title, durationMs, videoUrl, audioUrl, headers.toString(), width, height, fps, subtitles,
            (long) (availableAtSeconds * 1000.0), System.currentTimeMillis());
    }

    private static void collectSubtitles(JsonObject info, String key, String preferred, List<SubtitleTrack> out) {
        if (!info.has(key) || !info.get(key).isJsonObject()) {
            return;
        }
        boolean automatic = key.equals("automatic_captions");
        JsonObject tracks = info.getAsJsonObject(key);
        // YouTube offers automatic captions translated to every language; the untranslated ones are marked as original.
        List<String> langs = tracks.keySet().stream()
            .sorted(Comparator.comparing((String lang) -> !matches(lang, preferred)).thenComparing(lang -> !lang.endsWith("-orig")))
            .toList();
        for (String lang : langs) {
            if (out.stream().anyMatch(track -> track.id().equals(lang)) || !tracks.get(lang).isJsonArray()) {
                continue;
            }
            for (JsonElement e : tracks.getAsJsonArray(lang)) {
                JsonObject t = e.getAsJsonObject();
                String url = str(t, "url", null);
                // An HLS entry's URL is a playlist of subtitle files rather than one that can be parsed.
                if ("vtt".equals(str(t, "ext", "")) && url != null && !Objects.requireNonNullElse(str(t, "protocol", ""), "").startsWith("m3u8")) {
                    out.add(new SubtitleTrack(lang, Objects.requireNonNullElse(str(t, "name", lang), lang), automatic, url));
                    break;
                }
            }
        }
    }

    public static boolean matches(String lang, String preferred) {
        String l = lang.toLowerCase(Locale.ROOT);
        String p = preferred.toLowerCase(Locale.ROOT);
        return l.equals(p) || l.startsWith(p + "-") || l.startsWith(p + "_");
    }

    public static @Nullable SubtitleTrack pickSubtitle(List<SubtitleTrack> subtitles, String preferred) {
        return subtitles.stream().filter(track -> matches(track.id(), preferred)).findFirst().orElse(null);
    }

    private static @Nullable String str(JsonObject o, String key, @Nullable String fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
    }

    private static double doubleOr(JsonObject o, String key, double fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : fallback;
    }

    private static int intOr(JsonObject o, String key, int fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsInt() : fallback;
    }
}
