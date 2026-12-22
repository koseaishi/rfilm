package dev.rfilm.client.gui;

import dev.rfilm.client.RfilmColors;
import dev.rfilm.client.media.ModrinthSandbox;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/// Typing a path is offered next to the file dialog because, in the Modrinth App's sandbox on Linux, the dialog hands
/// out a path that stops working after a restart unless the game may write to the file. A typed path is used as is,
/// so read access granted in the launcher is enough.
public class LocalFileScreen extends Screen {
    private final Screen parent;
    private final Consumer<Path> onChosen;
    private @Nullable EditBox pathBox;
    private @Nullable Component status;

    public LocalFileScreen(Screen parent, Consumer<Path> onChosen) {
        super(Component.translatable("gui.rfilm.local.title"));
        this.parent = parent;
        this.onChosen = onChosen;
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 20);
        int left = (width - w) / 2;
        int y = height / 2 - 40;
        pathBox = addRenderableWidget(new EditBox(font, left, y, w, 20, pathBox, Component.translatable("gui.rfilm.local.path")));
        pathBox.setMaxLength(4096);
        pathBox.setHint(Component.translatable("gui.rfilm.local.path_hint"));
        y += 26;
        int half = (w - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.local.use_path"), _ -> usePath())
            .bounds(left, y, half, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.rfilm.local.browse"),
            _ -> LocalFilePicker.pick(this::choose)).bounds(left + half + 4, y, half, 20).build());
        y += 30;
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, _ -> onClose()).bounds(left, y, w, 20).build());
        setInitialFocus(pathBox);
    }

    private void usePath() {
        if (pathBox == null) {
            return;
        }
        Path path = LocalFilePicker.parsePath(pathBox.getValue());
        if (path == null) {
            status = Component.translatable("gui.rfilm.local.invalid_path");
        } else if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            status = Component.translatable(ModrinthSandbox.active() ? "gui.rfilm.local.sandbox_read_error" : "gui.rfilm.local.read_error");
        } else {
            choose(path);
        }
    }

    private void choose(Path path) {
        minecraft.gui.setScreen(parent);
        onChosen.accept(path);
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
