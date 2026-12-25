package dev.rfilm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/// Models are spread over hand-made files and datagen output, and textures get renamed in the editor, so a dangling
/// name only shows up in game as the magenta missing texture or model. This catches it at build time instead.
class ModelReferencesTest {
    private static final List<Path> ASSET_ROOTS = List.of(
        Path.of("src/main/resources/assets/rfilm"), Path.of("src/main/generated/assets/rfilm"));
    private static final Path TEXTURES = Path.of("src/main/resources/assets/rfilm/textures");

    @Test
    void everyModelTextureExists() throws IOException {
        List<String> missing = new ArrayList<>();
        for (Path file : jsonFiles("models")) {
            JsonObject model = read(file);
            if (!model.has("textures")) {
                continue;
            }
            for (Map.Entry<String, JsonElement> entry : model.getAsJsonObject("textures").entrySet()) {
                String ref = entry.getValue().getAsString();
                String path = ownPath(ref);
                if (path != null && !Files.isRegularFile(TEXTURES.resolve(path + ".png"))) {
                    missing.add(file.getFileName() + " -> " + ref);
                }
            }
        }
        assertTrue(missing.isEmpty(), "Missing textures: " + missing);
    }

    @Test
    void everyReferencedModelExists() throws IOException {
        Set<String> models = new HashSet<>();
        for (Path file : jsonFiles("models")) {
            String relative = file.toString().replace('\\', '/');
            models.add(relative.substring(relative.indexOf("/models/") + "/models/".length(), relative.length() - ".json".length()));
        }
        assertTrue(models.contains("block/projector"), "the projector's hand-made model is missing");
        List<String> missing = new ArrayList<>();
        for (String dir : List.of("models", "blockstates", "items")) {
            for (Path file : jsonFiles(dir)) {
                collectModelRefs(read(file), dir.equals("models") ? "parent" : "model", file, models, missing);
            }
        }
        assertTrue(missing.isEmpty(), "Missing models: " + missing);
    }

    private static void collectModelRefs(JsonElement json, String key, Path file, Set<String> models, List<String> missing) {
        if (json.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject().entrySet()) {
                if (entry.getKey().equals(key) && entry.getValue().isJsonPrimitive()) {
                    String path = ownPath(entry.getValue().getAsString());
                    if (path != null && !models.contains(path)) {
                        missing.add(file.getFileName() + " -> " + entry.getValue().getAsString());
                    }
                } else {
                    collectModelRefs(entry.getValue(), key, file, models, missing);
                }
            }
        } else if (json.isJsonArray()) {
            for (JsonElement element : json.getAsJsonArray()) {
                collectModelRefs(element, key, file, models, missing);
            }
        }
    }

    /// The path of an id in this mod's namespace, or null for texture variables and other mods' (vanilla's) assets.
    private static @Nullable String ownPath(String ref) {
        return ref.startsWith(Rfilm.MOD_ID + ":") ? ref.substring(Rfilm.MOD_ID.length() + 1) : null;
    }

    private static List<Path> jsonFiles(String dir) throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path root : ASSET_ROOTS) {
            Path folder = root.resolve(dir);
            if (!Files.isDirectory(folder)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(folder)) {
                walk.filter(p -> p.toString().endsWith(".json")).forEach(files::add);
            }
        }
        assertFalse(files.isEmpty() && dir.equals("models"), "no models found; is the working directory the project root?");
        return files;
    }

    private static JsonObject read(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
}
