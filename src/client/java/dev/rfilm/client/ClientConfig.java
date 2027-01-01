package dev.rfilm.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.rfilm.Rfilm;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static @Nullable ClientConfig instance;

    public static final int MIN_SUBTITLE_SIZE = 40;
    public static final int MAX_SUBTITLE_SIZE = 400;

    public boolean subtitles = false;
    public String subtitleLanguage = "en";
    public int subtitleSizePercent = 100;
    public int maxVideoHeight = 1080;
    public boolean hardwareDecoding = true;
    public int screenViewDistance = 96;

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

    public float subtitleScale() {
        return subtitleSizePercent / 100.0F;
    }

    private ClientConfig sanitize() {
        subtitleSizePercent = Math.clamp(subtitleSizePercent, MIN_SUBTITLE_SIZE, MAX_SUBTITLE_SIZE);
        maxVideoHeight = Math.clamp(maxVideoHeight, 144, 2160);
        screenViewDistance = Math.clamp(screenViewDistance, 16, 512);
        if (subtitleLanguage == null || subtitleLanguage.isBlank()) {
            subtitleLanguage = "en";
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
