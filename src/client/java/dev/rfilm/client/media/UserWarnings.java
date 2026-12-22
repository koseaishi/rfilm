package dev.rfilm.client.media;

import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/// Lets media code, which runs off the render thread and in unit tests, show warnings in chat without depending on
/// the game being up.
public final class UserWarnings {
    private static volatile Consumer<Component> sink = _ -> {
    };

    private UserWarnings() {
    }

    public static void setSink(Consumer<Component> newSink) {
        sink = newSink;
    }

    static void send(Component message) {
        sink.accept(message);
    }
}
