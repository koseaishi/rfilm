package dev.rfilm.client.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/// Unreadable files must stay distinct from missing ones, since a sandbox can revoke access to a file that still
/// exists.
class LocalFileIndexTest {
    @Test
    void classifiesIndexedFiles(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("video.mp4"), "frames");
        long size = Files.size(file);
        long modified = Files.getLastModifiedTime(file).toMillis();

        assertEquals(LocalFileIndex.Status.VALID, LocalFileIndex.check(file, size, modified));
        assertEquals(LocalFileIndex.Status.CHANGED, LocalFileIndex.check(file, size + 1, modified));
        assertEquals(LocalFileIndex.Status.MISSING, LocalFileIndex.check(dir.resolve("gone.mp4"), size, modified));
        ModrinthSandboxTest.withPermissions(file, "---",
            () -> assertEquals(LocalFileIndex.Status.UNREADABLE, LocalFileIndex.check(file, size, modified)));
    }
}
