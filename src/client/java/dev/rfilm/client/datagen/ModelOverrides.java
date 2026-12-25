package dev.rfilm.client.datagen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/// Hand-made models that replace generated ones, so placeholder geometry can be swapped out without touching the
/// providers. Keys are generated model paths such as `block/projector` or `item/rhone`; values are model identifiers,
/// usually hand-made models under `src/main/resources`. A replaced model is not generated at all.
public final class ModelOverrides {
    public static final String FILE_PROPERTY = "rfilm.datagen.modelOverrides";

    private static @Nullable Map<String, Identifier> loaded;

    private ModelOverrides() {
    }

    public static Map<String, Identifier> get() {
        Map<String, Identifier> result = loaded;
        if (result == null) {
            String file = System.getProperty(FILE_PROPERTY);
            result = file == null ? Map.of() : read(Path.of(file));
            loaded = result;
        }
        return result;
    }

    public static Map<String, Identifier> read(Path file) {
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            Map<String, Identifier> result = new TreeMap<>();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                result.put(entry.getKey(), Identifier.parse(entry.getValue().getAsString()));
            }
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
