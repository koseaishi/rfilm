package dev.rfilm.client.projection;

import java.util.concurrent.CompletableFuture;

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
