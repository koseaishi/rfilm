package dev.rfilm.client.projection;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.rfilm.Rfilm;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/// Chooses where projection raycasts run, matching the game's renderer:
///
/// - OpenGL renderer with compute shaders (GL 4.3): a compute shader in the game's context.
/// - Vulkan renderer (or OpenGL without compute): a compute shader on a small Vulkan device of our own.
/// - Otherwise, or after any GPU failure: the same raycast on the CPU.
///
/// Client thread only, except for work handed to [#WORKER].
public final class ProjectionCompute {
    /// The thread for CPU raycasts and for everything Vulkan.
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "rfilm-projection");
        thread.setDaemon(true);
        return thread;
    });

    private static @Nullable ProjectionRaycaster active;
    private static @Nullable CompletableFuture<VkProjectionRaycaster> vulkanStarting;
    private static final CpuProjectionRaycaster CPU = new CpuProjectionRaycaster();

    private ProjectionCompute() {
    }

    /// The raycaster to use now. While a GPU one is starting, the CPU one fills in.
    public static ProjectionRaycaster get() {
        if (active != null) {
            return active;
        }
        if (vulkanStarting != null) {
            if (!vulkanStarting.isDone()) {
                return CPU;
            }
            ProjectionRaycaster started;
            try {
                started = vulkanStarting.join();
            } catch (Exception e) {
                Rfilm.LOGGER.warn("Vulkan compute is not available for projections, using the CPU", e);
                started = CPU;
            }
            vulkanStarting = null;
            return use(started);
        }
        String renderer = RenderSystem.getDevice().getDeviceInfo().backendName();
        if (!Boolean.getBoolean("rfilm.projection.cpu")) {
            if ("OpenGL".equals(renderer)) {
                try {
                    if (GlProjectionRaycaster.supported()) {
                        return use(GlProjectionRaycaster.create());
                    }
                    Rfilm.LOGGER.info("OpenGL without compute shaders, trying Vulkan compute for projections");
                } catch (RuntimeException e) {
                    Rfilm.LOGGER.warn("OpenGL compute is not available for projections", e);
                }
            }
            vulkanStarting = CompletableFuture.supplyAsync(VkProjectionRaycaster::create, WORKER);
            return CPU;
        }
        return use(CPU);
    }

    private static ProjectionRaycaster use(ProjectionRaycaster raycaster) {
        active = raycaster;
        Rfilm.LOGGER.info("Projections are computed with {}", raycaster.name());
        return raycaster;
    }

    /// A GPU raycast failed: use the CPU from now on.
    public static void failed(ProjectionRaycaster raycaster, Throwable error) {
        if (raycaster == CPU) {
            return;
        }
        Rfilm.LOGGER.warn("{} failed, computing projections on the CPU from now on", raycaster.name(), error);
        if (active == raycaster) {
            raycaster.close();
            use(CPU);
        }
    }

    /// Releases the GPU raycaster (game shutdown). Waits briefly for the worker to finish with it.
    public static void shutdown() {
        if (active != null) {
            active.close();
        }
        active = null;
        WORKER.shutdown();
        try {
            if (!WORKER.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS)) {
                Rfilm.LOGGER.warn("Projection worker did not stop");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /// The CPU raycaster, for comparisons in tests.
    public static ProjectionRaycaster cpu() {
        return CPU;
    }

    /// Name of the raycaster in use, or null before the first projection.
    public static @Nullable String activeName() {
        return active == null ? null : active.name();
    }
}
