package dev.rfilm.client.projection;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.rfilm.Rfilm;
import dev.rfilm.client.render.SubtitleTexture;
import dev.rfilm.client.render.VideoTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.CommonColors;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/// Draws the projections asked for while the level's block entities were extracted, right after the level's solid
/// geometry, so translucent blocks and water in front of a picture still cover it. Uploads happen in [#prepare], before
/// the frame's render passes start; [#draw] only records the draws.
///
/// Render thread only.
public final class ProjectionRenderer {
    /// Opacity in complete darkness and in full light: the projection stands out more the darker it is.
    private static final float DARK_ALPHA = 0.9F;
    private static final float BRIGHT_ALPHA = 0.1F;
    private static final int SLOT_BYTES = OccluderStore.WORDS_PER_SECTION * Integer.BYTES;
    private static final int INITIAL_SLOTS = 64;
    private static final int SLOT_VECTORS = (ProjectorTracker.TABLE_ENTRIES + 3) / 4;
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_COLOR_LIGHTMAP;

    private static final BindGroupLayout BEAM = BindGroupLayout.builder()
        .withUniform("Projector", UniformType.UNIFORM_BUFFER)
        .withUniform("Occluders", UniformType.TEXEL_BUFFER, GpuFormat.R32_UINT)
        .build();

    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
        .withLocation(Rfilm.id("pipeline/projection"))
        .withVertexShader(Rfilm.id("core/projection"))
        .withFragmentShader(Rfilm.id("core/projection"))
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
        .withBindGroupLayout(BEAM)
        .withShaderDefine("RANGE", ProjectionMath.RANGE)
        .withShaderDefine("APEX_Z", ProjectionMath.APEX_Z)
        .withShaderDefine("MIN_DEPTH", ProjectionMath.MIN_DEPTH)
        .withShaderDefine("DARK_ALPHA", DARK_ALPHA)
        .withShaderDefine("BRIGHT_ALPHA", BRIGHT_ALPHA)
        .withShaderDefine("WORDS_PER_SECTION", OccluderStore.WORDS_PER_SECTION)
        .withShaderDefine("TABLE_SIZE", ProjectorTracker.TABLE_SIZE)
        .withShaderDefine("SLOT_VECTORS", SLOT_VECTORS)
        .withVertexBinding(0, FORMAT)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        // The beam's frame need not be right-handed in the world, so the winding says nothing.
        .withCull(false)
        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build();

    private static final int UNIFORM_SIZE = uniformSize();

    private record Request(float tanX, float tanY, VideoTexture texture, SubtitleTexture subtitles) {
    }

    private record Draw(BlockPos pos, GpuProjector gpu, VideoTexture texture, SubtitleTexture subtitles) {
    }

    private static final class GpuProjector implements AutoCloseable {
        final GpuBuffer uniform;
        @Nullable GpuBuffer vertices;
        @Nullable ProjectionMesh uploadedMesh;
        int indexCount;
        float tanX = Float.NaN;
        float tanY = Float.NaN;

        GpuProjector(GpuDevice device, BlockPos pos) {
            uniform = device.createBuffer(() -> "rfilm projector " + pos.toShortString(), GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST,
                UNIFORM_SIZE);
        }

        @Override
        public void close() {
            uniform.close();
            if (vertices != null) {
                vertices.close();
            }
        }
    }

    private static final Map<BlockPos, Request> REQUESTS = new HashMap<>();
    private static final Map<BlockPos, SubtitleTexture> SUBTITLES = new HashMap<>();
    private static final Map<ProjectorTracker.Projector, GpuProjector> GPU = new IdentityHashMap<>();
    private static final List<Draw> DRAWS = new ArrayList<>();
    private static @Nullable GpuBuffer occluders;
    private static int occluderSlots;
    /// The tracker whose state the GPU copies above mirror. Weak, so this static state never keeps a level alive.
    private static WeakReference<@Nullable ProjectorTracker> mirrored = new WeakReference<>(null);

    private ProjectionRenderer() {
    }

    /// Asks for the projector at `pos` to be drawn this frame, showing `texture` with `subtitle` over it. Called while
    /// render states are extracted, which is when the subtitle layer can be drawn (see [SubtitleTexture]).
    public static void request(BlockPos pos, double aspect, VideoTexture texture, @Nullable String subtitle) {
        BlockPos key = pos.immutable();
        SubtitleTexture subtitles = SUBTITLES.get(key);
        if (subtitles == null || !subtitles.fits(aspect)) {
            if (subtitles != null) {
                subtitles.close();
            }
            subtitles = new SubtitleTexture(aspect);
            SUBTITLES.put(key, subtitles);
        }
        subtitles.show(subtitle);
        float[] tangents = ProjectionMath.tangents(aspect);
        REQUESTS.put(key, new Request(tangents[0], tangents[1], texture, subtitles));
    }

    public static void prepare() {
        DRAWS.clear();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            REQUESTS.clear();
            return;
        }
        ProjectorTracker tracker = ProjectorTracker.of(level);
        if (mirrored.get() != tracker) {
            releaseGpu();
            mirrored = new WeakReference<>(tracker);
        }
        tracker.update();
        Iterator<Map.Entry<ProjectorTracker.Projector, GpuProjector>> it = GPU.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ProjectorTracker.Projector, GpuProjector> entry = it.next();
            if (tracker.get(entry.getKey().pos) != entry.getKey()) {
                entry.getValue().close();
                it.remove();
            }
        }
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();
        uploadOccluders(device, encoder, tracker.store());
        int maxIndices = 0;
        for (Map.Entry<BlockPos, Request> entry : REQUESTS.entrySet()) {
            ProjectorTracker.Projector projector = tracker.get(entry.getKey());
            if (projector == null) {
                continue;
            }
            ProjectionMesh mesh = tracker.mesh(projector);
            if (mesh.quadCount() == 0) {
                continue;
            }
            Request request = entry.getValue();
            GpuProjector gpu = GPU.computeIfAbsent(projector, p -> new GpuProjector(device, p.pos));
            if (gpu.uploadedMesh != mesh) {
                uploadMesh(device, projector, gpu, mesh);
            }
            if (gpu.tanX != request.tanX || gpu.tanY != request.tanY) {
                gpu.tanX = request.tanX;
                gpu.tanY = request.tanY;
                writeUniform(encoder, tracker.store(), projector, gpu);
            }
            maxIndices = Math.max(maxIndices, gpu.indexCount);
            DRAWS.add(new Draw(projector.pos, gpu, request.texture, request.subtitles));
        }
        SUBTITLES.entrySet().removeIf(entry -> {
            if (REQUESTS.containsKey(entry.getKey())) {
                return false;
            }
            entry.getValue().close();
            return true;
        });
        REQUESTS.clear();
        if (!DRAWS.isEmpty()) {
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(maxIndices);
        }
    }

    public static void draw(RenderPass pass, Vec3 camera) {
        GpuBuffer occluderBuffer = occluders;
        if (DRAWS.isEmpty() || occluderBuffer == null) {
            return;
        }
        pass.pushDebugGroup(() -> "rfilm projections");
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, pass.activeSubpass()));
        RenderSystem.bindDefaultUniforms(pass);
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setIndexBuffer(indices.getBuffer(), indices.type());
        pass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        pass.setUniform("Occluders", occluderBuffer);
        Matrix4f view = RenderSystem.getModelViewMatrixCopy();
        for (Draw draw : DRAWS) {
            GpuBuffer vertices = draw.gpu.vertices;
            if (vertices == null) {
                continue;
            }
            // The projector's center relative to the camera, computed in double so it stays exact far from the origin.
            Vector3f offset = new Vector3f((float) (draw.pos.getX() + 0.5 - camera.x), (float) (draw.pos.getY() + 0.5 - camera.y),
                (float) (draw.pos.getZ() + 0.5 - camera.z));
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(view, new Vector4f(1.0F), offset, new Matrix4f());
            pass.setUniform("DynamicTransforms", transforms);
            pass.setUniform("Projector", draw.gpu.uniform);
            pass.setUniform("Sampler0", draw.texture.view(), draw.texture.sampler());
            pass.setUniform("Sampler1", draw.subtitles.view(), draw.subtitles.sampler());
            pass.setVertexBuffer(0, vertices.slice());
            pass.drawIndexed(draw.gpu.indexCount, 1, 0, 0, 0);
        }
        pass.popDebugGroup();
        DRAWS.clear();
    }

    private static void uploadMesh(GpuDevice device, ProjectorTracker.Projector projector, GpuProjector gpu, ProjectionMesh mesh) {
        if (gpu.vertices != null) {
            gpu.vertices.close();
            gpu.vertices = null;
        }
        float[] positions = mesh.positions();
        int[] lights = mesh.lights();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(lights.length * FORMAT.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, FORMAT);
            for (int v = 0; v < lights.length; v++) {
                builder.addVertex(positions[v * 3], positions[v * 3 + 1], positions[v * 3 + 2]).setColor(CommonColors.WHITE).setLight(lights[v]);
            }
            try (MeshData data = builder.buildOrThrow()) {
                gpu.vertices = device.createBuffer(() -> "rfilm projection " + projector.pos.toShortString(), GpuBuffer.USAGE_VERTEX,
                    data.vertexBuffer());
            }
        }
        gpu.indexCount = mesh.quadCount() * 6;
        gpu.uploadedMesh = mesh;
    }

    private static int uniformSize() {
        Std140SizeCalculator size = new Std140SizeCalculator().putIVec4().putIVec4().putIVec4().putIVec4().putIVec4().putVec4();
        for (int i = 0; i < SLOT_VECTORS; i++) {
            size.putIVec4();
        }
        return size.get();
    }

    /// Matches the `Projector` block in `projector.glsl`.
    private static void writeUniform(CommandEncoder encoder, OccluderStore store, ProjectorTracker.Projector projector, GpuProjector gpu) {
        int[] slots = projector.slotTable(store);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder data = Std140Builder.onStack(stack, UNIFORM_SIZE)
                .putIVec4(projector.pos.getX(), projector.pos.getY(), projector.pos.getZ(), 0);
            putDirection(data, projector.right);
            putDirection(data, projector.up);
            putDirection(data, projector.facing);
            data.putIVec4(projector.tableOrigin.x(), projector.tableOrigin.y(), projector.tableOrigin.z(), 0)
                .putVec4(gpu.tanX, gpu.tanY, 0.0F, 0.0F);
            for (int i = 0; i < SLOT_VECTORS; i++) {
                data.putIVec4(slot(slots, i * 4), slot(slots, i * 4 + 1), slot(slots, i * 4 + 2), slot(slots, i * 4 + 3));
            }
            encoder.writeToBuffer(gpu.uniform.slice(), data.get());
        }
    }

    private static void putDirection(Std140Builder data, Direction direction) {
        data.putIVec4(direction.getStepX(), direction.getStepY(), direction.getStepZ(), 0);
    }

    private static int slot(int[] slots, int index) {
        return index < slots.length ? slots[index] : OccluderStore.EMPTY_SLOT;
    }

    private static void uploadOccluders(GpuDevice device, CommandEncoder encoder, OccluderStore store) {
        if (occluders == null || occluderSlots < store.slotCount()) {
            if (occluders != null) {
                occluders.close();
            }
            occluderSlots = Math.max(INITIAL_SLOTS, Integer.highestOneBit(store.slotCount()) * 2);
            ByteBuffer zeros = MemoryUtil.memCalloc(occluderSlots * SLOT_BYTES);
            try {
                occluders = device.createBuffer(() -> "rfilm occluders", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, zeros);
            } finally {
                MemoryUtil.memFree(zeros);
            }
            for (int slot = 0; slot < store.slotCount(); slot++) {
                store.changedSlots().add(slot);
            }
        }
        GpuBuffer buffer = occluders;
        for (int slot : store.changedSlots()) {
            int[] words = store.wordsAt(slot);
            if (words == null) {
                continue;
            }
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer bytes = stack.malloc(SLOT_BYTES);
                bytes.asIntBuffer().put(words);
                encoder.writeToBuffer(buffer.slice((long) slot * SLOT_BYTES, SLOT_BYTES), bytes);
            }
        }
        store.changedSlots().clear();
    }

    public static void clear() {
        releaseGpu();
        mirrored = new WeakReference<>(null);
        REQUESTS.clear();
        SUBTITLES.values().forEach(SubtitleTexture::close);
        SUBTITLES.clear();
    }

    private static void releaseGpu() {
        GPU.values().forEach(GpuProjector::close);
        GPU.clear();
        DRAWS.clear();
        if (occluders != null) {
            occluders.close();
            occluders = null;
        }
        occluderSlots = 0;
    }
}
