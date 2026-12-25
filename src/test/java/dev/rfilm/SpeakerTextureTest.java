package dev.rfilm;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

/// Speakers render in the solid layer, where a partly transparent pixel shows up as a hole or a speck, so the art must
/// be fully opaque or fully clear.
class SpeakerTextureTest {
    private static final Path BLOCK_TEXTURES = Path.of("src/main/resources/assets/rfilm/textures/block");

    @Test
    void speakerTexturesAreSixteenSquareWithoutPartialAlpha() throws IOException {
        List<Path> files;
        try (Stream<Path> list = Files.list(BLOCK_TEXTURES)) {
            files = list.filter(p -> p.getFileName().toString().matches("speaker_.*\\.png")).sorted().toList();
        }
        assertFalse(files.isEmpty(), "no speaker textures found");
        List<String> problems = new ArrayList<>();
        for (Path file : files) {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image.getWidth() != 16 || image.getHeight() != 16) {
                problems.add(file.getFileName() + " is " + image.getWidth() + "x" + image.getHeight());
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int alpha = image.getRGB(x, y) >>> 24;
                    if (alpha != 0 && alpha != 255) {
                        problems.add(file.getFileName() + " (" + x + "," + y + ") alpha " + alpha);
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), "Bad speaker textures: " + problems);
    }
}
