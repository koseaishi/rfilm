package dev.rfilm.client.media;

import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/// Locates ffmpeg and yt-dlp. A binary is looked up lazily, the first time it is needed: first on the PATH, then (on
/// Windows only) the copy bundled in the mod jar, extracted to `<game dir>/rfilm/bin` and checked against the
/// bundled SHA-256. If neither works, the player is warned once per session.
public final class BinaryLocator {
    public enum Tool {
        FFMPEG("ffmpeg", "-version"),
        YT_DLP("yt-dlp", "--version");

        final String executable;
        final String versionFlag;

        Tool(String executable, String versionFlag) {
            this.executable = executable;
            this.versionFlag = versionFlag;
        }

        String fileName() {
            return isWindows() ? executable + ".exe" : executable;
        }
    }

    private static final Map<Tool, Optional<Path>> CACHE = new ConcurrentHashMap<>();
    private static final Map<Tool, Boolean> WARNED = new ConcurrentHashMap<>();
    private static volatile Consumer<Component> warningSink = c -> {
    };

    private BinaryLocator() {
    }

    /// Where to show the one-time "binary missing" warning (set by the client entrypoint).
    public static void setWarningSink(Consumer<Component> sink) {
        warningSink = sink;
    }

    public static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    /// Returns the binary, or empty (after warning once) if it is unavailable. May block: call off the render thread.
    public static Optional<Path> find(Tool tool) {
        Optional<Path> found = CACHE.computeIfAbsent(tool, BinaryLocator::locate);
        if (found.isEmpty() && WARNED.putIfAbsent(tool, Boolean.TRUE) == null) {
            Rfilm.LOGGER.warn("{} was not found on the PATH{}; media that needs it cannot play", tool.executable,
                isWindows() ? " and the bundled copy could not be used" : "");
            warningSink.accept(Component.translatable("message.rfilm.missing_binary", tool.executable));
        }
        return found;
    }

    /// Whether a lookup has already failed (without triggering one).
    public static boolean knownMissing(Tool tool) {
        Optional<Path> found = CACHE.get(tool);
        return found != null && found.isEmpty();
    }

    private static Optional<Path> locate(Tool tool) {
        Path onPath = findOnPath(tool);
        if (onPath != null && works(onPath, tool)) {
            Rfilm.LOGGER.info("Using system {} at {}", tool.executable, onPath);
            return Optional.of(onPath);
        }
        if (isWindows()) {
            Path bundled = extractBundled(tool);
            if (bundled != null && works(bundled, tool)) {
                Rfilm.LOGGER.info("Using bundled {} at {}", tool.executable, bundled);
                return Optional.of(bundled);
            }
        }
        return Optional.empty();
    }

    private static @Nullable Path findOnPath(Tool tool) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            try {
                Path candidate = Path.of(dir.trim(), tool.fileName());
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return candidate;
                }
            } catch (Exception ignored) {
                // invalid PATH entry
            }
        }
        return null;
    }

    static boolean works(Path binary, Tool tool) {
        try {
            Process p = new ProcessBuilder(binary.toString(), tool.versionFlag).redirectErrorStream(true).start();
            p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            if (!p.waitFor(15, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static @Nullable Path extractBundled(Tool tool) {
        return extractBundled(tool, FabricLoader.getInstance().getGameDir().resolve("rfilm").resolve("bin"));
    }

    /// Extracts the bundled Windows binary into `dir` (reusing a verified copy), or returns null.
    static @Nullable Path extractBundled(Tool tool, Path dir) {
        String resource = "/rfilm/bin/windows/" + tool.fileName();
        Map<String, String> checksums = bundledChecksums();
        String expected = checksums.get(tool.fileName());
        try (InputStream in = BinaryLocator.class.getResourceAsStream(resource)) {
            if (in == null || expected == null) {
                return null;
            }
            Files.createDirectories(dir);
            Path target = dir.resolve(tool.fileName());
            if (Files.isRegularFile(target) && expected.equals(FileHasher.sha256(target))) {
                return target;
            }
            Path tmp = dir.resolve(tool.fileName() + ".tmp");
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            String actual = FileHasher.sha256(tmp);
            if (!expected.equals(actual)) {
                Rfilm.LOGGER.error("Bundled {} failed its checksum ({} != {})", tool.fileName(), actual, expected);
                Files.deleteIfExists(tmp);
                return null;
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return target;
        } catch (IOException e) {
            Rfilm.LOGGER.error("Could not extract bundled {}", tool.fileName(), e);
            return null;
        }
    }

    private static Map<String, String> bundledChecksums() {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = BinaryLocator.class.getResourceAsStream("/rfilm/bin/windows/checksums.txt")) {
            if (in == null) {
                return map;
            }
            List<String> lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            for (String line : lines) {
                String[] parts = line.trim().split("\\s+", 2);
                if (parts.length == 2) {
                    map.put(parts[1].trim(), parts[0].trim().toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            Rfilm.LOGGER.error("Could not read bundled checksums", e);
        }
        return map;
    }
}
