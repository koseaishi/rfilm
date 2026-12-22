package dev.rfilm.client.media;

import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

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
    private static final Set<Tool> WARNED = ConcurrentHashMap.newKeySet();

    private BinaryLocator() {
    }

    public static boolean isWindows() {
        return Util.getPlatform() == Util.OS.WINDOWS;
    }

    /// May block: call off the render thread.
    public static Optional<Path> find(Tool tool) {
        Optional<Path> found = CACHE.computeIfAbsent(tool, BinaryLocator::locate);
        if (found.isEmpty() && WARNED.add(tool)) {
            Rfilm.LOGGER.warn("{} was not found on the PATH{}; media that needs it cannot play", tool.executable,
                isWindows() ? " and the bundled copy could not be used" : "");
            UserWarnings.send(sandboxBlockedPathDirectories().isEmpty()
                ? Component.translatable("message.rfilm.missing_binary", tool.executable)
                : Component.translatable("message.rfilm.sandbox.missing_binary", tool.executable));
        }
        return found;
    }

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
        List<Path> blocked = sandboxBlockedPathDirectories();
        if (!blocked.isEmpty()) {
            Rfilm.LOGGER.warn("The Modrinth App sandbox may be hiding {}: the game cannot read these PATH directories: {}. "
                + "To use a copy in one of them, grant the sandbox access to it in the Modrinth App and restart the game.",
                tool.executable, blocked);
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
        for (Path dir : pathDirectories()) {
            Path candidate = dir.resolve(tool.fileName());
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static List<Path> sandboxBlockedPathDirectories() {
        return ModrinthSandbox.active() ? ModrinthSandbox.unlistableDirectories(pathDirectories()) : List.of();
    }

    private static List<Path> pathDirectories() {
        String path = System.getenv("PATH");
        if (path == null) {
            return List.of();
        }
        List<Path> dirs = new ArrayList<>();
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            try {
                dirs.add(Path.of(dir.trim()));
            } catch (InvalidPathException _) {
                // not a path this platform can resolve, so nothing can be found in it
            }
        }
        return dirs;
    }

    static boolean works(Path binary, Tool tool) {
        try {
            Process p = new ProcessBuilder(binary.toString(), tool.versionFlag).redirectErrorStream(true).start();
            p.getInputStream().transferTo(OutputStream.nullOutputStream());
            if (!p.waitFor(15, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (IOException _) {
            return false;
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static @Nullable Path extractBundled(Tool tool) {
        return extractBundled(tool, FabricLoader.getInstance().getGameDir().resolve("rfilm").resolve("bin"));
    }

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
