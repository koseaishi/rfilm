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
/// be fully opaque or fully clear. Datagen models refer to these names without checking them.
class SpeakerTextureTest {
    private static final Path BLOCK_TEXTURES = Path.of("src/main/resources/assets/rfilm/textures/block");
    private static final int VARIANTS = 3;

    @Test
    void everySpeakerTextureExists() {
        List<String> names = new ArrayList<>();
        for (String face : List.of("front", "back", "side", "top", "bottom")) {
            names.add("speaker_small_" + face);
        }
        for (String face : List.of("front", "back", "side_left", "side_right")) {
            for (String half : List.of("upper", "lower")) {
                names.add("speaker_medium_" + face + "_" + half);
            }
        }
        names.add("speaker_medium_top");
        names.add("speaker_medium_bottom");
        for (String face : List.of("front", "back", "top", "bottom")) {
            for (String cell : List.of("left", "right")) {
                names.add("speaker_large_" + face + "_" + cell);
            }
        }
        names.add("speaker_large_side_left");
        names.add("speaker_large_side_right");

        List<String> missing = new ArrayList<>();
        for (String name : names) {
            for (int v = 1; v <= VARIANTS; v++) {
                String file = name + "_" + v + ".png";
                if (!Files.isRegularFile(BLOCK_TEXTURES.resolve(file))) {
                    missing.add(file);
                }
            }
        }
        assertTrue(missing.isEmpty(), "Missing speaker textures: " + missing);
    }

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
