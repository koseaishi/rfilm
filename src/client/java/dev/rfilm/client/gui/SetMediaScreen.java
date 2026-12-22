package dev.rfilm.client.gui;

import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.media.YtDlpResolver;
import dev.rfilm.media.MediaSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletionException;

public class SetMediaScreen extends Screen {
    private final Screen parent;
    private final MediaTarget target;
    private @Nullable EditBox urlBox;
    private @Nullable Button playButton;
    private @Nullable Button fileButton;
    private @Nullable Component status;
    private boolean busy;

    public SetMediaScreen(Screen parent, MediaTarget target) {
        super(Component.translatable("gui.rfilm.set_media.title"));
        this.parent = parent;
        this.target = target;
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 20);
        int left = (width - w) / 2;
        int y = height / 2 - 40;
        urlBox = addRenderableWidget(new EditBox(font, left, y, w, 20, urlBox, Component.translatable("gui.rfilm.set_media.url")));
        urlBox.setMaxLength(2048);
        urlBox.setHint(Component.translatable("gui.rfilm.set_media.url_hint"));
        y += 26;
        int half = (w - 4) / 2;
        playButton = addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.set_media.play_url"), _ -> submitUrl())
            .bounds(left, y, half, 20).build());
        fileButton = addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.set_media.choose_file"), _ -> chooseFile())
            .bounds(left + half + 4, y, half, 20).build());
        y += 30;
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, _ -> onClose()).bounds(left, y, w, 20).build());
        setInitialFocus(urlBox);
    }

    private void submitUrl() {
        if (urlBox == null || busy) {
            return;
        }
        String url = urlBox.getValue().trim();
        if (!(url.startsWith("http://") || url.startsWith("https://"))) {
            status = Component.translatable("gui.rfilm.set_media.invalid_url");
            return;
        }
        busy = true;
        status = Component.translatable("gui.rfilm.set_media.resolving");
        YtDlpResolver.resolve(url).whenCompleteAsync((resolved, error) -> {
            busy = false;
            if (error != null || resolved == null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                status = cause instanceof YtDlpResolver.MissingYtDlpException
                    ? Component.translatable("screen.rfilm.status.missing_binary", "yt-dlp")
                    : Component.translatable("gui.rfilm.set_media.resolve_failed");
                return;
            }
            String title = resolved.title().length() > 256 ? resolved.title().substring(0, 256) : resolved.title();
            MediaSource source = MediaSource.online(url, title, resolved.durationMs());
            target.setMedia(source);
            minecraft.gui.setScreen(parent);
        }, minecraft);
    }

    private void chooseFile() {
        if (busy) {
            return;
        }
        minecraft.gui.setScreen(new LocalFileScreen(this, path -> {
            busy = true;
            status = Component.translatable("gui.rfilm.local.hashing");
            LocalFilePicker.describe(path, _ -> {}).whenCompleteAsync((source, error) -> {
                busy = false;
                if (error != null || source == null) {
                    status = Component.translatable("gui.rfilm.local.read_error");
                    return;
                }
                target.setMedia(source);
                minecraft.gui.setScreen(parent);
            }, minecraft);
        }));
    }

    @Override
    public void tick() {
        if (playButton != null) {
            playButton.active = !busy;
        }
        if (fileButton != null) {
            fileButton.active = !busy;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, height / 2 - 64, CommonColors.WHITE);
        if (status != null) {
            graphics.centeredText(font, status, width / 2, height / 2 + 50, RfilmColors.NOTICE);
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
