package dev.rfilm.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The Windows fallback: bundled binaries are extracted, checksum-verified and runnable. */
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
}
