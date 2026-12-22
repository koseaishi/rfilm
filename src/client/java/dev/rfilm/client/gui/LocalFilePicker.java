package dev.rfilm.client.gui;

import dev.rfilm.Rfilm;
import dev.rfilm.client.media.BinaryLocator;
import dev.rfilm.client.media.FileHasher;
import dev.rfilm.client.media.LocalFileIndex;
import dev.rfilm.client.media.MediaExecutors;
import dev.rfilm.client.media.MediaProbe;
import dev.rfilm.media.MediaSource;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.system.MemoryUtil;

import java.net.URI;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/// The file dialog goes through SDL because the game already uses it for its window.
public final class LocalFilePicker {
    private LocalFilePicker() {
    }

    public static void pick(Consumer<Path> onPicked) {
        Minecraft mc = Minecraft.getInstance();
        SDL_DialogFileCallback[] holder = new SDL_DialogFileCallback[1];
        holder[0] = SDL_DialogFileCallback.create((_, fileList, _) -> {
            String path = null;
            if (fileList != 0L) {
                long first = MemoryUtil.memGetAddress(fileList);
                if (first != 0L) {
                    path = MemoryUtil.memUTF8(first);
                }
            }
            String chosen = path;
            mc.execute(() -> {
                holder[0].free();
                if (chosen != null) {
                    onPicked.accept(Path.of(chosen));
                }
            });
        });
        SDLDialog.SDL_ShowOpenFileDialog(holder[0], 0L, mc.getWindow().handle(), null, (CharSequence) null, false);
    }

    /// Accepts what file managers put on the clipboard: a quoted path, or a `file:` URI. Relative paths are refused,
    /// since nothing tells the player what they would be relative to.
    static @Nullable Path parsePath(String input) {
        String text = input.strip();
        if (text.length() >= 2 && (text.startsWith("\"") && text.endsWith("\"") || text.startsWith("'") && text.endsWith("'"))) {
            text = text.substring(1, text.length() - 1);
        }
        if (text.isEmpty()) {
            return null;
        }
        try {
            if (text.startsWith("file:")) {
                return Path.of(URI.create(text));
            }
            if (text.equals("~") || text.startsWith("~/")) {
                text = System.getProperty("user.home") + text.substring(1);
            }
            Path path = Path.of(text);
            return path.isAbsolute() ? path : null;
        } catch (IllegalArgumentException | FileSystemNotFoundException _) {
            return null;
        }
    }

    public static CompletableFuture<MediaSource> describe(Path file, DoubleConsumer progress) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String sha = FileHasher.sha256(file, progress);
                LocalFileIndex.register(sha, file);
                long duration = 0L;
                Optional<Path> ffmpeg = BinaryLocator.find(BinaryLocator.Tool.FFMPEG);
                if (ffmpeg.isPresent()) {
                    duration = MediaProbe.probe(ffmpeg.get(), file.toString(), "").durationMs();
                }
                return MediaSource.local(sha, file.getFileName().toString(), Files.size(file), duration);
            } catch (Exception e) {
                Rfilm.LOGGER.warn("Could not read {}", file, e);
                throw new CompletionException(e);
            }
        }, MediaExecutors.IO);
    }

    public static CompletableFuture<String> hash(Path file, DoubleConsumer progress) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return FileHasher.sha256(file, progress);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, MediaExecutors.IO);
    }
}
