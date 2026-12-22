package dev.rfilm.client.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

/// POSIX permissions stand in for the sandboxes here: a mode of `---` is a directory AppContainer or seatbelt won't
/// read, and `--x` is the traverse-only access AppContainer gives the parents of a picked file.
class ModrinthSandboxTest {
    @Test
    void reportsMissingAndUnreadablePathDirectories(@TempDir Path dir) throws IOException {
        Path readable = Files.createDirectory(dir.resolve("readable"));
        Path missing = dir.resolve("missing");
        Path unreadable = Files.createDirectory(dir.resolve("unreadable"));
        withPermissions(unreadable, "---", () -> assertEquals(List.of(missing, unreadable),
            ModrinthSandbox.unlistableDirectories(List.of(readable, missing, unreadable))));
    }

    @Test
    void fileInReadableFolderKeepsAccess(@TempDir Path dir) throws IOException {
        assertFalse(ModrinthSandbox.losesAccessOnRestart(Files.createFile(dir.resolve("video.mp4"))));
    }

    @Test
    void fileInTraverseOnlyFolderLosesAccess(@TempDir Path dir) throws IOException {
        Path folder = Files.createDirectory(dir.resolve("Videos"));
        Path file = Files.createFile(folder.resolve("video.mp4"));
        withPermissions(folder, "--x", () -> assertTrue(ModrinthSandbox.losesAccessOnRestart(file)));
    }

    @Test
    void fileSharedThroughLinuxMountLosesAccess(@TempDir Path dir) throws IOException {
        Path shared = Files.createDirectories(dir.resolve("modrinth-file-sharing-0190a1b2").resolve("3f9c2e"));
        assertTrue(ModrinthSandbox.losesAccessOnRestart(Files.createFile(shared.resolve("video.mp4"))));
    }

    @Test
    void onlyRecognizesTheSharingMountTwoLevelsUp(@TempDir Path dir) {
        Path mount = dir.resolve("modrinth-file-sharing-0190a1b2");
        assertTrue(ModrinthSandbox.isInLinuxSharingMount(mount.resolve("3f9c2e").resolve("video.mp4")));
        assertFalse(ModrinthSandbox.isInLinuxSharingMount(mount.resolve("video.mp4")));
        assertFalse(ModrinthSandbox.isInLinuxSharingMount(dir.resolve("Videos").resolve("video.mp4")));
    }

    static void withPermissions(Path path, String permissions, Runnable test) throws IOException {
        assumeTrue(path.getFileSystem().supportedFileAttributeViews().contains("posix"), "needs POSIX permissions");
        var original = Files.getPosixFilePermissions(path);
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions.repeat(3)));
        try {
            assumeFalse(Files.isReadable(path), "permissions are not enforced for this user");
            test.run();
        } finally {
            Files.setPosixFilePermissions(path, original);
        }
    }
}
