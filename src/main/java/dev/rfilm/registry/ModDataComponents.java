package dev.rfilm.registry;

import dev.rfilm.Rfilm;
import dev.rfilm.item.RemoteData;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModDataComponents {
    public static final DataComponentType<RemoteData> REMOTE = Registry.register(
        BuiltInRegistries.DATA_COMPONENT_TYPE,
        Rfilm.id("remote"),
        DataComponentType.<RemoteData>builder().persistent(RemoteData.CODEC).networkSynchronized(RemoteData.STREAM_CODEC).build()
    );

    private ModDataComponents() {
    }

    public static void init() {
    }
}
