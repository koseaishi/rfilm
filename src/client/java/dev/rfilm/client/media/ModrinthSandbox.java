package dev.rfilm.client.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/// The Modrinth App can launch the game in a sandbox that hides most of the file system. Its failures look like
/// ordinary missing files, so these checks exist to tell the player when the sandbox is the likely cause.
public final class ModrinthSandbox {
    private static final boolean ACTIVE = System.getenv("INSIDE_MODRINTH_SANDBOX") != null;
    /// On Linux a picked file is not shown at its real path. It is shown at
    /// `$XDG_RUNTIME_DIR/modrinth-file-sharing-<uuid>/<random>/<name>`, and the uuid changes every launch.
    private static final String LINUX_SHARING_MOUNT_PREFIX = "modrinth-file-sharing-";

    private ModrinthSandbox() {
    }

    public static boolean active() {
        return ACTIVE;
    }

    /// Bubblewrap leaves out directories it doesn't share, while seatbelt and AppContainer refuse to read them. Both
    /// fail to list, so this catches all three. It also reports directories that really are missing, so callers say
    /// the sandbox "may" be the cause.
    static List<Path> unlistableDirectories(List<Path> directories) {
        return directories.stream().filter(dir -> !canList(dir)).toList();
    }

    /// A file picked from a dialog is shared with the game only until it exits. On Linux it is shown at a path that
    /// won't exist next launch, and on Windows only the file is granted, plus traversal of its parents. macOS shares
    /// nothing at runtime, so a file it lets the game read is always one the player allowed in the launcher.
    static boolean losesAccessOnRestart(Path file) {
        if (isInLinuxSharingMount(file)) {
            return true;
        }
        Path parent = file.toAbsolutePath().getParent();
        return parent != null && !canList(parent);
    }

    static boolean isInLinuxSharingMount(Path file) {
        Path parent = file.toAbsolutePath().getParent();
        Path mount = parent == null ? null : parent.getParent();
        Path mountName = mount == null ? null : mount.getFileName();
        return mountName != null && mountName.toString().startsWith(LINUX_SHARING_MOUNT_PREFIX);
    }

    private static boolean canList(Path dir) {
        try (Stream<Path> _ = Files.list(dir)) {
            return true;
        } catch (IOException | SecurityException _) {
            return false;
        }
    }
}
