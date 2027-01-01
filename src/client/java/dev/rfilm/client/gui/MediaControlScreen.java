package dev.rfilm.client.gui;

import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.media.LocalFileIndex;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.media.MediaSource;
import dev.rfilm.network.RfilmPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public class MediaControlScreen extends MediaScreen {
    private @Nullable Button playButton;
    private @Nullable Button loopButton;
    private @Nullable Button localFileButton;
    private @Nullable Component notice;
    private boolean hashing;

    public MediaControlScreen(MediaTarget target) {
        this(target, Component.translatable("gui.rfilm.control.title"));
    }

    protected MediaControlScreen(MediaTarget target, Component title) {
        super(target, title);
    }

    @Override
    protected int reservedHeight() {
        return 150;
    }

    @Override
    protected void init() {
        super.init();
        Rect2i video = videoArea();
        int left = video.getX();
        int w = video.getWidth();
        int y = video.getY() + video.getHeight() + 6;

        addRenderableWidget(new TimelineWidget(target, left, y, w, 10));
        y += 16;

        int b = (w - 4 * 4) / 5;
        playButton = addRenderableWidget(Button.builder(playLabel(), _ -> togglePlay()).bounds(left, y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.back10"),
            _ -> target.control(RfilmPayloads.Action.SEEK, Math.max(0, target.position() - 10_000))).bounds(left + (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.forward10"),
            _ -> target.control(RfilmPayloads.Action.SEEK, target.position() + 10_000)).bounds(left + 2 * (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.stop"),
            _ -> target.control(RfilmPayloads.Action.STOP, 0)).bounds(left + 3 * (b + 4), y, b, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.set_media"),
            _ -> minecraft.gui.setScreen(new SetMediaScreen(this, target))).bounds(left + 4 * (b + 4), y, b, 20).build());
        y += 24;

        int half = (w - 4) / 2;
        addRenderableWidget(new VolumeSlider(left, y, half, 20));
        loopButton = addRenderableWidget(Button.builder(loopLabel(),
            _ -> target.control(RfilmPayloads.Action.LOOP, target.state().loop() ? 0 : 1)).bounds(left + half + 4, y, half, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.subtitles"),
            _ -> minecraft.gui.setScreen(new SubtitleScreen(this, target))).bounds(left, y, half, 20).build());
        localFileButton = addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.select_local"),
            _ -> selectLocalFile()).bounds(left + half + 4, y, half, 20).build());
        y += 24;

        if (target.supportsOrientation()) {
            addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.orientation"),
                _ -> target.control(RfilmPayloads.Action.TOGGLE_ORIENTATION, 0)).bounds(left, y, half, 20).build());
        }
        if (target.isBlock()) {
            addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.control.unlink_speakers"),
                _ -> target.control(RfilmPayloads.Action.UNLINK_SPEAKERS, 0)).bounds(left + half + 4, y, half, 20).build());
        }
    }

    private void togglePlay() {
        boolean playing = target.state().isPlayingOrWaiting();
        target.control(playing ? RfilmPayloads.Action.PAUSE : RfilmPayloads.Action.PLAY, 0);
    }

    private Component playLabel() {
        return Component.translatable(target.state().isPlayingOrWaiting() ? "gui.rfilm.control.pause" : "gui.rfilm.control.play");
    }

    private Component loopLabel() {
        return CommonComponents.optionStatus(Component.translatable("gui.rfilm.control.loop"), target.state().loop());
    }

    private void selectLocalFile() {
        if (hashing) {
            return;
        }
        MediaSource source = target.state().source();
        boolean provide = source != null && source.kind() == MediaSource.Kind.LOCAL;
        minecraft.gui.setScreen(new LocalFileScreen(this, path -> {
            hashing = true;
            notice = Component.translatable("gui.rfilm.local.hashing");
            if (!provide) {
                LocalFilePicker.describe(path, _ -> {}).whenCompleteAsync((picked, error) -> {
                    hashing = false;
                    if (error != null || picked == null) {
                        notice = Component.translatable("gui.rfilm.local.read_error");
                    } else {
                        notice = null;
                        target.setMedia(picked);
                    }
                }, minecraft);
                return;
            }
            MediaSource expected = Objects.requireNonNull(source);
            LocalFilePicker.hash(path, _ -> {}).whenCompleteAsync((sha, error) -> {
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
            }, minecraft);
        }));
    }

    @Override
    public void tick() {
        super.tick();
        if (playButton != null) {
            playButton.setMessage(playLabel());
        }
        if (loopButton != null) {
            loopButton.setMessage(loopLabel());
        }
        if (localFileButton != null) {
            localFileButton.active = !hashing;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        drawVideoArea(graphics);
        if (notice != null) {
            graphics.centeredText(font, notice, width / 2, height - 12, RfilmColors.NOTICE);
        }
    }

    private final class VolumeSlider extends AbstractSliderButton {
        VolumeSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), target.state().volume());
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("options.percent_value", Component.translatable("gui.rfilm.control.volume"), (int) Math.round(value * 100)));
        }

        @Override
        protected void applyValue() {
            target.control(RfilmPayloads.Action.VOLUME, Math.round(value * 100));
        }
    }
}
