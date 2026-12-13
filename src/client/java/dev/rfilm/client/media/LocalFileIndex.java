package dev.rfilm.client.media;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/// Remembers which local file has which SHA-256, so a screen asking for a hash can find the file again without the
/// player choosing it every time. Stored in `config/rfilm/local-files.json`. An entry is trusted only while the
/// file's size and modification time are unchanged.
public final class LocalFileIndex {
    private record Entry(String path, long size, long modified) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static @Nullable Map<String, Entry> entries;

    private LocalFileIndex() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("rfilm").resolve("local-files.json");
    }

    private static synchronized Map<String, Entry> entries() {
        if (entries == null) {
            entries = new HashMap<>();
            Path file = file();
            if (Files.isRegularFile(file)) {
                try {
                    Map<String, Entry> loaded = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, Entry>>() {
                    }.getType());
                    if (loaded != null) {
                        entries.putAll(loaded);
                    }
                } catch (Exception e) {
                    Rfilm.LOGGER.warn("Could not read {}", file, e);
                }
            }
        }
        return entries;
    }

    public static synchronized Optional<Path> lookup(String sha256) {
        Entry entry = entries().get(sha256);
        if (entry == null) {
            return Optional.empty();
        }
        try {
            Path path = Path.of(entry.path());
            if (Files.isRegularFile(path) && Files.size(path) == entry.size()
                && Files.getLastModifiedTime(path).toMillis() == entry.modified()) {
                return Optional.of(path);
            }
        } catch (Exception ignored) {
            // fall through: stale entry
        }
        entries().remove(sha256);
        save();
        return Optional.empty();
    }

    public static synchronized void register(String sha256, Path path) {
        try {
            entries().put(sha256, new Entry(path.toAbsolutePath().toString(), Files.size(path), Files.getLastModifiedTime(path).toMillis()));
            save();
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not index {}", path, e);
        }
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(entries));
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not save {}", file(), e);
        }
    }
}
