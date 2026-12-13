package dev.rfilm.client.gui;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.media.LocalFileIndex;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.render.StatusMessages;
import dev.rfilm.client.render.TimeFormat;
import dev.rfilm.client.render.VideoTexture;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.network.RfilmPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/// Timeline and settings of a screen block (or the phone): opened by sneak + right click or the settings button.
public class MediaControlScreen extends Screen {
    private static final int PANEL_WIDTH = 320;

    protected final MediaTarget target;
    private @Nullable Button playButton;
    private @Nullable Button loopButton;
    private @Nullable Button subtitlesButton;
    private @Nullable Button localFileButton;
    private @Nullable Component notice;
    private boolean hashing;

    public MediaControlScreen(MediaTarget target) {
        this(target, Component.translatable("gui.rfilm.control.title"));
    }

    protected MediaControlScreen(MediaTarget target, Component title) {
        super(title);
        this.target = target;
    }

    /// Area where the video preview is drawn: x0, y0, x1, y1.
    protected int[] videoArea() {
        int w = Math.min(PANEL_WIDTH, width - 20);
        int h = Math.min(w * 9 / 16, height - 150);
        int x0 = (width - w) / 2;
        return new int[]{x0, 24, x0 + w, 24 + Math.max(h, 40)};
    }

    @Override
    protected void init() {
        int[] video = videoArea();
        int left = video[0];
        int w = video[2] - video[0];
        int y = video[3] + 6;

        addRenderableWidget(new TimelineWidget(target, left, y, w, 10));
        y += 16;

        int b = (w - 4 * 4) / 5;
        playButton = addRenderableWidget(Button.builder(playLabel(), btn -> togglePlay()).bounds(left, y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.back10"),
            btn -> target.control(RfilmPayloads.Action.SEEK, Math.max(0, target.position() - 10_000))).bounds(left + (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.forward10"),
            btn -> target.control(RfilmPayloads.Action.SEEK, target.position() + 10_000)).bounds(left + 2 * (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.stop"),
            btn -> target.control(RfilmPayloads.Action.STOP, 0)).bounds(left + 3 * (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.set_media"),
            btn -> minecraft.gui.setScreen(new SetMediaScreen(this, target))).bounds(left + 4 * (b + 4), y, b, 20).build());
        y += 24;

        int half = (w - 4) / 2;
        addRenderableWidget(new VolumeSlider(left, y, half, 20));
        loopButton = addRenderableWidget(Button.builder(loopLabel(),
            btn -> target.control(RfilmPayloads.Action.LOOP, target.state().loop() ? 0 : 1)).bounds(left + half + 4, y, half, 20).build());
        y += 24;

        subtitlesButton = addRenderableWidget(Button.builder(subtitlesLabel(), btn -> {
            ClientConfig config = ClientConfig.get();
            config.subtitles = !config.subtitles;
            config.save();
        }).bounds(left, y, half, 20).build());
        localFileButton = addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.select_local"),
            btn -> selectLocalFile()).bounds(left + half + 4, y, half, 20).build());
        y += 24;

        if (target.supportsOrientation()) {
            addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.orientation"),
                btn -> target.control(RfilmPayloads.Action.TOGGLE_ORIENTATION, 0)).bounds(left, y, half, 20).build());
        }
        if (target.isBlock()) {
            addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.unlink_speakers"),
                btn -> target.control(RfilmPayloads.Action.UNLINK_SPEAKERS, 0)).bounds(left + half + 4, y, half, 20).build());
        }
    }

    private void togglePlay() {
        boolean playing = target.state().status() == PlaybackState.Status.PLAYING;
        target.control(playing ? RfilmPayloads.Action.PAUSE : RfilmPayloads.Action.PLAY, 0);
    }

    private Component playLabel() {
        return Component.translatable(target.state().status() == PlaybackState.Status.PLAYING ? "gui.rfilm.control.pause" : "gui.rfilm.control.play");
    }

    private Component loopLabel() {
        return Component.translatable("gui.rfilm.control.loop", onOff(target.state().loop()));
    }

    private Component subtitlesLabel() {
        return Component.translatable("gui.rfilm.control.subtitles", onOff(ClientConfig.get().subtitles));
    }

    private static Component onOff(boolean on) {
        return Component.translatable(on ? "options.on" : "options.off");
    }

    /// Picks a local file. If the target plays a local file, the pick must be that file (same SHA-256) and provides it
    /// to this player; otherwise the picked file becomes the target's new media.
    private void selectLocalFile() {
        if (hashing) {
            return;
        }
        MediaSource source = target.state().source();
        boolean provide = source != null && source.kind() == MediaSource.Kind.LOCAL;
        LocalFilePicker.pick(path -> {
            hashing = true;
            notice = Component.translatable("gui.rfilm.local.hashing");
            if (!provide) {
                LocalFilePicker.describe(path, p -> {}).whenComplete((picked, error) -> minecraft.execute(() -> {
                    hashing = false;
                    if (error != null || picked == null) {
                        notice = Component.translatable("gui.rfilm.local.read_error");
                    } else {
                        notice = null;
                        target.setMedia(picked);
                    }
                }));
                return;
            }
            MediaSource expected = Objects.requireNonNull(source);
            LocalFilePicker.hash(path, p -> {}).whenComplete((sha, error) -> minecraft.execute(() -> {
                hashing = false;
                if (error != null) {
                    notice = Component.translatable("gui.rfilm.local.read_error");
                } else if (!sha.equals(expected.location())) {
                    notice = Component.translatable("gui.rfilm.local.mismatch", expected.title());
                } else {
                    LocalFileIndex.register(sha, path);
                    notice = Component.translatable("gui.rfilm.local.matched");
                    MediaPlayer player = target.player();
                    if (player != null) {
                        player.retry();
                    }
                }
            }));
        });
    }

    @Override
    public void tick() {
        if (!target.isValid()) {
            onClose();
            return;
        }
        if (playButton != null) {
            playButton.setMessage(playLabel());
        }
        if (loopButton != null) {
            loopButton.setMessage(loopLabel());
        }
        if (subtitlesButton != null) {
            subtitlesButton.setMessage(subtitlesLabel());
        }
        if (localFileButton != null) {
            localFileButton.active = !hashing;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
        int[] v = videoArea();
        drawVideo(graphics, v[0], v[1], v[2], v[3]);
        PlaybackState state = target.state();
        String time = TimeFormat.format(target.position()) + " / " + TimeFormat.format(state.durationMs());
        int timeY = v[3] - 10;
        graphics.text(font, time, v[2] - font.width(time) - 3, timeY, 0xFFE0E0E0);
        if (notice != null) {
            graphics.centeredText(font, notice, width / 2, height - 12, 0xFFFFD080);
        }
    }

    /// Draws the current frame (letterboxed), or a status message, inside the given box.
    protected void drawVideo(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        graphics.fill(x0, y0, x1, y1, 0xFF000000);
        PlaybackState state = target.state();
        MediaSource source = state.source();
        if (source == null) {
            graphics.centeredText(font, Component.translatable("screen.rfilm.status.no_media"), (x0 + x1) / 2, (y0 + y1) / 2 - 4, 0xFFA0A0A0);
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
            if (ClientConfig.get().subtitles) {
                String sub = player.subtitles().textAt(target.position());
                if (sub != null) {
                    var lines = font.split(Component.literal(sub), dw - 8);
                    int ly = dy + dh - 4 - lines.size() * 10;
                    for (var line : lines) {
                        int lw = font.width(line);
                        graphics.fill((x0 + x1) / 2 - lw / 2 - 2, ly - 1, (x0 + x1) / 2 + lw / 2 + 2, ly + 9, 0xB0000000);
                        graphics.centeredText(font, line, (x0 + x1) / 2, ly, 0xFFFFFFFF);
                        ly += 10;
                    }
                }
            }
        } else {
            Component message = player == null ? Component.translatable("screen.rfilm.status.loading") : StatusMessages.forPlayer(player);
            if (message == null) {
                message = Component.translatable("screen.rfilm.status.buffering");
            }
            var lines = font.split(message, x1 - x0 - 10);
            int ly = (y0 + y1) / 2 - lines.size() * 5;
            for (var line : lines) {
                graphics.centeredText(font, line, (x0 + x1) / 2, ly, 0xFFE0E0E0);
                ly += 10;
            }
        }
        graphics.text(font, source.title(), x0 + 3, y0 + 3, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class VolumeSlider extends AbstractSliderButton {
        VolumeSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), target.state().volume());
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("gui.rfilm.control.volume", (int) Math.round(value * 100)));
        }

        @Override
        protected void applyValue() {
            target.control(RfilmPayloads.Action.VOLUME, Math.round(value * 100));
        }
    }
}
