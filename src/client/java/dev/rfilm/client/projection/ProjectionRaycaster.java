package dev.rfilm.client.projection;

import org.jspecify.annotations.Nullable;

/// [#submit] and polling happen on the client thread.
public interface ProjectionRaycaster extends AutoCloseable {
    String name();

    Pending submit(RaycastJob job);

    @Override
    void close();

    interface Pending {
        @Nullable RaycastResult poll() throws Exception;
    }
}
