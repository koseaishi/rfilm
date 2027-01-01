package dev.rfilm.client.gui;

import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.SubtitleChoices;
import dev.rfilm.client.media.SubtitleTrack;
import dev.rfilm.media.MediaSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

public class SubtitleScreen extends MediaScreen {
    private final Screen parent;
    private @Nullable Button enabledButton;
    private @Nullable Button trackButton;
    private @Nullable Button earlierButton;
    private @Nullable Button timingButton;
    private @Nullable Button laterButton;

    public SubtitleScreen(Screen parent, MediaTarget target) {
        super(target, Component.translatable("gui.rfilm.subtitles.title"));
        this.parent = parent;
    }

    @Override
    protected int reservedHeight() {
        return 114;
    }

    @Override
    protected void init() {
        super.init();
        Rect2i video = videoArea();
        int left = video.getX();
        int w = video.getWidth();
        int y = video.getY() + video.getHeight() + 6;
        int half = (w - 4) / 2;
        int right = left + half + 4;

        enabledButton = addRenderableWidget(Button.builder(enabledLabel(), _ -> {
            ClientConfig config = ClientConfig.get();
            config.subtitles = !config.subtitles;
            config.save();
            updateButtons();
        }).bounds(left, y, half, 20).build());
        trackButton = addRenderableWidget(Button.builder(trackLabel(), _ -> minecraft.gui.setScreen(new SubtitleTrackScreen(this, target)))
            .bounds(right, y, half, 20).build());
        y += 24;

        addRenderableWidget(new SizeSlider(left, y, half, 20));
        earlierButton = addRenderableWidget(Button.builder(Component.literal("-"), _ -> shift(-SubtitleChoices.OFFSET_STEP_MS))
            .tooltip(Tooltip.create(Component.translatable("gui.rfilm.subtitles.timing.earlier", SubtitleChoices.OFFSET_STEP_MS)))
            .bounds(right, y, 20, 20).build());
        timingButton = addRenderableWidget(Button.builder(timingLabel(), _ -> resetTiming())
            .tooltip(Tooltip.create(Component.translatable("gui.rfilm.subtitles.timing.reset")))
            .bounds(right + 24, y, half - 48, 20).build());
        laterButton = addRenderableWidget(Button.builder(Component.literal("+"), _ -> shift(SubtitleChoices.OFFSET_STEP_MS))
            .tooltip(Tooltip.create(Component.translatable("gui.rfilm.subtitles.timing.later", SubtitleChoices.OFFSET_STEP_MS)))
            .bounds(right + half - 20, y, 20, 20).build());
        y += 24;

        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, _ -> onClose()).bounds(left, y, w, 20).build());
        updateButtons();
    }

    private static Component enabledLabel() {
        return CommonComponents.optionStatus(Component.translatable("gui.rfilm.subtitles.title"), ClientConfig.get().subtitles);
    }

    private Component trackLabel() {
        MediaPlayer player = target.player();
        SubtitleTrack track = player == null ? null : player.subtitleTrack();
        return Component.translatable("gui.rfilm.subtitles.track",
            track == null ? Component.translatable("gui.rfilm.subtitles.track.none") : SubtitleTrackScreen.nameOf(track));
    }

    private Component timingLabel() {
        MediaSource source = target.state().source();
        long offset = source == null ? 0 : SubtitleChoices.offsetMs(source);
        return Component.translatable("gui.rfilm.subtitles.timing", offset > 0 ? "+" + offset : Long.toString(offset));
    }

    private void shift(long deltaMs) {
        MediaSource source = target.state().source();
        if (source != null) {
            SubtitleChoices.shift(source, deltaMs);
            updateButtons();
        }
    }

    private void resetTiming() {
        MediaSource source = target.state().source();
        if (source != null) {
            SubtitleChoices.resetOffset(source);
            updateButtons();
        }
    }

    private void updateButtons() {
        boolean hasSource = target.state().source() != null;
        if (enabledButton != null) {
            enabledButton.setMessage(enabledLabel());
        }
        if (trackButton != null) {
            MediaPlayer player = target.player();
            trackButton.active = player != null && !player.subtitleTracks().isEmpty();
            trackButton.setMessage(trackLabel());
        }
        if (earlierButton != null) {
            earlierButton.active = hasSource;
        }
        if (timingButton != null) {
            timingButton.active = hasSource;
            timingButton.setMessage(timingLabel());
        }
        if (laterButton != null) {
            laterButton.active = hasSource;
        }
    }

    @Override
    public void tick() {
        super.tick();
        updateButtons();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        drawVideoArea(graphics);
        Component notice = notice();
        if (notice != null) {
            graphics.centeredText(font, notice, width / 2, height - 12, RfilmColors.NOTICE);
        }
    }

    private @Nullable Component notice() {
        MediaPlayer player = target.player();
        if (player == null || !ClientConfig.get().subtitles) {
            return null;
        }
        return switch (player.subtitleStatus()) {
            case LOADING -> Component.translatable("gui.rfilm.subtitles.loading");
            case FAILED -> Component.translatable("gui.rfilm.subtitles.failed");
            case READY -> null;
        };
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private static final class SizeSlider extends AbstractSliderButton {
        /// Keeps the font's pixels on whole pixels of [dev.rfilm.client.render.SubtitleTexture].
        private static final int STEP = 20;
        private static final int RANGE = ClientConfig.MAX_SUBTITLE_SIZE - ClientConfig.MIN_SUBTITLE_SIZE;

        SizeSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), (ClientConfig.get().subtitleSizePercent - ClientConfig.MIN_SUBTITLE_SIZE) / (double) RANGE);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("options.percent_value", Component.translatable("gui.rfilm.subtitles.size"),
                ClientConfig.get().subtitleSizePercent));
        }

        @Override
        protected void applyValue() {
            ClientConfig config = ClientConfig.get();
            int size = ClientConfig.MIN_SUBTITLE_SIZE + STEP * (int) Math.round(value * RANGE / STEP);
            if (size != config.subtitleSizePercent) {
                config.subtitleSizePercent = size;
                config.save();
            }
        }
    }
}
