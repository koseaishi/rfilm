package dev.rfilm;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class LangTest {
    private static final Pattern KEY = Pattern.compile("Component\\.translatable\\(\\s*\"([^\"]*)\"\\s*[,)]");

    /// Every translation key the code passes to `Component.translatable` must exist in our en_us.json or vanilla's.
    @Test
    void allKeysTranslated() throws IOException {
        JsonObject rfilmLang = JsonParser.parseString(Files.readString(Path.of("src/main/generated/assets/rfilm/lang/en_us.json"))).getAsJsonObject();
        JsonObject vanillaLang;
        try (InputStream in = Objects.requireNonNull(LangTest.class.getResourceAsStream("/assets/minecraft/lang/en_us.json"),
            "vanilla en_us.json is not on the classpath")) {
            vanillaLang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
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
            if (!rfilmLang.has(key) && !vanillaLang.has(key)) {
                missing.add(key);
            }
        }
        assertTrue(missing.isEmpty(), "Untranslated keys: " + missing);
    }

    /// Sorted the same way as the generated file, so entries are easy to find.
    @Test
    void templateSorted() throws IOException {
        JsonObject template = JsonParser.parseString(Files.readString(Path.of("src/main/lang/en_us.json"))).getAsJsonObject();
        List<String> keys = new ArrayList<>(template.keySet());
        List<String> sorted = keys.stream().sorted().toList();
        assertEquals(sorted, keys, "src/main/lang/en_us.json is not sorted by key");
    }
}
