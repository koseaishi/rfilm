package dev.rfilm.client.projection;

import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;

/// The "Projections" video setting.
public enum ProjectionQuality implements StringRepresentable {
    /// Raycast from the projector: the picture falls on every face it reaches, with shadows.
    FANCY("fancy"),
    /// Only faces turned straight towards the projector, the first block along each line of the beam.
    FAST("fast");

    public static final com.mojang.serialization.Codec<ProjectionQuality> CODEC = StringRepresentable.fromEnum(ProjectionQuality::values);

    private final String name;

    ProjectionQuality(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public Component caption() {
        return Component.translatable("options.rfilm.projection." + name);
    }
}
