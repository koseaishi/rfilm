package dev.rfilm.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.rfilm.Rfilm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/// A GPU texture holding the current video frame. It is created through the renderer's device abstraction, so the
/// same code works whether the game runs on Vulkan or OpenGL, and it is registered with the texture manager so world
/// render types and GUI blits can sample it by id. Must only be used on the render thread.
public final class VideoTexture implements AutoCloseable {
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private final Identifier id;
    private final int width;
    private final int height;
    private final TextureResources resources;
    private boolean hasFrame;

    public VideoTexture(int width, int height) {
        this.width = width;
        this.height = height;
        this.id = Rfilm.id("video/" + COUNTER.incrementAndGet());
        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(() -> "rfilm video " + id, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
            GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        GpuTextureView view = device.createTextureView(texture);
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        this.resources = new TextureResources(texture, view, sampler);
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
    }

    public Identifier id() {
        return id;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean hasFrame() {
        return hasFrame;
    }

    public GpuTextureView view() {
        return resources.textureView();
    }

    public GpuSampler sampler() {
        return resources.sampler();
    }

    /// Uploads one tightly packed RGBA frame.
    public void upload(ByteBuffer rgba) {
        RenderSystem.assertOnRenderThread();
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(resources.texture(), rgba, 0, 0, 0, 0, width, height);
        hasFrame = true;
    }

    @Override
    public void close() {
        Minecraft.getInstance().getTextureManager().release(id);
        resources.close();
    }
}
