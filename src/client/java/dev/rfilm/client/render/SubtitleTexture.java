package dev.rfilm.client.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.rfilm.client.RfilmColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/// A picture-sized layer with a subtitle drawn on it, for pictures that cannot have text drawn over them in the world
/// (a projection is spread over block faces). It is laid out like the subtitles screens draw.
///
/// Like every rendered texture it is stored bottom-up, unlike the video. Its colors are premultiplied by alpha, as the
/// text is blended over a transparent layer.
///
/// Render thread only. Draw it while no feature frame is waiting to execute (the dispatcher shares one vertex buffer
/// between frames), such as while render states are extracted.
public final class SubtitleTexture implements AutoCloseable {
    /// The layout, in units of a picture [#UNITS_HIGH] high: the text is [#TEXT_SCALE] times its GUI size, at most
    /// [#WIDTH_FRACTION] of the picture wide, with its last line [#BOTTOM_MARGIN] above the picture's bottom.
    public static final float UNITS_HIGH = 120.0F;
    public static final float TEXT_SCALE = 1.25F;
    public static final float WIDTH_FRACTION = 0.9F;
    public static final float BOTTOM_MARGIN = 6.0F;
    /// Four pixels per unit, so the font's pixels land on whole texture pixels (five each).
    private static final int HEIGHT = 480;
    private static final int MAX_WIDTH = 2048;
    private static final Vector4fc TRANSPARENT = new Vector4f(0.0F);
    private static final SubmitNodeStorage SUBMITS = new SubmitNodeStorage();

    private final int width;
    private final GpuTexture texture;
    private final GpuTextureView view;
    private final Projection projection = new Projection();
    private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("rfilm subtitles");
    private boolean drawn;
    private @Nullable String text;

    public SubtitleTexture(double aspect) {
        width = widthFor(aspect);
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> "rfilm subtitles", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM, width, HEIGHT, 1, 1);
        view = device.createTextureView(texture);
    }

    private static int widthFor(double aspect) {
        return Math.clamp(Math.round(HEIGHT * aspect), 1, MAX_WIDTH);
    }

    /// Whether this layer has the shape of a picture with the given aspect ratio.
    public boolean fits(double aspect) {
        return widthFor(aspect) == width;
    }

    public GpuTextureView view() {
        return view;
    }

    public GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /// Shows `subtitle` (or nothing), drawing the layer again only if it changed.
    public void show(@Nullable String subtitle) {
        if (drawn && Objects.equals(subtitle, text)) {
            return;
        }
        drawn = true;
        text = subtitle;
        if (subtitle == null) {
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, TRANSPARENT);
            return;
        }
        Font font = Minecraft.getInstance().font;
        float pixelsPerUnit = HEIGHT / UNITS_HIGH;
        float unitsWide = width / pixelsPerUnit;
        List<FormattedCharSequence> lines = font.split(Component.literal(subtitle), (int) (unitsWide * WIDTH_FRACTION / TEXT_SCALE));
        float lineHeight = font.lineHeight * TEXT_SCALE;
        float top = UNITS_HIGH - BOTTOM_MARGIN - lines.size() * lineHeight;
        PoseStack pose = new PoseStack();
        pose.scale(pixelsPerUnit, pixelsPerUnit, 1.0F);
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            pose.pushPose();
            pose.translate(unitsWide / 2, top + i * lineHeight, 0.0F);
            pose.scale(TEXT_SCALE, TEXT_SCALE, 1.0F);
            // See-through text needs no depth buffer and ignores fog and the lightmap, none of which mean anything here.
            SUBMITS.submitText(pose, -font.width(line) / 2.0F, 0.0F, line, false, Font.DisplayMode.SEE_THROUGH, LightCoordsUtil.FULL_BRIGHT,
                CommonColors.WHITE, RfilmColors.SUBTITLE_BACKGROUND, 0);
            pose.popPose();
        }

        RenderSystem.backupProjectionMatrix();
        projection.setupOrtho(-1000.0F, 1000.0F, width, HEIGHT, true);
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.ORTHOGRAPHIC);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix().identity();
        try (
            FeatureRenderDispatcher.PreparedFrame frame = Minecraft.getInstance().gameRenderer.featureRenderDispatcher().prepareFrame(SUBMITS);
            RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "rfilm subtitles", RenderPassLayouts.COLOR_ONLY, view, Optional.of(TRANSPARENT))
        ) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
        } finally {
            modelView.popMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }

    @Override
    public void close() {
        view.close();
        texture.close();
        projectionBuffer.close();
    }
}
