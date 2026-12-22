package dev.rfilm.client.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalFilePickerTest {
    @Test
    void acceptsPathsAsFileManagersCopyThem(@TempDir Path dir) {
        Path file = dir.resolve("my video.mp4");
        assertEquals(file, LocalFilePicker.parsePath(file.toString()));
        assertEquals(file, LocalFilePicker.parsePath("  \"" + file + "\"\n"));
        assertEquals(file, LocalFilePicker.parsePath("'" + file + "'"));
        assertEquals(file, LocalFilePicker.parsePath(file.toUri().toString()));
    }

    @Test
    void expandsHome() {
        assertEquals(Path.of(System.getProperty("user.home"), "Videos", "a.mp4"), LocalFilePicker.parsePath("~/Videos/a.mp4"));
    }

    @Test
    void refusesWhatIsNotAnAbsolutePath() {
        assertNull(LocalFilePicker.parsePath(""));
        assertNull(LocalFilePicker.parsePath("\"\""));
        assertNull(LocalFilePicker.parsePath("videos/a.mp4"));
        assertNull(LocalFilePicker.parsePath("file:not a uri"));
    }
}
