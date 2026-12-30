package dev.rfilm.client.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

/// The Windows fallback: bundled binaries are extracted, checksum-verified and runnable.
class BundledBinaryTest {
    @ParameterizedTest
    @EnumSource(BinaryLocator.Tool.class)
    void extractsVerifiesAndRuns(BinaryLocator.Tool tool, @TempDir Path dir) throws IOException {
        assumeTrue(BinaryLocator.isWindows(), "bundled binaries are only used on Windows");
        Path extracted = BinaryLocator.extractBundled(tool, dir);
        assertNotNull(extracted, "bundled " + tool + " could not be extracted");
        assertTrue(BinaryLocator.works(extracted, tool), "bundled " + tool + " does not run");
        // A second call reuses the verified copy.
        long modified = Files.getLastModifiedTime(extracted).toMillis();
        assertEquals(extracted, BinaryLocator.extractBundled(tool, dir));
        assertEquals(modified, Files.getLastModifiedTime(extracted).toMillis());
    }

    @ParameterizedTest
    @EnumSource(BinaryLocator.Tool.class)
    void tamperedCopyIsReplaced(BinaryLocator.Tool tool, @TempDir Path dir) throws IOException {
        assumeTrue(BinaryLocator.isWindows(), "bundled binaries are only used on Windows");
        Files.writeString(dir.resolve(tool.fileName()), "not the real binary");
        Path extracted = BinaryLocator.extractBundled(tool, dir);
        assertNotNull(extracted);
        assertTrue(Files.size(extracted) > 1_000_000, "tampered copy was kept");
    }

    /// Modrinth needs each bundled binary traced to an official release, so swapping a binary without updating its
    /// provenance (or dropping the provenance from the jar) must fail the build.
    @Test
    void provenanceCoversEveryBundledBinary() throws IOException {
        String provenance = resource("provenance/PROVENANCE.md");
        String ytDlpSums = resource("provenance/yt-dlp/SHA2-256SUMS");
        List<String> checksums = resource("checksums.txt").lines().filter(line -> !line.isBlank()).toList();
        assertFalse(checksums.isEmpty());
        for (String line : checksums) {
            String[] parts = line.trim().split("\\s+", 2);
            assertTrue(provenance.contains("`" + parts[0] + "`"), parts[1] + " is not in PROVENANCE.md");
            if (parts[1].equals("yt-dlp.exe")) {
                assertTrue(ytDlpSums.lines().anyMatch(line::equals), "yt-dlp.exe is not in the signed SHA2-256SUMS");
            }
        }
        for (String signed : List.of("yt-dlp/SHA2-256SUMS.sig", "yt-dlp/SHA2-512SUMS.sig", "yt-dlp/public.key",
                "ffmpeg/ffmpeg-9.1-essentials_build.zip.sha256")) {
            resource("provenance/" + signed);
        }
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = BundledBinaryTest.class.getResourceAsStream("/rfilm/bin/windows/" + path)) {
            assertNotNull(in, path + " is missing from the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
