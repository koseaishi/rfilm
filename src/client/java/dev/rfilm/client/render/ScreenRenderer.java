package dev.rfilm.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.block.entity.PanelBlockEntity;
import dev.rfilm.block.entity.ProjectorBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.interact.OverlayLayout;
import dev.rfilm.client.interact.ScreenInteraction;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.client.projection.ProjectionManager;
import dev.rfilm.client.projection.ProjectionMesh;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.OptionalDouble;

/// Draws a screen's video, subtitles, status messages and control overlay on its surface. Beyond the block entity
/// view distance this renderer is not called and the block model's black screen face is all that is visible.
public class ScreenRenderer implements BlockEntityRenderer<ScreenBlockEntity, ScreenRenderer.State> {
    /// Overlay coordinate space: the screen is `UNITS_HIGH` units tall.
    private static final float UNITS_HIGH = 120.0F;
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;

    public static class State extends BlockEntityRenderState {
        boolean visible;
        @Nullable ScreenRect rect;
        double inset;
        @Nullable Identifier texture;
        double aspect = 16.0 / 9.0;
        @Nullable Component message;
        boolean overlay;
        double progress;
        boolean playing;
        String timeText = "";
        @Nullable String subtitle;
        /// A projector's picture on the blocks in front of it (see [ProjectionMesh#bake]).
        float @Nullable [] projection;
        boolean projector;
    }

    public ScreenRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ScreenBlockEntity be, State state, float partialTicks, Vec3 cameraPosition,
        ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress);
        state.visible = false;
        state.texture = null;
        state.message = null;
        state.subtitle = null;
        state.overlay = false;
        state.projection = null;
        state.projector = be instanceof ProjectorBlockEntity;
        if (be instanceof ProjectorBlockEntity projector) {
            extractProjection(projector, state);
        }
        ScreenRect rect = be.isActiveScreen() ? be.screenRect() : null;
        if (rect == null) {
            return;
        }
        state.visible = true;
        state.rect = rect.translate(Vec3.atLowerCornerOf(be.getBlockPos()).reverse());
        state.inset = insetOf(be);

        PlaybackState playback = be.playback();
        MediaPlayer player = playback.source() != null ? PlayerManager.onRendered(be) : null;
        if (player != null) {
            state.aspect = player.aspect();
            VideoTexture texture = player.texture();
            if (texture != null) {
                state.texture = texture.id();
            }
            state.message = StatusMessages.forPlayer(player);
            long pos = playback.positionAt(ClientClock.serverNowMs());
            if (ClientConfig.get().subtitles) {
                state.subtitle = player.subtitles().textAt(pos);
            }
        } else if (playback.source() != null) {
            state.message = Component.translatable("screen.rfilm.status.loading");
        }

        state.overlay = ScreenInteraction.overlayVisible(be.getBlockPos());
        if (state.overlay) {
            long duration = playback.durationMs();
            long position = playback.positionAt(ClientClock.serverNowMs());
            OptionalDouble drag = ScreenInteraction.dragPreview(be.getBlockPos());
            if (drag.isPresent()) {
                position = Math.round(drag.getAsDouble() * duration);
            }
            state.progress = duration > 0 ? Math.clamp(position / (double) duration, 0.0, 1.0) : 0.0;
            state.playing = playback.status() == PlaybackState.Status.PLAYING;
            state.timeText = TimeFormat.format(position) + " / " + TimeFormat.format(duration);
        }
    }

    /// A projector shows its picture as a translucent layer on the blocks in front of it (computed by ProjectionManager).
    private static void extractProjection(ProjectorBlockEntity be, State state) {
        PlaybackState playback = be.playback();
        if (playback.source() == null || playback.status() == PlaybackState.Status.STOPPED) {
            return;
        }
        MediaPlayer player = PlayerManager.onRendered(be);
        if (player == null || player.texture() == null) {
            return;
        }
        BlockState block = be.getBlockState();
        if (!block.hasProperty(ProjectorBlock.FACING)) {
            return;
        }
        state.projection = ProjectionManager.request(be.getBlockPos(), block.getValue(ProjectorBlock.FACING), player.aspect());
        state.texture = player.texture().id();
    }

    /// Width of the bezel around the picture area, in blocks.
    public static double insetOf(ScreenBlockEntity be) {
        return be instanceof PanelBlockEntity || be instanceof ProjectorBlockEntity ? 0.0 : 1.0 / 16.0;
    }

    /// The letterboxed picture inside a screen as normalized (u0, v0, u1, v1) of the screen rectangle.
    public static double[] pictureBounds(ScreenRect r, double inset, double aspect) {
        double contentW = r.width() - 2 * inset;
        double contentH = r.height() - 2 * inset;
        double w = contentW;
        double h = contentH;
        if (w / h > aspect) {
            w = h * aspect;
        } else {
            h = w / aspect;
        }
        double u0 = (inset + (contentW - w) / 2) / r.width();
        double v0 = (inset + (contentH - h) / 2) / r.height();
        return new double[]{u0, v0, u0 + w / r.width(), v0 + h / r.height()};
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.projection != null && state.texture != null) {
            submitProjection(state.projection, state.texture, poseStack, collector);
        }
        if (!state.visible || state.rect == null) {
            return;
        }
        ScreenRect r = state.rect;
        double contentW = r.width() - 2 * state.inset;
        double contentH = r.height() - 2 * state.inset;
        if (contentW <= 0 || contentH <= 0) {
            return;
        }
        Vec3 origin = r.origin().add(r.right().scale(state.inset)).add(r.up().scale(state.inset));
        ScreenRect content = new ScreenRect(origin.add(r.normal().scale(0.002)), r.right(), r.up(), r.normal(), contentW, contentH);

        if (state.texture != null && state.projection == null && !state.projector) {
            // Letterbox the video inside the screen, keeping its aspect ratio.
            double w = contentW;
            double h = contentH;
            if (w / h > state.aspect) {
                w = h * state.aspect;
            } else {
                h = w / state.aspect;
            }
            Vec3 bl = content.origin().add(r.right().scale((contentW - w) / 2)).add(r.up().scale((contentH - h) / 2));
            Vec3 br = bl.add(r.right().scale(w));
            Vec3 tr = br.add(r.up().scale(h));
            Vec3 tl = bl.add(r.up().scale(h));
            collector.submitCustomGeometry(poseStack, RenderTypes.text(state.texture), (pose, buffer) -> {
                vertex(buffer, pose, bl, 0, 1);
                vertex(buffer, pose, br, 1, 1);
                vertex(buffer, pose, tr, 1, 0);
                vertex(buffer, pose, tl, 0, 0);
            });
        }

        if (state.message == null && state.subtitle == null && !state.overlay) {
            return;
        }
        float scale = (float) (contentH / UNITS_HIGH);
        float unitsWide = (float) (contentW / scale);
        poseStack.pushPose();
        Vec3 topLeft = content.origin().add(r.up().scale(contentH)).add(r.normal().scale(0.002));
        poseStack.translate(topLeft);
        Vec3 x = r.right().scale(scale);
        Vec3 y = r.up().scale(-scale);
        Vec3 z = r.normal().scale(scale);
        poseStack.mulPose(new Matrix4f(
            (float) x.x, (float) x.y, (float) x.z, 0,
            (float) y.x, (float) y.y, (float) y.z, 0,
            (float) z.x, (float) z.y, (float) z.z, 0,
            0, 0, 0, 1));
        Font font = Minecraft.getInstance().font;

        if (state.message != null && state.texture == null) {
            drawCentered(poseStack, collector, font, state.message, unitsWide / 2, UNITS_HIGH / 2 - 8, unitsWide * 0.9F, 1.5F, 0xFFE0E0E0);
        }
        if (state.subtitle != null) {
            float subScale = 1.25F;
            List<FormattedCharSequence> lines = font.split(Component.literal(state.subtitle), (int) (unitsWide * 0.9F / subScale));
            float lineHeight = 10 * subScale;
            float bottom = state.overlay ? UNITS_HIGH * (float) (1 - OverlayLayout.STRIP_TOP) - 4 : UNITS_HIGH - 6;
            float yTop = bottom - lines.size() * lineHeight;
            for (int i = 0; i < lines.size(); i++) {
                drawLine(poseStack, collector, font, lines.get(i), unitsWide / 2, yTop + i * lineHeight, subScale, 0xFFFFFFFF, 0xB0000000);
            }
        }
        if (state.overlay) {
            drawOverlay(state, poseStack, collector, font, unitsWide);
        }
        poseStack.popPose();
    }

    private static void submitProjection(float[] vertices, Identifier texture, PoseStack poseStack, SubmitNodeCollector collector) {
        if (vertices.length == 0) {
            return;
        }
        collector.submitCustomGeometry(poseStack, RenderTypes.text(texture), (pose, buffer) -> {
            for (int o = 0; o < vertices.length; o += ProjectionMesh.BAKED_STRIDE) {
                int alpha = Math.clamp(Math.round(vertices[o + 5] * 255.0F), 0, 255);
                buffer.addVertex(pose, vertices[o], vertices[o + 1], vertices[o + 2]).setUv(vertices[o + 3], vertices[o + 4])
                    .setLight(LIGHT).setColor(alpha << 24 | 0xFFFFFF);
            }
        });
    }

    private static void drawOverlay(State state, PoseStack poseStack, SubmitNodeCollector collector, Font font, float unitsWide) {
        float stripTop = UNITS_HIGH * (float) (1 - OverlayLayout.STRIP_TOP);
        collector.submitTextBackground(poseStack, 0, stripTop, unitsWide, UNITS_HIGH, 0xA0000000, Font.DisplayMode.POLYGON_OFFSET, LIGHT);

        float barTop = UNITS_HIGH * (float) (1 - OverlayLayout.TIMELINE_TOP);
        float barBottom = UNITS_HIGH * (float) (1 - OverlayLayout.TIMELINE_BOTTOM);
        float barLeft = unitsWide * (float) OverlayLayout.TIMELINE_LEFT;
        float barRight = unitsWide * (float) OverlayLayout.TIMELINE_RIGHT;
        float playhead = barLeft + (float) state.progress * (barRight - barLeft);
        poseStack.pushPose();
        poseStack.translate(0, 0, 0.3F);
        collector.submitTextBackground(poseStack, barLeft, barTop, barRight, barBottom, 0xFF505050, Font.DisplayMode.POLYGON_OFFSET, LIGHT);
        poseStack.translate(0, 0, 0.3F);
        collector.submitTextBackground(poseStack, barLeft, barTop, playhead, barBottom, 0xFFE03030, Font.DisplayMode.POLYGON_OFFSET, LIGHT);
        poseStack.translate(0, 0, 0.3F);
        float knob = (barBottom - barTop) * 1.2F;
        collector.submitTextBackground(poseStack, playhead - knob / 2, barTop - knob * 0.35F, playhead + knob / 2, barBottom + knob * 0.35F,
            0xFFFFFFFF, Font.DisplayMode.POLYGON_OFFSET, LIGHT);
        poseStack.popPose();

        float iconY = (stripTop + UNITS_HIGH) / 2 - 7;
        float playX = unitsWide * (float) OverlayLayout.PLAY_RIGHT / 2;
        float settingsX = unitsWide * (float) (1 + OverlayLayout.SETTINGS_LEFT) / 2;
        drawCentered(poseStack, collector, font, Component.literal(state.playing ? "⏸" : "▶"), playX, iconY, unitsWide * 0.1F, 1.6F, 0xFFFFFFFF);
        drawCentered(poseStack, collector, font, Component.literal("⚙"), settingsX, iconY, unitsWide * 0.1F, 1.6F, 0xFFFFFFFF);
        drawCentered(poseStack, collector, font, Component.literal(state.timeText), unitsWide / 2, stripTop + 1.5F, unitsWide * 0.6F, 0.8F, 0xFFD0D0D0);
    }

    private static void drawCentered(PoseStack poseStack, SubmitNodeCollector collector, Font font, Component text, float cx, float y,
        float maxWidth, float textScale, int color) {
        List<FormattedCharSequence> lines = font.split(text, Math.max(1, (int) (maxWidth / textScale)));
        for (int i = 0; i < lines.size(); i++) {
            drawLine(poseStack, collector, font, lines.get(i), cx, y + i * 10 * textScale, textScale, color, 0);
        }
    }

    private static void drawLine(PoseStack poseStack, SubmitNodeCollector collector, Font font, FormattedCharSequence line, float cx, float y,
        float textScale, int color, int background) {
        poseStack.pushPose();
        poseStack.translate(cx, y, 1.0F);
        poseStack.scale(textScale, textScale, 1.0F);
        float w = font.width(line);
        collector.submitText(poseStack, -w / 2, 0, line, false, Font.DisplayMode.POLYGON_OFFSET, LIGHT, color, background, 0);
        poseStack.popPose();
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, float u, float v) {
        buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setUv(u, v).setLight(LIGHT).setColor(0xFFFFFFFF);
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return ClientConfig.get().screenViewDistance;
    }
}
