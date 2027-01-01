package dev.rfilm.client.gui;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.render.StatusMessages;
import dev.rfilm.client.render.TimeFormat;
import dev.rfilm.client.render.VideoTexture;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;

/// A screen about what a [MediaTarget] shows. The target counts as watched until a screen that is not about it opens.
public abstract class MediaScreen extends Screen {
    private static final int PANEL_WIDTH = 320;
    private static final float DEFAULT_SUBTITLE_SCALE = 0.5F;

    protected final MediaTarget target;

    protected MediaScreen(MediaTarget target, Component title) {
        super(title);
        this.target = target;
    }

    /// The height to keep free for everything but the video.
    protected int reservedHeight() {
        return 0;
    }

    protected Rect2i videoArea() {
        int w = Math.min(PANEL_WIDTH, width - 20);
        int h = Math.min(w * 9 / 16, height - reservedHeight());
        return new Rect2i((width - w) / 2, 24, w, Math.max(h, 40));
    }

    @Override
    protected void init() {
        target.setWatched(true);
    }

    @Override
    public void removed() {
        super.removed();
        // The screen that replaces this one is only known once it has opened.
        minecraft.schedule(() -> {
            if (!(minecraft.gui.screen() instanceof MediaScreen next && next.target.equals(target))) {
                target.setWatched(false);
            }
        });
    }

    @Override
    public void tick() {
        if (!target.isValid()) {
            onClose();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 8, CommonColors.WHITE);
    }

    protected void drawVideoArea(GuiGraphicsExtractor graphics) {
        Rect2i v = videoArea();
        int right = v.getX() + v.getWidth();
        int bottom = v.getY() + v.getHeight();
        drawVideo(graphics, v.getX(), v.getY(), right, bottom);
        PlaybackState state = target.state();
        String time = TimeFormat.format(target.position()) + " / " + TimeFormat.format(state.durationMs());
        graphics.text(font, time, right - font.width(time) - 3, bottom - 10, CommonColors.TEXT_GRAY);
    }

    protected void drawVideo(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        target.uploadFrame();
        graphics.fill(x0, y0, x1, y1, CommonColors.BLACK);
        PlaybackState state = target.state();
        MediaSource source = state.source();
        if (source == null) {
            graphics.centeredText(font, Component.translatable("screen.rfilm.status.no_media"), (x0 + x1) / 2, (y0 + y1) / 2 - 4, CommonColors.LIGHT_GRAY);
            return;
        }
        MediaPlayer player = target.player();
        VideoTexture texture = player == null ? null : player.texture();
        if (player != null && texture != null) {
            double aspect = player.aspect();
            int w = x1 - x0;
            int h = y1 - y0;
            int dw = w;
            int dh = h;
            if (w / (double) h > aspect) {
                dw = (int) Math.round(h * aspect);
            } else {
                dh = (int) Math.round(w / aspect);
            }
            int dx = x0 + (w - dw) / 2;
            int dy = y0 + (h - dh) / 2;
            graphics.blit(texture.id(), dx, dy, dx + dw, dy + dh, 0.0F, 1.0F, 0.0F, 1.0F);
            String subtitle = player.subtitleAt(target.position());
            if (subtitle != null) {
                drawSubtitle(graphics, subtitle, (x0 + x1) / 2, dy + dh - 4, dw - 8);
            }
        } else {
            Component message = player == null ? Component.translatable("screen.rfilm.status.loading") : StatusMessages.forPlayer(player);
            if (message == null) {
                message = Component.translatable("screen.rfilm.status.buffering");
            }
            var lines = font.split(message, x1 - x0 - 10);
            int ly = (y0 + y1) / 2 - lines.size() * 5;
            for (var line : lines) {
                graphics.centeredText(font, line, (x0 + x1) / 2, ly, CommonColors.TEXT_GRAY);
                ly += 10;
            }
        }
        graphics.text(font, source.title(), x0 + 3, y0 + 3, CommonColors.WHITE);
    }

    private void drawSubtitle(GuiGraphicsExtractor graphics, String subtitle, int centerX, int bottom, int maxWidth) {
        float scale = DEFAULT_SUBTITLE_SCALE * ClientConfig.get().subtitleScale();
        var lines = font.split(Component.literal(subtitle), (int) (maxWidth / scale));
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX, bottom);
        graphics.pose().scale(scale, scale);
        int y = -lines.size() * 10;
        for (var line : lines) {
            int lineWidth = font.width(line);
            graphics.fill(-lineWidth / 2 - 2, y - 1, lineWidth / 2 + 2, y + 9, RfilmColors.SUBTITLE_BACKGROUND);
            graphics.centeredText(font, line, 0, y, CommonColors.WHITE);
            y += 10;
        }
        graphics.pose().popMatrix();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
