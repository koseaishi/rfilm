package dev.rfilm.client.media;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.DoubleConsumer;

public final class FileHasher {
    private FileHasher() {
    }

    public static String sha256(Path file) throws IOException {
        return sha256(file, p -> {
        });
    }

    /// Hashes a file, reporting progress (0..1) as it goes.
    public static String sha256(Path file, DoubleConsumer progress) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        long size = Math.max(1L, Files.size(file));
        long read = 0;
        byte[] buffer = new byte[1 << 20];
        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
                read += n;
                progress.accept(Math.min(1.0, read / (double) size));
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
