package dev.rfilm.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rfilm.client.datagen.ModelOverrides;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelOverridesTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets");

    @Test
    void missingFileMeansNoOverrides() {
        assertEquals(Map.of(), ModelOverrides.read(Path.of("does/not/exist.json")));
    }

    @Test
    void readsOverrides(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("model_overrides.json");
        Files.writeString(file, "{\"block/projector\": \"rfilm:block/projector_hand\"}");
        assertEquals(Map.of("block/projector", Identifier.parse("rfilm:block/projector_hand")), ModelOverrides.read(file));
    }

    /// A replaced model is no longer generated, so a dangling replacement would leave the block without a model.
    @Test
    void projectOverridesPointAtExistingModelsAndTextures() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Identifier> entry : ModelOverrides.read(Path.of("model_overrides.json")).entrySet()) {
            Identifier id = entry.getValue();
            Path model = ASSETS.resolve(id.getNamespace()).resolve("models").resolve(id.getPath() + ".json");
            if (!Files.isRegularFile(model)) {
                problems.add(entry.getKey() + " -> missing model " + model);
                continue;
            }
            JsonObject json = JsonParser.parseString(Files.readString(model)).getAsJsonObject();
            if (!json.has("textures")) {
                continue;
            }
            for (Map.Entry<String, JsonElement> texture : json.getAsJsonObject("textures").entrySet()) {
                String ref = texture.getValue().getAsString();
                if (ref.startsWith("#")) {
                    continue;
                }
                Identifier tex = Identifier.parse(ref);
                if (tex.getNamespace().equals("minecraft")) {
                    continue;
                }
                Path png = ASSETS.resolve(tex.getNamespace()).resolve("textures").resolve(tex.getPath() + ".png");
                if (!Files.isRegularFile(png)) {
                    problems.add(id + " -> missing texture " + png);
                }
            }
        }
        assertTrue(problems.isEmpty(), "Broken model overrides: " + problems);
    }
}
