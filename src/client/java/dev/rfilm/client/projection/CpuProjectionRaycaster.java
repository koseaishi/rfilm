package dev.rfilm.client.projection;

import dev.rfilm.projection.CpuRaycaster;
import dev.rfilm.projection.RaycastJob;
import dev.rfilm.projection.RaycastResult;

import java.util.concurrent.CompletableFuture;

/// The fallback: the raycast in Java, on the projection worker thread.
final class CpuProjectionRaycaster implements ProjectionRaycaster {
    @Override
    public String name() {
        return "CPU";
    }

    @Override
    public Pending submit(RaycastJob job) {
        CompletableFuture<RaycastResult> future = CompletableFuture.supplyAsync(() -> CpuRaycaster.run(job), ProjectionCompute.WORKER);
        return () -> future.isDone() ? future.join() : null;
    }

    @Override
    public void close() {
    }
}
