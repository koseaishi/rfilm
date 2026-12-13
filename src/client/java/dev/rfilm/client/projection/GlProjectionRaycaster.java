package dev.rfilm.client.projection;

import dev.rfilm.projection.ProjectionMath;
import dev.rfilm.projection.RaycastJob;
import dev.rfilm.projection.RaycastResult;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLCapabilities;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/// The raycast as an OpenGL 4.3 compute shader, used when the game renders with OpenGL. Runs on the render thread in
/// the game's context, between frames: it saves and restores the GL state it touches (program and storage buffer
/// bindings), and never waits for the GPU (a fence is polled on later ticks).
final class GlProjectionRaycaster implements ProjectionRaycaster {
    private final int program;

    private GlProjectionRaycaster(int program) {
        this.program = program;
    }

    /// Whether the current context can run compute shaders with storage buffers. Render thread only.
    static boolean supported() {
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL43 || (caps.GL_ARB_compute_shader && caps.GL_ARB_shader_storage_buffer_object && caps.GL_ARB_shading_language_420pack);
    }

    /// The shader's version line. The game asks for an OpenGL 3.3 context, where GLSL 4.30 is not guaranteed; there the
    /// extensions providing compute shaders, storage buffers and binding qualifiers are enabled instead.
    private static String version() {
        if (GL.getCapabilities().OpenGL43) {
            return "430 core";
        }
        return """
            330 core
            #extension GL_ARB_compute_shader : require
            #extension GL_ARB_shader_storage_buffer_object : require
            #extension GL_ARB_shading_language_420pack : require""";
    }

    static GlProjectionRaycaster create() {
        int shader = GL20.glCreateShader(GL43.GL_COMPUTE_SHADER);
        try {
            GL20.glShaderSource(shader, ProjectionShader.source(version()));
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IllegalStateException("Projection shader did not compile: " + GL20.glGetShaderInfoLog(shader));
            }
            int program = GL20.glCreateProgram();
            GL20.glAttachShader(program, shader);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                String log = GL20.glGetProgramInfoLog(program);
                GL20.glDeleteProgram(program);
                throw new IllegalStateException("Projection shader did not link: " + log);
            }
            return new GlProjectionRaycaster(program);
        } finally {
            GL20.glDeleteShader(shader);
        }
    }

    @Override
    public String name() {
        return "OpenGL compute";
    }

    @Override
    public Pending submit(RaycastJob job) {
        int faceCount = job.faces().length;
        if (faceCount == 0) {
            RaycastResult empty = new RaycastResult(new int[0], new float[0]);
            return () -> empty;
        }
        int previousProgram = GL15.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousBuffer = GL15.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
        int[] previousIndexed = new int[ProjectionShader.BINDINGS];
        for (int i = 0; i < previousIndexed.length; i++) {
            previousIndexed[i] = GL30.glGetIntegeri(GL43.GL_SHADER_STORAGE_BUFFER_BINDING, i);
        }
        int[] buffers = new int[ProjectionShader.BINDINGS];
        GL15.glGenBuffers(buffers);
        long sync;
        try {
            ByteBuffer params = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
            params.putFloat(job.tanX()).putFloat(job.tanY()).putInt(faceCount).putInt(0).flip();
            upload(buffers[0], job.occupancy());
            upload(buffers[1], job.faces());
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffers[2]);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, params, GL15.GL_STATIC_DRAW);
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffers[3]);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, (long) faceCount * Integer.BYTES, GL15.GL_STREAM_READ);
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffers[4]);
            GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, (long) faceCount * ProjectionMath.UV_PER_FACE * 2 * Float.BYTES, GL15.GL_STREAM_READ);
            for (int i = 0; i < buffers.length; i++) {
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, i, buffers[i]);
            }

            GL20.glUseProgram(program);
            GL43.glDispatchCompute((faceCount + ProjectionShader.LOCAL_SIZE - 1) / ProjectionShader.LOCAL_SIZE, 1, 1);
            GL42.glMemoryBarrier(GL42.GL_BUFFER_UPDATE_BARRIER_BIT | GL43.GL_SHADER_STORAGE_BARRIER_BIT);
            sync = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            GL15.glFlush();
        } finally {
            GL20.glUseProgram(previousProgram);
            for (int i = 0; i < previousIndexed.length; i++) {
                GL30.glBindBufferBase(GL43.GL_SHADER_STORAGE_BUFFER, i, previousIndexed[i]);
            }
            GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previousBuffer);
        }
        return new Pending() {
            private boolean done;

            @Override
            public @Nullable RaycastResult poll() {
                if (done) {
                    throw new IllegalStateException("already read");
                }
                int status = GL32.glClientWaitSync(sync, 0, 0L);
                if (status == GL32.GL_TIMEOUT_EXPIRED) {
                    return null;
                }
                GL32.glDeleteSync(sync);
                done = true;
                int previous = GL15.glGetInteger(GL43.GL_SHADER_STORAGE_BUFFER_BINDING);
                try {
                    if (status == GL32.GL_WAIT_FAILED) {
                        throw new IllegalStateException("glClientWaitSync failed");
                    }
                    int[] masks = new int[faceCount];
                    float[] uvs = new float[faceCount * ProjectionMath.UV_PER_FACE * 2];
                    GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffers[3]);
                    GL15.glGetBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, masks);
                    GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffers[4]);
                    GL15.glGetBufferSubData(GL43.GL_SHADER_STORAGE_BUFFER, 0L, uvs);
                    return new RaycastResult(masks, uvs);
                } finally {
                    GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, previous);
                    GL15.glDeleteBuffers(buffers);
                }
            }
        };
    }

    private static void upload(int buffer, int[] data) {
        GL15.glBindBuffer(GL43.GL_SHADER_STORAGE_BUFFER, buffer);
        GL15.glBufferData(GL43.GL_SHADER_STORAGE_BUFFER, data, GL15.GL_STATIC_DRAW);
    }

    @Override
    public void close() {
        GL20.glDeleteProgram(program);
    }
}
