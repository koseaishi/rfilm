package dev.rfilm;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/// Every translation key the code uses (and every block and item name) must exist in en_us.json.
class LangCoverageTest {
    private static final Pattern KEY = Pattern.compile("\"((?:gui|screen|message|itemGroup)\\.rfilm[a-z0-9_.]*)\"");
    private static final Pattern REGISTERED = Pattern.compile("register(?:Block|Item)?\\(\\s*\"([a-z0-9_]+)\"");

    @Test
    void allKeysTranslated() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/rfilm/lang/en_us.json"))).getAsJsonObject();
        TreeSet<String> used = new TreeSet<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("src/client/java"))) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String text = Files.readString(file);
                    Matcher m = KEY.matcher(text);
                    while (m.find()) {
                        used.add(m.group(1));
                    }
                }
            }
        }
        assertTrue(used.size() > 30, "key scan found too few keys: " + used);
        List<String> missing = new ArrayList<>();
        for (String key : used) {
            if (!lang.has(key)) {
                missing.add(key);
            }
        }
        assertTrue(missing.isEmpty(), "Untranslated keys: " + missing);
    }

    @Test
    void blocksAndItemsNamed() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/rfilm/lang/en_us.json"))).getAsJsonObject();
        List<String> missing = new ArrayList<>();
        for (String block : List.of("rtv_small", "rtv_large", "screen_panel", "projector", "speaker_small", "speaker_medium", "speaker_large",
            "technicolor_torch")) {
            if (!lang.has("block.rfilm." + block)) {
                missing.add(block);
            }
        }
        for (String item : List.of("rhone", "rremote", "zillion_technicolor_torches")) {
            if (!lang.has("item.rfilm." + item)) {
                missing.add(item);
            }
        }
        assertTrue(missing.isEmpty(), "Unnamed: " + missing);
    }
}
