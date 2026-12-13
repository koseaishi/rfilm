package dev.rfilm.client.projection;

import dev.rfilm.projection.RaycastJob;
import dev.rfilm.projection.RaycastResult;
import org.jspecify.annotations.Nullable;

/// Runs projection raycasts somewhere (GPU or CPU). [#submit] and polling happen on the client thread.
public interface ProjectionRaycaster extends AutoCloseable {
    /// Short name for logs, such as "Vulkan compute".
    String name();

    Pending submit(RaycastJob job);

    @Override
    void close();

    interface Pending {
        /// The result once it is ready, null before. Throws if the job failed.
        @Nullable RaycastResult poll() throws Exception;
    }
}
