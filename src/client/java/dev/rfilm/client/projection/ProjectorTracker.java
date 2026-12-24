package dev.rfilm.client.projection;

import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.multiblock.ScreenFrame;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/// Every projector in a client level. Each keeps the chunk sections its beam's grid covers tracked in the level's
/// shared [OccluderStore], and its mesh is rebuilt (lazily, when it is next drawn) once a block or the light around it
/// changes, or once the chunks around it are loaded or unloaded.
///
/// Client thread only.
public final class ProjectorTracker {
    /// Sections spanned by a beam's grid along each axis: 31 blocks reach at most 3 sections.
    static final int TABLE_SIZE = 3;
    static final int TABLE_ENTRIES = TABLE_SIZE * TABLE_SIZE * TABLE_SIZE;

    private final ClientLevel level;
    private final OccluderStore store = new OccluderStore();
    private final Map<BlockPos, Projector> projectors = new HashMap<>();
    private boolean smoothLighting = true;

    public ProjectorTracker(ClientLevel level) {
        this.level = level;
    }

    /// Implemented on [ClientLevel] by a mixin.
    public interface Holder {
        ProjectorTracker rfilm$projectorTracker();
    }

    public static ProjectorTracker of(ClientLevel level) {
        return ((Holder) level).rfilm$projectorTracker();
    }

    static final class Projector {
        final BlockPos pos;
        final Direction facing;
        final Direction right;
        final Direction up;
        /// The grid's bounds in world blocks, and the same grown by a block: the mesh samples light up to there.
        final BlockPos gridMin;
        final BlockPos gridMax;
        final BlockPos lightMin;
        final BlockPos lightMax;
        /// The section the shader's table of slots starts at.
        final SectionPos tableOrigin;
        final LongArrayList sections = new LongArrayList();
        boolean meshDirty = true;
        @Nullable ProjectionMesh mesh;

        Projector(BlockPos pos, Direction facing) {
            this.pos = pos;
            this.facing = facing;
            ScreenFrame frame = ScreenFrame.of(facing.getOpposite());
            this.right = frame.right();
            this.up = frame.up();
            int r = ProjectionMath.RANGE;
            BlockPos a = toWorld(-r, -r, 0);
            BlockPos b = toWorld(r, r, r);
            this.gridMin = BlockPos.min(a, b);
            this.gridMax = BlockPos.max(a, b);
            this.lightMin = gridMin.offset(-1, -1, -1);
            this.lightMax = gridMax.offset(1, 1, 1);
            this.tableOrigin = SectionPos.of(gridMin);
        }

        BlockPos toWorld(int a, int b, int k) {
            return pos.relative(right, a).relative(up, b).relative(facing, k);
        }

        int tableIndex(int sectionX, int sectionY, int sectionZ) {
            return ((sectionX - tableOrigin.x()) * TABLE_SIZE + (sectionY - tableOrigin.y())) * TABLE_SIZE + (sectionZ - tableOrigin.z());
        }

        boolean gridTouches(SectionPos section) {
            return overlaps(gridMin, gridMax, section);
        }

        boolean lightTouches(SectionPos section) {
            return overlaps(lightMin, lightMax, section);
        }

        boolean lightTouches(ChunkPos chunk) {
            return chunk.getMaxBlockX() >= lightMin.getX() && chunk.getMinBlockX() <= lightMax.getX()
                && chunk.getMaxBlockZ() >= lightMin.getZ() && chunk.getMinBlockZ() <= lightMax.getZ();
        }

        boolean lightContains(BlockPos block) {
            return block.getX() >= lightMin.getX() && block.getX() <= lightMax.getX() && block.getY() >= lightMin.getY()
                && block.getY() <= lightMax.getY() && block.getZ() >= lightMin.getZ() && block.getZ() <= lightMax.getZ();
        }

        private static boolean overlaps(BlockPos min, BlockPos max, SectionPos section) {
            return section.maxBlockX() >= min.getX() && section.minBlockX() <= max.getX() && section.maxBlockY() >= min.getY()
                && section.minBlockY() <= max.getY() && section.maxBlockZ() >= min.getZ() && section.minBlockZ() <= max.getZ();
        }

        /// The GPU slot of each section of the shader's table, in table order.
        int[] slotTable(OccluderStore store) {
            int[] slots = new int[TABLE_ENTRIES];
            for (int i = 0; i < sections.size(); i++) {
                SectionPos section = SectionPos.of(sections.getLong(i));
                slots[tableIndex(section.x(), section.y(), section.z())] = store.slot(sections.getLong(i));
            }
            return slots;
        }
    }

    public void add(BlockPos pos, Direction facing) {
        Projector existing = projectors.get(pos);
        if (existing != null) {
            if (existing.facing == facing) {
                return;
            }
            remove(pos);
        }
        Projector projector = new Projector(pos.immutable(), facing);
        SectionPos min = SectionPos.of(projector.gridMin);
        SectionPos max = SectionPos.of(projector.gridMax);
        for (int x = min.x(); x <= max.x(); x++) {
            for (int z = min.z(); z <= max.z(); z++) {
                for (int y = Math.max(min.y(), level.getMinSectionY()); y <= Math.min(max.y(), level.getMaxSectionY()); y++) {
                    long section = SectionPos.asLong(x, y, z);
                    store.retain(section);
                    projector.sections.add(section);
                }
            }
        }
        projectors.put(projector.pos, projector);
    }

    public void remove(BlockPos pos) {
        Projector projector = projectors.remove(pos);
        if (projector != null) {
            projector.sections.forEach(store::release);
        }
    }

    public void onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState) {
        Projector projector = projectors.get(pos);
        if (projector != null && newState.hasProperty(ProjectorBlock.FACING) && newState.getValue(ProjectorBlock.FACING) != projector.facing) {
            add(pos, newState.getValue(ProjectorBlock.FACING));
        }
        boolean occludes = newState.isSolidRender();
        if (oldState.isSolidRender() == occludes) {
            return;
        }
        store.set(pos.getX(), pos.getY(), pos.getZ(), occludes);
        // Even outside a grid the block counts: lighting at the grid's edge looks past it.
        for (Projector p : projectors.values()) {
            if (p.lightContains(pos)) {
                p.meshDirty = true;
            }
        }
    }

    public void onLightChanged(SectionPos section) {
        for (Projector projector : projectors.values()) {
            if (projector.lightTouches(section)) {
                projector.meshDirty = true;
            }
        }
    }

    /// For chunks loaded, replaced with new data, or unloaded: their blocks all changed at once.
    public void onChunkChanged(ChunkPos chunk) {
        for (Projector projector : projectors.values()) {
            if (!projector.lightTouches(chunk)) {
                continue;
            }
            projector.meshDirty = true;
            for (int i = 0; i < projector.sections.size(); i++) {
                long section = projector.sections.getLong(i);
                if (SectionPos.x(section) == chunk.x() && SectionPos.z(section) == chunk.z()) {
                    store.rescan(section);
                }
            }
        }
    }

    /// Reads the sections that need it from the level. Runs before each frame rather than on change, as chunk and block
    /// entity events arrive while a chunk is still being set up.
    void update() {
        boolean smooth = Minecraft.getInstance().options.ambientOcclusion().get();
        if (smooth != smoothLighting) {
            smoothLighting = smooth;
            projectors.values().forEach(p -> p.meshDirty = true);
        }
        if (store.unscanned().isEmpty()) {
            return;
        }
        for (long section : store.unscanned().toLongArray()) {
            if (store.fill(section, scan(section))) {
                SectionPos pos = SectionPos.of(section);
                for (Projector projector : projectors.values()) {
                    if (projector.gridTouches(pos)) {
                        projector.meshDirty = true;
                    }
                }
            }
        }
    }

    private int[] scan(long section) {
        int[] words = new int[OccluderStore.WORDS_PER_SECTION];
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.x(section), SectionPos.z(section));
        if (chunk == null) {
            return words;
        }
        LevelChunkSection blocks = chunk.getSection(level.getSectionIndexFromSectionY(SectionPos.y(section)));
        // The palette check skips most sections (air, water, stone with nothing see-through, ...) without reading a block.
        if (blocks.hasOnlyAir() || !blocks.maybeHas(BlockState::isSolidRender)) {
            return words;
        }
        for (int y = 0; y < SectionPos.SECTION_SIZE; y++) {
            for (int z = 0; z < SectionPos.SECTION_SIZE; z++) {
                for (int x = 0; x < SectionPos.SECTION_SIZE; x++) {
                    if (blocks.getBlockState(x, y, z).isSolidRender()) {
                        int bit = OccluderStore.bitIndex(x, y, z);
                        words[bit >>> 5] |= 1 << (bit & 31);
                    }
                }
            }
        }
        return words;
    }

    /// The projector's mesh, rebuilt first if anything it depends on changed.
    ProjectionMesh mesh(Projector projector) {
        ProjectionMesh mesh = projector.mesh;
        if (mesh != null && !projector.meshDirty) {
            return mesh;
        }
        // Every face of the full 16:9 frame, so the mesh does not depend on the picture's shape.
        float[] frame = ProjectionMath.tangents(16.0 / 9.0);
        int[] faces = ProjectionMath.candidateFaces(cells(projector), frame[0], frame[1]);
        mesh = ProjectionMesh.build(faces, face -> cornerLights(projector, face));
        projector.mesh = mesh;
        projector.meshDirty = false;
        return mesh;
    }

    /// The grid's cells, with the sections looked up once rather than for every cell.
    private ProjectionMath.Cells cells(Projector projector) {
        int[] @Nullable [] table = new int[TABLE_ENTRIES][];
        for (int i = 0; i < projector.sections.size(); i++) {
            long section = projector.sections.getLong(i);
            table[projector.tableIndex(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section))] = store.words(section);
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        return (a, b, k) -> {
            cursor.set(projector.pos).move(projector.right, a).move(projector.up, b).move(projector.facing, k);
            int[] words = table[projector.tableIndex(SectionPos.blockToSectionCoord(cursor.getX()), SectionPos.blockToSectionCoord(cursor.getY()),
                SectionPos.blockToSectionCoord(cursor.getZ()))];
            if (words == null) {
                return false;
            }
            int bit = OccluderStore.bitIndex(cursor.getX(), cursor.getY(), cursor.getZ());
            return (words[bit >>> 5] & 1 << (bit & 31)) != 0;
        };
    }

    /// Light in front of the face, sampled at its corners like smooth lighting (or once per face without it).
    private int[] cornerLights(Projector projector, int face) {
        int d = ProjectionMath.faceDirection(face);
        BlockPos cell = projector.toWorld(ProjectionMath.faceA(face), ProjectionMath.faceB(face), ProjectionMath.faceK(face));
        BlockPos front = cell.offset(toWorldStep(projector, ProjectionMath.NORMALS[d]));
        int ownBlock = level.getBrightness(LightLayer.BLOCK, front);
        int ownSky = level.getBrightness(LightLayer.SKY, front);
        int[] lights = new int[4];
        if (!smoothLighting) {
            Arrays.fill(lights, LightCoordsUtil.pack(ownBlock, ownSky));
            return lights;
        }
        BlockPos t1 = toWorldStep(projector, ProjectionMath.TANGENT_1[d]);
        BlockPos t2 = toWorldStep(projector, ProjectionMath.TANGENT_2[d]);
        for (int c = 0; c < 4; c++) {
            BlockPos e1 = (c & 1) == 0 ? t1.multiply(-1) : t1;
            BlockPos e2 = (c & 2) == 0 ? t2.multiply(-1) : t2;
            int block = ownBlock;
            int sky = ownSky;
            int samples = 1;
            for (BlockPos sample : new BlockPos[]{front.offset(e1), front.offset(e2), front.offset(e1).offset(e2)}) {
                // Like smooth lighting: blocks that light cannot enter do not darken the corner.
                if (level.getBlockState(sample).isSolidRender()) {
                    continue;
                }
                block += level.getBrightness(LightLayer.BLOCK, sample);
                sky += level.getBrightness(LightLayer.SKY, sample);
                samples++;
            }
            lights[c] = LightCoordsUtil.smoothPack(Math.round(block * 16.0F / samples), Math.round(sky * 16.0F / samples));
        }
        return lights;
    }

    private static BlockPos toWorldStep(Projector projector, int[] local) {
        return BlockPos.ZERO.relative(projector.right, local[0]).relative(projector.up, local[1]).relative(projector.facing, local[2]);
    }

    OccluderStore store() {
        return store;
    }

    @Nullable Projector get(BlockPos pos) {
        return projectors.get(pos);
    }

    /// For tests: whether a projector is tracked at `pos`, and how many quads its mesh has (-1 before it is built).
    public boolean isTracked(BlockPos pos) {
        return projectors.containsKey(pos);
    }

    public int quadCount(BlockPos pos) {
        Projector projector = projectors.get(pos);
        if (projector == null || projector.mesh == null || projector.meshDirty) {
            return -1;
        }
        return projector.mesh.quadCount();
    }

    /// For tests: how many sections are tracked for all of the level's projectors together.
    public int trackedSections() {
        return store.sectionCount();
    }

    /// For tests: whether the shared store has the block at `pos` as occluding.
    public boolean occludes(BlockPos pos) {
        int[] words = store.words(SectionPos.asLong(pos));
        if (words == null) {
            return false;
        }
        int bit = OccluderStore.bitIndex(pos.getX(), pos.getY(), pos.getZ());
        return (words[bit >>> 5] & 1 << (bit & 31)) != 0;
    }
}
