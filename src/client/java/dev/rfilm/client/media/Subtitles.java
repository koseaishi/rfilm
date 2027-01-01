package dev.rfilm.client.media;

import com.ibm.icu.text.CharsetDetector;
import com.ibm.icu.text.CharsetMatch;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Subtitles {
    public record Cue(long startMs, long endMs, String text) {
    }

    private static final Pattern TIMING = Pattern.compile(
        "(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})\\s*-->\\s*(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})");
    private static final Pattern TAGS = Pattern.compile("<[^>]*>|\\{\\\\[^}]*}");
    /// Control, format and variation selector characters. Captions may contain them as layout hints, and the game's
    /// font draws such characters as labeled boxes, except for the zero-width non-joiner.
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}\\x{FE00}-\\x{FE0F}\\x{E0100}-\\x{E01EF}&&[^\\n\\x{200C}]]");

    /// From most to least preferred.
    private static final List<String> EXTENSIONS = List.of("srt", "vtt", "ass", "ssa");

    public static final Subtitles EMPTY = new Subtitles(List.of());

    private final List<Cue> cues;

    public Subtitles(List<Cue> cues) {
        List<Cue> sorted = new ArrayList<>(cues);
        sorted.sort(Comparator.comparingLong(Cue::startMs));
        this.cues = Collections.unmodifiableList(sorted);
    }

    public List<Cue> cues() {
        return cues;
    }

    public boolean isEmpty() {
        return cues.isEmpty();
    }

    public @Nullable String textAt(long positionMs) {
        StringBuilder sb = null;
        for (Cue cue : cues) {
            if (cue.startMs() > positionMs) {
                break;
            }
            if (positionMs < cue.endMs()) {
                if (sb == null) {
                    sb = new StringBuilder();
                } else {
                    sb.append('\n');
                }
                sb.append(cue.text());
            }
        }
        return sb == null ? null : sb.toString();
    }

    public static Subtitles parse(String content, String extension) {
        String ext = extension.toLowerCase(Locale.ROOT);
        if (content.startsWith("\uFEFF")) {
            content = content.substring(1);
        }
        return ext.equals("ass") || ext.equals("ssa") ? parseAss(content) : parseSrtOrVtt(content);
    }

    public static Subtitles load(Path file) throws IOException {
        String name = file.getFileName().toString();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "srt";
        return parse(decode(Files.readAllBytes(file)), ext);
    }

    /// Subtitle files do not declare their encoding, and many are in a legacy one such as Shift_JIS. Detection is a
    /// guess, so it is left to files that cannot be UTF-8.
    private static String decode(byte[] bytes) throws CharacterCodingException {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            for (CharsetMatch match : new CharsetDetector().setText(bytes).detectAll()) {
                // ICU knows some charsets that Java does not.
                if (Charset.isSupported(match.getName())) {
                    return new String(bytes, Charset.forName(match.getName()));
                }
            }
            throw e;
        }
    }

    static Subtitles parseSrtOrVtt(String content) {
        List<Cue> cues = new ArrayList<>();
        String[] lines = content.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            Matcher m = TIMING.matcher(lines[i]);
            if (!m.find()) {
                continue;
            }
            long start = time(m.group(1), m.group(2), m.group(3), m.group(4));
            long end = time(m.group(5), m.group(6), m.group(7), m.group(8));
            StringBuilder text = new StringBuilder();
            int j = i + 1;
            for (; j < lines.length && !lines[j].isBlank(); j++) {
                if (TIMING.matcher(lines[j]).find()) {
                    break;
                }
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                text.append(clean(lines[j]));
            }
            String t = text.toString().strip();
            if (!t.isEmpty()) {
                cues.add(new Cue(start, end, t));
            }
            i = j - 1;
        }
        return new Subtitles(dedupeRollingCaptions(cues));
    }

    /// YouTube's automatic captions repeat the previous line in every cue ("rolling" captions). Keep only the newest
    /// line of such cues so the text does not stack up.
    private static List<Cue> dedupeRollingCaptions(List<Cue> cues) {
        List<Cue> result = new ArrayList<>(cues.size());
        String previous = null;
        for (Cue cue : cues) {
            String text = cue.text();
            if (previous != null && text.startsWith(previous + "\n")) {
                text = text.substring(previous.length() + 1);
            }
            if (cue.endMs() - cue.startMs() > 20 && !text.isBlank()) {
                result.add(new Cue(cue.startMs(), cue.endMs(), text));
            }
            previous = cue.text().contains("\n") ? cue.text().substring(cue.text().lastIndexOf('\n') + 1) : cue.text();
        }
        return result;
    }

    static Subtitles parseAss(String content) {
        List<Cue> cues = new ArrayList<>();
        int textIndex = 9;
        int startIndex = 1;
        int endIndex = 2;
        boolean inEvents = false;
        for (String raw : content.split("\\R")) {
            String line = raw.strip();
            if (line.startsWith("[")) {
                inEvents = line.equalsIgnoreCase("[Events]");
                continue;
            }
            if (!inEvents) {
                continue;
            }
            if (line.startsWith("Format:")) {
                String[] fields = line.substring(7).split(",");
                for (int k = 0; k < fields.length; k++) {
                    String f = fields[k].strip().toLowerCase(Locale.ROOT);
                    if (f.equals("start")) {
                        startIndex = k;
                    } else if (f.equals("end")) {
                        endIndex = k;
                    } else if (f.equals("text")) {
                        textIndex = k;
                    }
                }
            } else if (line.startsWith("Dialogue:")) {
                String[] parts = line.substring(9).split(",", textIndex + 1);
                if (parts.length <= textIndex) {
                    continue;
                }
                long start = assTime(parts[startIndex].strip());
                long end = assTime(parts[endIndex].strip());
                String text = clean(parts[textIndex].replace("\\N", "\n").replace("\\n", "\n")).strip();
                if (start >= 0 && end > start && !text.isEmpty()) {
                    cues.add(new Cue(start, end, text));
                }
            }
        }
        return new Subtitles(cues);
    }

    private static long assTime(String s) {
        String[] p = s.split(":");
        if (p.length != 3) {
            return -1;
        }
        try {
            return (Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60) * 1000 + (long) (Double.parseDouble(p[2]) * 1000);
        } catch (NumberFormatException _) {
            return -1;
        }
    }

    private static long time(@Nullable String h, String m, String s, String ms) {
        String msPadded = (ms + "00").substring(0, 3);
        return ((h == null ? 0 : Long.parseLong(h)) * 3600 + Long.parseLong(m) * 60 + Long.parseLong(s)) * 1000 + Long.parseLong(msPadded);
    }

    private static String clean(String s) {
        String text = TAGS.matcher(s).replaceAll("").replace("&lrm;", "").replace("&rlm;", "").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&nbsp;", " ").replace('\t', ' ');
        return INVISIBLE.matcher(text).replaceAll("");
    }

    /// The subtitle files next to a video, sorted by name.
    public static List<Path> findSidecars(Path video) {
        Path dir = video.toAbsolutePath().getParent();
        if (dir == null) {
            return List.of();
        }
        String prefix = baseName(video) + ".";
        try (var stream = Files.list(dir)) {
            return stream.filter(p -> {
                String name = p.getFileName().toString();
                return name.startsWith(prefix) && EXTENSIONS.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
            }).sorted().toList();
        } catch (IOException _) {
            return List.of();
        }
    }

    public static @Nullable Path pickSidecar(Path video, List<Path> sidecars, String preferredLanguage) {
        String base = baseName(video);
        for (String stem : List.of(base + "." + preferredLanguage, base)) {
            for (String extension : EXTENSIONS) {
                for (Path sidecar : sidecars) {
                    if (sidecar.getFileName().toString().equalsIgnoreCase(stem + "." + extension)) {
                        return sidecar;
                    }
                }
            }
        }
        return sidecars.isEmpty() ? null : sidecars.getFirst();
    }

    private static String baseName(Path file) {
        String name = file.getFileName().toString();
        return name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
    }
}
