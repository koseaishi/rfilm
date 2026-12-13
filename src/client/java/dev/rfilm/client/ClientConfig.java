package dev.rfilm.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/// Per-player client settings, stored in `config/rfilm-client.json`.
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static @Nullable ClientConfig instance;

    /// Show soft subtitles when the media has them.
    public boolean subtitles = true;
    /// Preferred subtitle language (BCP 47 prefix such as "en").
    public String subtitleLanguage = "en";
    /// Maximum decoded video height; higher resolution media is scaled down (never pixelated).
    public int maxVideoHeight = 1080;
    /// Ask ffmpeg to decode on the GPU when possible.
    public boolean hardwareDecoding = true;
    /// Block entity render distance for screens; beyond it screens show their (black) block model.
    public int screenViewDistance = 96;
    /// How projectors draw their picture (the "Projections" video setting).
    public dev.rfilm.client.projection.ProjectionQuality projection = dev.rfilm.client.projection.ProjectionQuality.FANCY;

    public static ClientConfig get() {
        if (instance == null) {
            instance = load();
        }
        return instance;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("rfilm-client.json");
    }

    private static ClientConfig load() {
        Path path = path();
        if (Files.isRegularFile(path)) {
            try {
                ClientConfig config = GSON.fromJson(Files.readString(path), ClientConfig.class);
                if (config != null) {
                    return config.sanitize();
                }
            } catch (Exception e) {
                Rfilm.LOGGER.warn("Could not read {}, using defaults", path, e);
            }
        }
        ClientConfig config = new ClientConfig();
        config.save();
        return config;
    }

    private ClientConfig sanitize() {
        maxVideoHeight = Math.clamp(maxVideoHeight, 144, 2160);
        screenViewDistance = Math.clamp(screenViewDistance, 16, 512);
        if (subtitleLanguage == null || subtitleLanguage.isBlank()) {
            subtitleLanguage = "en";
        }
        if (projection == null) {
            projection = dev.rfilm.client.projection.ProjectionQuality.FANCY;
        }
        return this;
    }

    public void save() {
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(this));
        } catch (IOException e) {
            Rfilm.LOGGER.warn("Could not save {}", path(), e);
        }
    }
}
