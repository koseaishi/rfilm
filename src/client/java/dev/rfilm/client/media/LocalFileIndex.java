package dev.rfilm.client.media;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/// Remembers which local file has which SHA-256, so a screen asking for a hash can find the file again without the
/// player choosing it every time. An entry is trusted only while the file's size and
/// modification time are unchanged, to avoid rehashing on every lookup.
public final class LocalFileIndex {
    private record Entry(String path, long size, long modified) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<Path> WARNED = new HashSet<>();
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

    enum Status {
        VALID,
        CHANGED,
        MISSING,
        UNREADABLE
    }

    public static synchronized Optional<Path> lookup(String sha256) {
        Entry entry = entries().get(sha256);
        if (entry == null) {
            return Optional.empty();
        }
        Path path = Path.of(entry.path());
        Status status = check(path, entry.size(), entry.modified());
        // Granting access can't revive a path from an earlier run's sharing mount, so the player has to pick the
        // file again either way.
        if (status != Status.VALID && ModrinthSandbox.isInLinuxSharingMount(path)) {
            forget(sha256);
            Rfilm.LOGGER.warn("Forgot {}: the Modrinth App sandbox only shared it with an earlier run of the game. To "
                + "keep it playable, grant the sandbox access to it in the Modrinth App, restart the game, and type its "
                + "path in the Local File screen. Choosing it from the file dialog only lasts if the sandbox can also "
                + "write to it.", path);
            UserWarnings.send(Component.translatable("message.rfilm.sandbox.expired_share", fileName(path)));
            return Optional.empty();
        }
        switch (status) {
            case VALID -> {
                return Optional.of(path);
            }
            case CHANGED -> forget(sha256);
            case MISSING -> {
                // Bubblewrap hides files it doesn't share instead of refusing access, so keep the entry for when the
                // player grants access.
                if (ModrinthSandbox.active()) {
                    warnUnreadable(path);
                } else {
                    forget(sha256);
                }
            }
            case UNREADABLE -> warnUnreadable(path);
        }
        return Optional.empty();
    }

    static Status check(Path path, long size, long modified) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            if (!attributes.isRegularFile() || attributes.size() != size
                || attributes.lastModifiedTime().toMillis() != modified) {
                return Status.CHANGED;
            }
            // The macOS sandbox lets the game read any file's metadata but not its contents.
            FileChannel.open(path, StandardOpenOption.READ).close();
            return Status.VALID;
        } catch (NoSuchFileException _) {
            return Status.MISSING;
        } catch (IOException | SecurityException _) {
            return Status.UNREADABLE;
        }
    }

    public static synchronized void register(String sha256, Path path) {
        try {
            entries().put(sha256, new Entry(path.toAbsolutePath().toString(), Files.size(path), Files.getLastModifiedTime(path).toMillis()));
            save();
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not index {}", path, e);
            return;
        }
        if (!ModrinthSandbox.active()) {
            return;
        }
        // On Linux the dialog asks for write access to ordinary files, so a read-only grant still gets a temporary
        // path. A typed path doesn't go through the dialog, so read access is enough for it.
        if (ModrinthSandbox.isInLinuxSharingMount(path)) {
            Rfilm.LOGGER.warn("The Modrinth App sandbox only lets the game read {} until it restarts. To keep it playable, "
                + "grant the sandbox access to it in the Modrinth App and type its path in the Local File screen. "
                + "Choosing it from the file dialog only lasts if the sandbox can also write to it.", path);
            UserWarnings.send(Component.translatable("message.rfilm.sandbox.temporary_share", fileName(path)));
        } else if (ModrinthSandbox.losesAccessOnRestart(path)) {
            Rfilm.LOGGER.warn("The Modrinth App sandbox only lets the game read {} until it restarts. To keep it playable, "
                + "grant the sandbox access to it, or to its folder, in the Modrinth App.", path);
            UserWarnings.send(Component.translatable("message.rfilm.sandbox.temporary_access", fileName(path)));
        }
    }

    private static void forget(String sha256) {
        entries().remove(sha256);
        save();
    }

    private static void warnUnreadable(Path path) {
        if (!WARNED.add(path)) {
            return;
        }
        if (ModrinthSandbox.active()) {
            Rfilm.LOGGER.warn("Could not read {}, which may be blocked by the Modrinth App sandbox. Grant the sandbox "
                + "access to it in the Modrinth App and restart the game.", path);
            UserWarnings.send(Component.translatable("message.rfilm.sandbox.blocked_file", fileName(path)));
        } else {
            Rfilm.LOGGER.warn("Could not read {}", path);
        }
    }

    private static String fileName(Path path) {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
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
