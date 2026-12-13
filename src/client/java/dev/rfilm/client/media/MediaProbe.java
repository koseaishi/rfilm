package dev.rfilm.client.media;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/// Reads basic stream information by parsing the banner `ffmpeg -i <input>` prints.
public record MediaProbe(long durationMs, int width, int height, double fps, boolean hasVideo, boolean hasAudio) {
    private static final Pattern DURATION = Pattern.compile("Duration:\\s*(\\d+):(\\d{2}):(\\d{2}(?:\\.\\d+)?)");
    private static final Pattern VIDEO = Pattern.compile("Stream #\\d+:\\d+.*?: Video: .*?(\\d{2,5})x(\\d{2,5})");
    private static final Pattern FPS = Pattern.compile("([\\d.]+) (?:fps|tbr)");
    private static final Pattern AUDIO = Pattern.compile("Stream #\\d+:\\d+.*?: Audio: ");

    public static final MediaProbe UNKNOWN = new MediaProbe(0L, 0, 0, 30.0, true, true);

    /// A still image: one picture without sound or duration. It is decoded once and shown for as long as it plays.
    public boolean isStill() {
        return hasVideo && !hasAudio && durationMs <= 0L;
    }

    public static MediaProbe parse(String banner) {
        long duration = 0L;
        Matcher d = DURATION.matcher(banner);
        if (d.find()) {
            duration = (long) ((Integer.parseInt(d.group(1)) * 3600 + Integer.parseInt(d.group(2)) * 60
                + Double.parseDouble(d.group(3))) * 1000.0);
        }
        int width = 0;
        int height = 0;
        double fps = 30.0;
        boolean hasVideo = false;
        for (String line : banner.split("\\R")) {
            Matcher v = VIDEO.matcher(line);
            if (!hasVideo && v.find() && !line.contains("attached pic")) {
                hasVideo = true;
                width = Integer.parseInt(v.group(1));
                height = Integer.parseInt(v.group(2));
                Matcher f = FPS.matcher(line);
                if (f.find()) {
                    try {
                        fps = Double.parseDouble(f.group(1));
                    } catch (NumberFormatException ignored) {
                        // keep default
                    }
                }
            }
        }
        boolean hasAudio = AUDIO.matcher(banner).find();
        if (fps <= 0 || fps > 240) {
            fps = 30.0;
        }
        return new MediaProbe(duration, width, height, fps, hasVideo, hasAudio);
    }

    /// Runs ffmpeg on an input (file path or URL, with optional request headers) and parses its banner.
    public static MediaProbe probe(Path ffmpeg, String input, String headers) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg.toString(), "-hide_banner"));
        if (!headers.isEmpty()) {
            cmd.add("-headers");
            cmd.add(headers);
        }
        cmd.add("-i");
        cmd.add(input);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        byte[] out = p.getInputStream().readAllBytes();
        if (!p.waitFor(30, TimeUnit.SECONDS)) {
            p.destroyForcibly();
        }
        return parse(new String(out, StandardCharsets.UTF_8));
    }
}
