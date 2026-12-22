package dev.rfilm.client.projection;

import com.mojang.serialization.Codec;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;

public enum ProjectionQuality implements StringRepresentable {
    FANCY("fancy"),
    FAST("fast");

    public static final Codec<ProjectionQuality> CODEC = StringRepresentable.fromEnum(ProjectionQuality::values);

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
