package dev.rfilm.client.projection;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.projection.ProjectionMath;
import dev.rfilm.projection.RaycastJob;
import dev.rfilm.projection.RaycastResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/// Keeps each visible projector's projection up to date (client thread). The blocks in front of a projector are
/// checked every second; when they change, the projection is recomputed: right away in fast mode, and at most every
/// [#FANCY_INTERVAL_TICKS] in fancy mode (the raycast). The light-dependent transparency is refreshed twice a
/// second.
public final class ProjectionManager {
    private static final int SCAN_INTERVAL_TICKS = 20;
    private static final int FANCY_INTERVAL_TICKS = 60;
    private static final int LIGHT_INTERVAL_TICKS = 10;
    private static final int FORGET_AFTER_TICKS = 100;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();

    private ProjectionManager() {
    }

    private static final class Entry {
        Direction facing;
        float[] tangents;
        @Nullable ProjectionQuality quality;
        int @Nullable [] occupancy;
        boolean dirty = true;
        long lastScan = NEVER;
        long lastCompute = NEVER;
        long lastBake = NEVER;
        long lastSeen;
        ProjectionRaycaster.@Nullable Pending pending;
        @Nullable ProjectionRaycaster pendingBy;
        @Nullable RaycastJob pendingJob;
        @Nullable ProjectionMesh mesh;
        boolean bakeNeeded;
        float @Nullable [] baked;

        Entry(Direction facing, float[] tangents) {
            this.facing = facing;
            this.tangents = tangents;
        }
    }

    /// Called while rendering a projector that shows a picture. Returns its baked geometry (see
    /// [ProjectionMesh#bake]), or null until it is first computed.
    public static float @Nullable [] request(BlockPos pos, Direction facing, double aspect) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        float[] tangents = ProjectionMath.tangents(aspect);
        Entry entry = ENTRIES.computeIfAbsent(pos.immutable(), p -> new Entry(facing, tangents));
        if (entry.facing != facing || !Arrays.equals(entry.tangents, tangents)) {
            entry.facing = facing;
            entry.tangents = tangents;
            entry.occupancy = null;
            entry.lastScan = NEVER;
            entry.lastCompute = NEVER;
            entry.dirty = true;
        }
        entry.lastSeen = level.getGameTime();
        return entry.baked;
    }

    /// Recomputes every projection (after the quality setting changed).
    public static void invalidateAll() {
        for (Entry entry : ENTRIES.values()) {
            entry.dirty = true;
            entry.lastCompute = NEVER;
        }
    }

    public static void clear() {
        ENTRIES.clear();
    }

    public static void tick(ClientLevel level) {
        long now = level.getGameTime();
        ProjectionQuality quality = ClientConfig.get().projection;
        boolean smooth = Minecraft.getInstance().options.ambientOcclusion().get();
        Iterator<Map.Entry<BlockPos, Entry>> it = ENTRIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Entry> e = it.next();
            BlockPos pos = e.getKey();
            Entry entry = e.getValue();
            if (now - entry.lastSeen > FORGET_AFTER_TICKS || now < entry.lastSeen) {
                it.remove();
                continue;
            }
            if (entry.quality != quality) {
                entry.quality = quality;
                entry.dirty = true;
                entry.lastCompute = NEVER;
            }
            if (now - entry.lastScan >= SCAN_INTERVAL_TICKS) {
                entry.lastScan = now;
                int[] occupancy = scan(level, pos, entry.facing);
                if (!Arrays.equals(occupancy, entry.occupancy)) {
                    entry.occupancy = occupancy;
                    entry.dirty = true;
                }
            }
            pollPending(entry);
            int[] occupancy = entry.occupancy;
            if (entry.dirty && entry.pending == null && occupancy != null) {
                compute(entry, occupancy, quality, now);
            }
            if (entry.mesh != null && (entry.bakeNeeded || now - entry.lastBake >= LIGHT_INTERVAL_TICKS)) {
                entry.baked = entry.mesh.bake(level, pos, entry.facing, smooth);
                entry.lastBake = now;
                entry.bakeNeeded = false;
            }
        }
    }

    private static void compute(Entry entry, int[] occupancy, ProjectionQuality quality, long now) {
        float tanX = entry.tangents[0];
        float tanY = entry.tangents[1];
        if (quality == ProjectionQuality.FAST) {
            entry.mesh = ProjectionMesh.fast(occupancy, tanX, tanY);
            entry.bakeNeeded = true;
            entry.dirty = false;
            return;
        }
        if (now - entry.lastCompute < FANCY_INTERVAL_TICKS) {
            return;
        }
        RaycastJob job = new RaycastJob(occupancy, ProjectionMath.candidateFaces(occupancy, tanX, tanY), tanX, tanY);
        ProjectionRaycaster raycaster = ProjectionCompute.get();
        entry.lastCompute = now;
        entry.dirty = false;
        try {
            entry.pending = raycaster.submit(job);
            entry.pendingBy = raycaster;
            entry.pendingJob = job;
        } catch (RuntimeException e) {
            ProjectionCompute.failed(raycaster, e);
            entry.dirty = true;
            entry.lastCompute = NEVER;
        }
    }

    private static void pollPending(Entry entry) {
        ProjectionRaycaster.Pending pending = entry.pending;
        RaycastJob job = entry.pendingJob;
        ProjectionRaycaster by = entry.pendingBy;
        if (pending == null || job == null || by == null) {
            return;
        }
        try {
            RaycastResult result = pending.poll();
            if (result == null) {
                return;
            }
            entry.mesh = ProjectionMesh.fancy(job, result);
            entry.bakeNeeded = true;
        } catch (Exception e) {
            ProjectionCompute.failed(by, e);
            entry.dirty = true;
            entry.lastCompute = NEVER;
        }
        entry.pending = null;
        entry.pendingBy = null;
        entry.pendingJob = null;
    }

    /// Which cells in front of the projector block the beam: blocks that hide what is behind them (solid render),
    /// so glass, leaves and the like let the picture through.
    public static int[] scan(ClientLevel level, BlockPos origin, Direction facing) {
        ScreenFrame frame = ScreenFrame.of(facing.getOpposite());
        Direction right = frame.right();
        Direction up = frame.up();
        int[] occupancy = ProjectionMath.emptyOccupancy();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int k = 0; k < ProjectionMath.SIZE_K; k++) {
            for (int b = -ProjectionMath.RANGE; b <= ProjectionMath.RANGE; b++) {
                for (int a = -ProjectionMath.RANGE; a <= ProjectionMath.RANGE; a++) {
                    if (a == 0 && b == 0 && k == 0) {
                        continue;
                    }
                    cursor.set(origin).move(right, a).move(up, b).move(facing, k);
                    if (level.getBlockState(cursor).isSolidRender()) {
                        ProjectionMath.setOccupied(occupancy, a, b, k);
                    }
                }
            }
        }
        return occupancy;
    }

    /// For tests and diagnostics: the mesh of the projector at `pos`, if computed.
    public static @Nullable ProjectionMesh meshAt(BlockPos pos) {
        Entry entry = ENTRIES.get(pos);
        return entry == null ? null : entry.mesh;
    }
}
