package dev.rfilm.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.sun.net.httpserver.HttpServer;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.gui.LocalFilePicker;
import dev.rfilm.client.gui.LocalFileScreen;
import dev.rfilm.client.gui.MediaControlScreen;
import dev.rfilm.client.gui.MediaTarget;
import dev.rfilm.client.gui.PhoneScreen;
import dev.rfilm.client.gui.SubtitleScreen;
import dev.rfilm.client.gui.SubtitleTrackScreen;
import dev.rfilm.client.gui.TechnicolorTorchScreen;
import dev.rfilm.client.interact.ScreenInteraction;
import dev.rfilm.client.media.BinaryLocator;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.PhoneSession;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.client.projection.ProjectorTracker;
import dev.rfilm.client.render.ScreenEffects;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.network.RfilmPayloads;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModItems;
import dev.rfilm.util.ServerClock;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonAlgorithm;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotComparisonOptions;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/// Missing templates are written on the first run (the run configuration sets the test mod resources path); check
/// them by eye before committing.
public class RfilmClientGameTest implements FabricClientGameTest {
    // Superflat: the ground's top layer is y = -61, players stand at y = -60.
    private static final BlockPos SUPPORT = new BlockPos(0, -59, 6);
    /// The RTV placed on the north face of SUPPORT: bottom-center cell, and its controller one block east.
    private static final BlockPos PLACED = SUPPORT.north();
    private static final BlockPos CONTROLLER = PLACED.east();

    private static final float SCREENSHOT_TOLERANCE = 0.003F;

    @Override
    public void runTest(ClientGameTestContext context) {
        Path dir = extract("clip.mp4", "clip.en.srt", "clip.ja.srt", "picture.png");
        Path clip = dir.resolve("clip.mp4");
        Path picture = dir.resolve("picture.png");
        context.runOnClient(mc -> {
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.bobView().set(false);
            ClientConfig.get().subtitles = true;
        });

        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            TestServerConnection connection = singleplayer.getConnection();
            Scene scene = new Scene(context, singleplayer, connection);
            singleplayer.getServer().runCommand("gamemode creative @a");
            singleplayer.getServer().runCommand("tp @a 0.5 -60 2.5 0 0");
            connection.waitForChunksRender();

            MediaSource video = LocalFilePicker.describe(clip, _ -> {
            }).join();
            if (!video.isValid()) {
                throw new AssertionError("Invalid local source " + video);
            }

            syncThroughThePlayersGui(scene, video);
            predictionAndPause(scene);
            audioSurvivesSoundEngineRestarts(scene);
            audioStartsFromSlowStream(scene, clip, video);
            typedPathChoosesLocalFile(context, clip);
            technicolorTorch(scene);

            if (BinaryLocator.find(BinaryLocator.Tool.FFMPEG).isEmpty()) {
                System.out.println("[rfilm-test] ffmpeg not found: skipping the display tests");
                return;
            }
            MediaSource image = LocalFilePicker.describe(picture, _ -> {
            }).join();
            context.runOnClient(mc -> {
                if (!mc.gui.hud.isHidden()) {
                    mc.gui.hud.toggle();
                }
            });

            smallRtvVideoOverlayAndOutline(scene);
            smallRtvImageLandscapeAndPortrait(scene, image);
            largeRtvStanding(scene, video);
            panelScreens(scene, image);
            projector(scene, image, video);
            phone(scene, image);
            controlScreen(scene);
            breakingTheScreenReleasesItsPlayer(scene);
            speakers(scene);
        } finally {
            context.runOnClient(_ -> PhoneSession.close());
        }
    }

    // ---------------------------------------------------------------- sync

    private static void syncThroughThePlayersGui(Scene scene, MediaSource source) {
        ClientGameTestContext context = scene.context;
        TestServerConnection connection = scene.connection;
        TestSingleplayerContext singleplayer = scene.singleplayer;

        scene.placeOnServer(ModItems.RTV_SMALL, SUPPORT, Direction.NORTH, 0.0F);
        context.waitFor(_ -> connection.getClientLevel().getBlockEntity(CONTROLLER) instanceof ScreenBlockEntity);

        context.getInput().lookAt(PLACED);
        context.getInput().holdKey(options -> options.keyShift);
        context.waitTicks(2);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitForScreen(MediaControlScreen.class);
        context.getInput().releaseKey(options -> options.keyShift);

        context.runOnClient(_ -> ClientPlayNetworking.send(new RfilmPayloads.SetMedia(CONTROLLER, source)));
        connection.waitForServerboundPackets();
        connection.waitForClientboundPackets();
        PlaybackState playing = assertSynced(scene, CONTROLLER);
        assertEquals(PlaybackState.Status.PLAYING, playing.status(), "status after set media");
        assertEquals(source, playing.source(), "media source");

        sendControl(scene, RfilmPayloads.Action.PAUSE, 0);
        PlaybackState paused = assertSynced(scene, CONTROLLER);
        assertEquals(PlaybackState.Status.PAUSED, paused.status(), "status after pause");

        sendControl(scene, RfilmPayloads.Action.SEEK, 1_000);
        PlaybackState seeked = assertSynced(scene, CONTROLLER);
        assertEquals(1_000L, seeked.anchorOffsetMs(), "offset after seek");
        assertEquals(PlaybackState.Status.PAUSED, seeked.status(), "seek keeps paused");

        sendControl(scene, RfilmPayloads.Action.PLAY, 0);
        assertSynced(scene, CONTROLLER);
        context.waitFor(_ -> ClientClock.isSynced());
        // The client derives the same position from the anchor and its clock as the server does.
        long before = System.nanoTime();
        long serverPos = singleplayer.getServer().computeOnServer(_ ->
            screen(connection.getServerLevel().getBlockEntity(CONTROLLER)).playback().positionAt(ServerClock.nowMs()));
        long clientPos = context.computeOnClient(_ ->
            screen(connection.getClientLevel().getBlockEntity(CONTROLLER)).playback().positionAt(ClientClock.serverNowMs()));
        long elapsedMs = (System.nanoTime() - before) / 1_000_000L;
        if (Math.abs(clientPos - serverPos) > 100 + elapsedMs) {
            throw new AssertionError("Client position " + clientPos + " differs from server position " + serverPos);
        }
        context.runOnClient(mc -> mc.gui.setScreen(null));
    }

    private static void predictionAndPause(Scene scene) {
        ClientGameTestContext context = scene.context;
        TestServerConnection connection = scene.connection;
        // A control request shows its result on the client at once, before the server has answered.
        PlaybackState.Status predicted = context.computeOnClient(_ -> {
            new MediaTarget.Block(CONTROLLER).control(RfilmPayloads.Action.PAUSE, 0);
            return screen(connection.getClientLevel().getBlockEntity(CONTROLLER)).playback().status();
        });
        assertEquals(PlaybackState.Status.PAUSED, predicted, "predicted status");
        connection.waitForServerboundPackets();
        connection.waitForClientboundPackets();
        assertEquals(PlaybackState.Status.PAUSED, assertSynced(scene, CONTROLLER).status(), "confirmed status");

        // Pausing the singleplayer game stops the clock every screen follows.
        sendControl(scene, RfilmPayloads.Action.PLAY, 0);
        context.setScreen(() -> new PauseScreen(true));
        context.waitTicks(3);
        if (!context.computeOnClient(mc -> mc.isPaused() && ClientClock.isFrozen())) {
            throw new AssertionError("Game not paused");
        }
        long a = clientPosition(scene, CONTROLLER);
        context.waitTicks(20);
        long b = clientPosition(scene, CONTROLLER);
        if (b - a > 5) {
            throw new AssertionError("Playback advanced by " + (b - a) + " ms while the game was paused");
        }
        // The control overlay waits too: it is still there after more than its 5 seconds of pause.
        context.runOnClient(_ -> ScreenInteraction.showOverlay(screen(connection.getClientLevel().getBlockEntity(CONTROLLER))));
        context.waitTicks(120);
        if (!context.computeOnClient(_ -> ScreenInteraction.overlayVisible(screen(connection.getClientLevel().getBlockEntity(CONTROLLER))))) {
            throw new AssertionError("The overlay timed out while the game was paused");
        }
        context.setScreen(() -> null);
        context.waitTicks(20);
        long c = clientPosition(scene, CONTROLLER);
        if (c - b < 500) {
            throw new AssertionError("Playback did not continue after unpausing (" + (c - b) + " ms)");
        }
        // Once the game runs again, the overlay's remaining time runs out.
        context.waitFor(_ -> !ScreenInteraction.overlayVisible(screen(connection.getClientLevel().getBlockEntity(CONTROLLER))), 120);
    }

    /// The game destroys and recreates its OpenAL context when the audio device changes (and on quit). Media audio
    /// threads must never touch the dead context (that crashed the JVM), and the sound must come back afterward.
    private static void audioSurvivesSoundEngineRestarts(Scene scene) {
        ClientGameTestContext context = scene.context;
        sendControl(scene, RfilmPayloads.Action.LOOP, 1);
        sendControl(scene, RfilmPayloads.Action.SEEK, 0);
        sendControl(scene, RfilmPayloads.Action.PLAY, 0);
        context.waitFor(_ -> {
            MediaPlayer player = PlayerManager.playerAt(CONTROLLER);
            return player != null && player.loudness() > 0;
        }, 200);
        for (int i = 0; i < 3; i++) {
            context.runOnClient(mc -> mc.getSoundManager().reload());
            context.waitTicks(5);
        }
        context.waitFor(_ -> {
            MediaPlayer player = PlayerManager.playerAt(CONTROLLER);
            return player != null && player.loudness() > 0;
        }, 200);
        sendControl(scene, RfilmPayloads.Action.LOOP, 0);
        sendControl(scene, RfilmPayloads.Action.PAUSE, 0);
    }

    /// Network streams take a while to deliver their first samples, longer than the audio's pre-roll head start, so
    /// the pre-roll starts over. That used to leave every OpenAL buffer stuck on the source, silencing the stream.
    private static void audioStartsFromSlowStream(Scene scene, Path clip, MediaSource video) {
        ClientGameTestContext context = scene.context;
        HttpServer server = slowServer(clip);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/clip.mp4";
            long requested = System.nanoTime();
            scene.setMedia(CONTROLLER, MediaSource.online(url, "clip", video.durationMs()));
            assertEquals(PlaybackState.Status.WAITING, clientState(scene, CONTROLLER).status(), "status while the stream loads");
            // The server waits for this client to buffer the stream, so its beginning isn't missed.
            context.waitFor(_ -> clientState(scene, CONTROLLER).status() == PlaybackState.Status.PLAYING, 400);
            long waitedMs = (System.nanoTime() - requested) / 1_000_000L;
            if (waitedMs < SLOW_SERVER_DELAY_MS) {
                throw new AssertionError("Started playing after " + waitedMs + " ms, before the stream could have loaded");
            }
            if (!context.computeOnClient(_ -> Objects.requireNonNull(PlayerManager.playerAt(CONTROLLER)).isReadyToStart())) {
                throw new AssertionError("Started playing before the client was ready");
            }
            sendControl(scene, RfilmPayloads.Action.LOOP, 1);
            sendControl(scene, RfilmPayloads.Action.PLAY, 0);
            context.waitFor(_ -> {
                MediaPlayer player = PlayerManager.playerAt(CONTROLLER);
                return player != null && player.loudness() > 0;
            }, 400);
        } finally {
            server.stop(0);
        }
        sendControl(scene, RfilmPayloads.Action.LOOP, 0);
        sendControl(scene, RfilmPayloads.Action.PAUSE, 0);
        scene.setMedia(CONTROLLER, video);
    }

    private static final long SLOW_SERVER_DELAY_MS = 700;

    private static HttpServer slowServer(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
            server.createContext("/", exchange -> {
                try (exchange) {
                    Thread.sleep(SLOW_SERVER_DELAY_MS);
                    int from = 0;
                    String range = exchange.getRequestHeaders().getFirst("Range");
                    if (range != null && range.startsWith("bytes=")) {
                        String start = range.substring("bytes=".length(), range.indexOf('-'));
                        from = start.isEmpty() ? 0 : Math.min(Integer.parseInt(start), bytes.length);
                    }
                    exchange.getResponseHeaders().set("Content-Type", "video/mp4");
                    exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
                    if (range != null) {
                        exchange.getResponseHeaders().set("Content-Range", "bytes " + from + "-" + (bytes.length - 1) + "/" + bytes.length);
                    }
                    exchange.sendResponseHeaders(range != null ? 206 : 200, bytes.length - from);
                    exchange.getResponseBody().write(bytes, from, bytes.length - from);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                } catch (IOException _) {
                    // ffmpeg hung up (it was closed or seeked elsewhere).
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- displays

    /// Small RTV on a wall: paused video frame with subtitles; right click toggles; overlay; no outline on the picture.
    private static void smallRtvVideoOverlayAndOutline(Scene scene) {
        ClientGameTestContext context = scene.context;
        // Standing (so right clicks work), eyes at y = -58.38, looking slightly up at the center (y = -58).
        scene.stand(0.5, 1.5, 0.0F, -5.0F);
        scene.pauseAt(CONTROLLER, 1_500);
        scene.waitForPicture(CONTROLLER);
        assertScreenshot(context, "rtv_small_video");

        // The crosshair is on the picture: no outline there.
        if (!context.computeOnClient(_ -> ScreenEffects.isHoveringPicture())) {
            throw new AssertionError("Picture not detected under the crosshair");
        }

        // Right clicking the picture resumes, right clicking again pauses (and shows the overlay).
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(2);
        assertEquals(PlaybackState.Status.PLAYING, clientState(scene, CONTROLLER).status(), "status after clicking a paused picture");
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(2);
        assertEquals(PlaybackState.Status.PAUSED, clientState(scene, CONTROLLER).status(), "status after clicking a playing picture");
        scene.connection.waitForServerboundPackets();
        scene.connection.waitForClientboundPackets();
        // Move to a fixed position for a deterministic overlay; it stays up for a few seconds.
        scene.pauseAt(CONTROLLER, 1_500);
        context.waitTicks(20);
        assertScreenshot(context, "rtv_small_overlay");

        // From behind, the screen is an ordinary block with an outline.
        scene.stand(0.5, 8.5, 180.0F, -5.0F);
        if (context.computeOnClient(_ -> ScreenEffects.isHoveringPicture())) {
            throw new AssertionError("Outline hidden on the back of the screen");
        }
    }

    private static void smallRtvImageLandscapeAndPortrait(Scene scene, MediaSource image) {
        BlockPos support = new BlockPos(20, -59, 6);
        BlockPos controller = support.north().east();
        scene.placeOnServer(ModItems.RTV_SMALL, support, Direction.NORTH, 0.0F);
        scene.setMedia(controller, image);
        scene.view(20.5, -59.62, 1.5, 0.0F, 0.0F);
        scene.waitForPicture(controller);
        assertScreenshot(scene.context, "rtv_small_image");

        boolean rotated = scene.singleplayer.getServer().computeOnServer(_ ->
            ((RtvBlock) ModBlocks.RTV_SMALL).toggleOrientation(scene.connection.getServerLevel(), controller));
        if (!rotated) {
            throw new AssertionError("Could not rotate the RTV to portrait");
        }
        scene.connection.waitForClientboundPackets();
        // Portrait: 2 wide (x 20..22) and 3 tall (y -59..-56).
        scene.view(21.0, -59.12, 0.5, 0.0F, 0.0F);
        scene.waitForPicture(controller);
        scene.context.waitTicks(5);
        assertScreenshot(scene.context, "rtv_small_portrait");
    }

    private static void largeRtvStanding(Scene scene, MediaSource video) {
        // Placed on the ground by a player looking south: it stands facing north, back to the player's look direction.
        BlockPos ground = new BlockPos(40, -61, 8);
        scene.placeOnServer(ModItems.RTV_LARGE, ground, Direction.UP, 0.0F);
        BlockPos placed = ground.above();
        BlockPos controller = ScreenFrame.of(Direction.NORTH).anchorFrom(placed, 2, 0);
        BlockState state = scene.context.computeOnClient(_ -> scene.connection.getClientLevel().getBlockState(controller));
        if (!state.is(ModBlocks.RTV_LARGE) || state.getValue(RtvBlock.FACING) != Direction.NORTH) {
            throw new AssertionError("Large RTV not standing north at " + controller + ": " + state);
        }
        scene.setMedia(controller, video);
        scene.pauseAt(controller, 1_500);
        scene.view(40.0, -59.62, 1.5, 0.0F, 0.0F);
        scene.waitForPicture(controller);
        assertScreenshot(scene.context, "rtv_large_video");
        // From behind and above, which shows the back, the top and one side.
        scene.view(44.0, -55.0, 13.0, 160.0F, 25.0F);
        assertScreenshot(scene.context, "rtv_large_back");
        // The small TV from behind, with its item next to it seen from the front and from behind.
        scene.placeOnServer(ModItems.RTV_SMALL, new BlockPos(330, -61, 8), Direction.UP, 0.0F);
        scene.singleplayer.getServer().runCommand("summon item_display 332.5 -59.0 8.5 {item:{id:\"rfilm:rtv_small\"}}");
        scene.singleplayer.getServer().runCommand("summon item_display 327.5 -59.0 8.5 {item:{id:\"rfilm:rtv_small\"},Rotation:[180f,0f]}");
        scene.view(330.5, -59.0, 12.5, 180.0F, 15.0F);
        scene.context.waitTicks(5);
        assertScreenshot(scene.context, "rtv_small_back");
    }

    private static void panelScreens(Scene scene, MediaSource image) {
        // A 4x3 wall of panels facing north plus one straggler that is not part of the rectangle.
        ScreenFrame north = ScreenFrame.of(Direction.NORTH);
        BlockPos wallOrigin = new BlockPos(62, -60, 8);
        scene.runOnServer(level -> {
            BlockState panel = ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH);
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 3; y++) {
                    level.setBlockAndUpdate(north.cell(wallOrigin, x, y), panel);
                }
            }
            level.setBlockAndUpdate(north.cell(wallOrigin, 4, 0), panel);
            ((PanelBlock) ModBlocks.SCREEN_PANEL).form(level, wallOrigin);
        });
        scene.connection.waitForClientboundPackets();
        scene.view(60.5, -59.9, 2.5, 0.0F, 3.0F);
        scene.context.waitTicks(10);
        assertScreenshot(scene.context, "panels_wall_formed");
        scene.setMedia(wallOrigin, image);
        scene.waitForPicture(wallOrigin);
        assertScreenshot(scene.context, "panels_wall_image");
        scene.singleplayer.getServer().runCommand("summon item_display 64.5 -59.0 9.0 {item:{id:\"rfilm:screen_panel\"}}");
        scene.view(60.5, -59.9, 13.5, 180.0F, 3.0F);
        scene.context.waitTicks(5);
        assertScreenshot(scene.context, "panels_wall_back");

        // 4x3 panels lying on the floor, facing up; seen from above with north at the top of the view.
        ScreenFrame up = ScreenFrame.of(Direction.UP);
        BlockPos floorOrigin = new BlockPos(78, -60, 10);
        scene.runOnServer(level -> {
            BlockState panel = ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.UP);
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 3; y++) {
                    level.setBlockAndUpdate(up.cell(floorOrigin, x, y), panel);
                }
            }
            ((PanelBlock) ModBlocks.SCREEN_PANEL).form(level, floorOrigin);
        });
        scene.connection.waitForClientboundPackets();
        scene.setMedia(floorOrigin, image);
        scene.view(80.0, -55.5, 9.5, 180.0F, 90.0F);
        scene.waitForPicture(floorOrigin);
        assertScreenshot(scene.context, "panels_floor_image");
    }

    private static void projector(Scene scene, MediaSource image, MediaSource video) {
        // On a block, so the picture (centered on the lens) clears the ground. A block in the beam casts a shadow on
        // the wall, and the pillars beside the beam catch the picture on their sides.
        BlockPos projector = new BlockPos(100, -59, 0);
        BlockPos shadowCaster = new BlockPos(100, -59, 4);
        scene.runOnServer(level -> {
            level.setBlockAndUpdate(projector.below(), Blocks.STONE.defaultBlockState());
            for (int x = 92; x <= 108; x++) {
                for (int y = -60; y <= -50; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, 8), Blocks.STONE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(shadowCaster, Blocks.STONE.defaultBlockState());
            for (int y = -60; y <= -57; y++) {
                level.setBlockAndUpdate(new BlockPos(102, y, 6), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(98, y, 6), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(projector, ModBlocks.PROJECTOR.defaultBlockState().setValue(ProjectorBlock.FACING, Direction.SOUTH));
        });
        scene.connection.waitForClientboundPackets();
        scene.setMedia(projector, image);
        scene.view(100.5, -57.8, -4.5, 0.0F, 8.0F);
        scene.waitForPicture(projector);
        scene.waitForProjection(projector);
        assertScreenshot(scene.context, "projector_day");

        scene.singleplayer.getServer().runCommand("time set midnight");
        scene.connection.waitForClientboundPackets();
        scene.context.waitTicks(25);
        assertScreenshot(scene.context, "projector_night");
        scene.singleplayer.getServer().runCommand("time set noon");
        scene.connection.waitForClientboundPackets();

        projectionFollowsBlockChanges(scene, projector, shadowCaster);
        projectionFollowsChunkLoading(scene, projector);
        projectionsStayInTheirLevel(scene, projector);

        // The subtitle is projected over the picture, bending around the pillars with it, rather than drawn flat.
        scene.setMedia(projector, video);
        scene.pauseAt(projector, 1_500);
        scene.waitForPicture(projector);
        assertScreenshot(scene.context, "projector_subtitles");

        scene.runOnServer(level -> level.removeBlock(projector, false));
        scene.connection.waitForClientboundPackets();
        scene.context.waitTick();
        scene.context.runOnClient(mc -> {
            if (projectors(mc).isTracked(projector) || projectors(mc).trackedSections() != 0) {
                throw new AssertionError("The removed projector still tracks " + projectors(mc).trackedSections() + " sections");
            }
        });
    }

    /// The shared scan sees a block change as soon as it arrives, and the mesh follows on the next frame rather than
    /// after a recompute interval.
    private static void projectionFollowsBlockChanges(Scene scene, BlockPos projector, BlockPos shadowCaster) {
        scene.context.runOnClient(mc -> {
            if (!projectors(mc).occludes(shadowCaster)) {
                throw new AssertionError("The block in the beam is not seen as occluding");
            }
        });
        scene.runOnServer(level -> level.removeBlock(shadowCaster, false));
        scene.connection.waitForClientboundPackets();
        scene.context.runOnClient(mc -> {
            if (projectors(mc).occludes(shadowCaster)) {
                throw new AssertionError("The removed block still occludes");
            }
        });
        // Two ticks rather than one: the light update the server sends after the block marks the mesh dirty once more.
        scene.context.waitFor(mc -> projectors(mc).quadCount(projector) > 0, 2);
        scene.context.waitTicks(15);
        assertScreenshot(scene.context, "projector_block_removed");
    }

    /// Leaving unloads the chunks around the projector (and the projector with them); coming back loads them again.
    private static void projectionFollowsChunkLoading(Scene scene, BlockPos projector) {
        scene.view(100.5, -57.8, 4000.5, 0.0F, 8.0F);
        scene.context.waitFor(mc -> !projectors(mc).isTracked(projector) && projectors(mc).trackedSections() == 0, 400);
        scene.view(100.5, -57.8, -4.5, 0.0F, 8.0F);
        scene.waitForPicture(projector);
        scene.waitForProjection(projector);
        assertScreenshot(scene.context, "projector_block_removed");
    }

    /// Each level has its own tracker: another dimension starts with nothing tracked, and coming back to a new level
    /// object builds the projection afresh.
    private static void projectionsStayInTheirLevel(Scene scene, BlockPos projector) {
        ProjectorTracker overworld = scene.context.computeOnClient(RfilmClientGameTest::projectors);
        scene.singleplayer.getServer().runCommand("execute in minecraft:the_nether run tp @a 100.5 64 0.5");
        scene.connection.waitForClientboundPackets();
        scene.context.waitFor(mc -> mc.level != null && mc.level.dimension() == Level.NETHER, 400);
        scene.context.runOnClient(mc -> {
            if (projectors(mc).trackedSections() != 0) {
                throw new AssertionError("The nether tracks " + projectors(mc).trackedSections() + " sections");
            }
        });
        scene.singleplayer.getServer().runCommand("execute in minecraft:overworld run tp @a 100.5 -57.8 -4.5");
        scene.connection.waitForClientboundPackets();
        scene.context.waitFor(mc -> mc.level != null && mc.level.dimension() == Level.OVERWORLD, 400);
        scene.view(100.5, -57.8, -4.5, 0.0F, 8.0F);
        if (scene.context.computeOnClient(RfilmClientGameTest::projectors) == overworld) {
            throw new AssertionError("The overworld kept its old tracker");
        }
        scene.waitForPicture(projector);
        scene.waitForProjection(projector);
        assertScreenshot(scene.context, "projector_block_removed");
    }

    private static void phone(Scene scene, MediaSource image) {
        ClientGameTestContext context = scene.context;
        context.setScreen(PhoneScreen::new);
        context.runOnClient(_ -> MediaTarget.Phone.INSTANCE.setMedia(image));
        context.waitFor(_ -> PhoneSession.player() != null && PhoneSession.player().texture() != null, 600);
        context.waitTicks(5);
        assertScreenshot(context, "phone_image");
        // The phone pauses when put away, but not while its subtitles are being set up.
        context.clickScreenButton("gui.rfilm.control.subtitles");
        context.waitForScreen(SubtitleScreen.class);
        context.waitTicks(3);
        assertEquals(PlaybackState.Status.PLAYING, context.computeOnClient(_ -> PhoneSession.state().status()), "phone status in the subtitle screen");
        context.setScreen(() -> null);
        context.waitTicks(3);
        assertEquals(PlaybackState.Status.PAUSED, context.computeOnClient(_ -> PhoneSession.state().status()), "status of a phone put away");
    }

    private static void typedPathChoosesLocalFile(ClientGameTestContext context, Path clip) {
        AtomicReference<@Nullable Path> chosen = new AtomicReference<>();
        context.setScreen(() -> new LocalFileScreen(new PauseScreen(true), chosen::set));
        context.getInput().typeChars("videos/clip.mp4");
        context.clickScreenButton("gui.rfilm.local.use_path");
        if (chosen.get() != null || !context.computeOnClient(mc -> mc.gui.screen() instanceof LocalFileScreen)) {
            throw new AssertionError("A relative path was accepted");
        }

        context.setScreen(() -> new LocalFileScreen(new PauseScreen(true), chosen::set));
        context.getInput().typeChars("\"" + clip.toAbsolutePath() + "\"");
        context.clickScreenButton("gui.rfilm.local.use_path");
        if (!clip.toAbsolutePath().equals(chosen.get())) {
            throw new AssertionError("Typing " + clip + " chose " + chosen.get());
        }
        if (!context.computeOnClient(mc -> mc.gui.screen() instanceof PauseScreen)) {
            throw new AssertionError("Choosing a file did not return to the previous screen");
        }
        context.setScreen(() -> null);
    }

    private static void controlScreen(Scene scene) {
        ClientGameTestContext context = scene.context;
        scene.view(0.5, -59.62, 1.5, 0.0F, 0.0F);
        scene.pauseAt(CONTROLLER, 1_500);
        scene.waitForPicture(CONTROLLER);
        context.setScreen(() -> new MediaControlScreen(new MediaTarget.Block(CONTROLLER)));
        context.waitTicks(5);
        assertScreenshot(context, "control_screen");
        context.clickScreenButton("gui.rfilm.control.subtitles");
        context.waitForScreen(SubtitleScreen.class);
        context.waitTicks(5);
        assertScreenshot(context, "subtitle_screen");
        subtitleTiming(scene);
        subtitleTrack(scene);
        subtitleSize(context);
        context.setScreen(() -> null);
    }

    /// The clip's only subtitle lasts from 0 to 3 seconds, and playback is paused at 1.5 seconds.
    private static void subtitleTiming(Scene scene) {
        ClientGameTestContext context = scene.context;
        assertEquals("rfilm test subtitle", subtitleAt(scene, 1_500), "subtitle before shifting");
        for (int i = 0; i < 16; i++) {
            context.clickScreenButton("+");
        }
        assertEquals(null, subtitleAt(scene, 1_500), "subtitle shifted 1.6 seconds later");
        assertEquals("rfilm test subtitle", subtitleAt(scene, 1_600), "start of the shifted subtitle");
        context.clickScreenButton("-");
        assertEquals("rfilm test subtitle", subtitleAt(scene, 1_500), "subtitle shifted 1.5 seconds later");
    }

    private static void subtitleTrack(Scene scene) {
        ClientGameTestContext context = scene.context;
        context.clickScreenButton("Track: clip.en.srt");
        context.waitForScreen(SubtitleTrackScreen.class);
        context.waitTicks(2);
        assertScreenshot(context, "subtitle_track_screen");
        // The current track is selected, and the Japanese one is right below it.
        context.getInput().pressKey(InputConstants.KEY_DOWN);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitForScreen(SubtitleScreen.class);
        context.waitFor(_ -> "日本語の字幕".equals(Objects.requireNonNull(PlayerManager.playerAt(CONTROLLER)).subtitleAt(1_500)), 100);
    }

    private static void subtitleSize(ClientGameTestContext context) {
        double[] rightEnd = context.computeOnClient(mc -> {
            String name = Component.translatable("gui.rfilm.subtitles.size").getString();
            AbstractSliderButton slider = Objects.requireNonNull(mc.gui.screen()).children().stream()
                .filter(AbstractSliderButton.class::isInstance).map(AbstractSliderButton.class::cast)
                .filter(s -> s.getMessage().getString().startsWith(name)).findFirst().orElseThrow();
            double scale = mc.getWindow().getGuiScale();
            return new double[]{(slider.getRight() - 1) * scale, (slider.getY() + slider.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(rightEnd[0], rightEnd[1]);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
        assertEquals(ClientConfig.MAX_SUBTITLE_SIZE, context.computeOnClient(_ -> ClientConfig.get().subtitleSizePercent), "subtitle size");
        context.runOnClient(_ -> {
            ClientConfig.get().subtitleSizePercent = 100;
            ClientConfig.get().save();
        });
    }

    private static @Nullable String subtitleAt(Scene scene, long positionMs) {
        return scene.context.computeOnClient(_ -> Objects.requireNonNull(
            PlayerManager.playerOf(screen(scene.connection.getClientLevel().getBlockEntity(CONTROLLER)))).subtitleAt(positionMs));
    }

    /// The decoders and the texture belong to the client block entity and must go with it.
    private static void breakingTheScreenReleasesItsPlayer(Scene scene) {
        ClientGameTestContext context = scene.context;
        scene.waitForPicture(CONTROLLER);
        ScreenBlockEntity clientScreen = context.computeOnClient(_ -> screen(scene.connection.getClientLevel().getBlockEntity(CONTROLLER)));
        MediaPlayer player = context.computeOnClient(_ -> PlayerManager.playerOf(clientScreen));
        scene.runOnServer(level -> level.removeBlock(CONTROLLER, false));
        scene.connection.waitForClientboundPackets();
        context.waitFor(_ -> clientScreen.isRemoved(), 100);
        context.runOnClient(_ -> {
            if (clientScreen.clientData() != null) {
                throw new AssertionError("The removed screen kept its client data");
            }
            if (player == null || player.texture() != null) {
                throw new AssertionError("The removed screen's player was not closed: " + player);
            }
        });
    }

    /// Speakers face north; the large one grows west from its anchor, to the viewer's right.
    private static void speakers(Scene scene) {
        scene.placeOnServer(ModItems.SPEAKER_SMALL, new BlockPos(300, -61, 10), Direction.UP, 0.0F);
        scene.placeOnServer(ModItems.SPEAKER_MEDIUM, new BlockPos(302, -61, 10), Direction.UP, 0.0F);
        scene.placeOnServer(ModItems.SPEAKER_LARGE, new BlockPos(305, -61, 10), Direction.UP, 0.0F);
        scene.view(302.5, -59.5, 4.5, 0.0F, 10.0F);
        assertScreenshot(scene.context, "speakers_front");
        scene.view(302.5, -59.5, 16.5, 180.0F, 10.0F);
        assertScreenshot(scene.context, "speakers_back");
    }

    // ---------------------------------------------------------------- technicolor torch

    private static void technicolorTorch(Scene scene) {
        ClientGameTestContext context = scene.context;
        // West of the RTVs, so the screenshots look away from their moving pictures.
        BlockPos standing = new BlockPos(-10, -60, 2);
        BlockPos wall = new BlockPos(-10, -60, 4);
        scene.placeOnServer(ModItems.TECHNICOLOR_TORCH, standing.below(), Direction.UP, 0.0F);
        scene.placeOnServer(ModItems.TECHNICOLOR_TORCH, wall.west(), Direction.EAST, 0.0F);
        // The torches give off dust every frame, too fast for clearing the particles to keep the screenshots steady.
        ParticleStatus particles = context.computeOnClient(mc -> mc.options.particles().get());
        boolean hudHidden = context.computeOnClient(mc -> mc.gui.hud.isHidden());
        context.runOnClient(mc -> {
            mc.options.particles().set(ParticleStatus.MINIMAL);
            if (!mc.gui.hud.isHidden()) {
                mc.gui.hud.toggle();
            }
        });

        scene.stand(-7.5, 3.0, 90.0F, 25.0F);
        context.getInput().lookAt(standing);
        context.getInput().pressKey(options -> options.keyUse);
        context.waitFor(mc -> mc.gui.screen() instanceof TechnicolorTorchScreen, 100);
        for (int i = 0; i < 7; i++) {
            context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        }
        context.getInput().typeChars("#3080FF");
        context.waitTicks(2);
        assertEquals(0x3080FF, context.computeOnClient(mc -> ((TechnicolorTorchScreen) Objects.requireNonNull(mc.gui.screen())).rgb()),
            "color picked by typing");
        assertScreenshot(context, "technicolor_torch_screen");
        context.clickScreenButton("gui.done");
        scene.connection.waitForServerboundPackets();
        scene.connection.waitForClientboundPackets();
        assertEquals(0x3080FF, scene.singleplayer.getServer().computeOnServer(_ -> torch(scene.connection.getServerLevel().getBlockEntity(standing)).color()),
            "server torch color");
        assertEquals(0x3080FF, context.computeOnClient(_ -> torch(scene.connection.getClientLevel().getBlockEntity(standing)).color()),
            "client torch color");

        // Recolored without the client asking: the update packet alone must get the flame re-tinted.
        scene.runOnServer(level -> torch(level.getBlockEntity(wall)).setColor(0xFF3020));
        scene.connection.waitForClientboundPackets();
        // Standing rather than a spectator view: creative players keep flying after spectator mode, which widens the
        // view and would throw off the later screenshots.
        scene.stand(-7.5, 3.0, 90.0F, 25.0F);
        // A torch in the hotbar but not in hand: the GUI renders item tints differently from the hand.
        scene.runOnServer(_ -> {
            ServerPlayer player = scene.connection.getServerPlayer();
            player.getInventory().setSelectedSlot(0);
            player.getInventory().setItem(0, ItemStack.EMPTY);
            player.getInventory().setItem(1, new ItemStack(ModItems.TECHNICOLOR_TORCH));
        });
        scene.connection.waitForClientboundPackets();
        context.waitTicks(5);
        // Getting the torch unlocks recipes, and the toast's slide-in would make the screenshot timing dependent.
        context.runOnClient(mc -> {
            mc.gui.toastManager().clear();
            mc.gui.hud.toggle();
        });
        context.waitTicks(1);
        assertScreenshot(context, "technicolor_torches");
        context.runOnClient(mc -> mc.gui.hud.toggle());
        scene.runOnServer(_ -> scene.connection.getServerPlayer().getInventory().setItem(1, ItemStack.EMPTY));

        context.runOnClient(mc -> {
            mc.options.particles().set(particles);
            if (mc.gui.hud.isHidden() != hudHidden) {
                mc.gui.hud.toggle();
            }
        });
        scene.runOnServer(level -> {
            level.removeBlock(standing, false);
            level.removeBlock(wall, false);
            level.setBlockAndUpdate(standing.below(), Blocks.GRASS_BLOCK.defaultBlockState());
            level.removeBlock(wall.west(), false);
        });
        scene.connection.waitForClientboundPackets();
    }

    private static TechnicolorTorchBlockEntity torch(@Nullable Object be) {
        if (be instanceof TechnicolorTorchBlockEntity torch) {
            return torch;
        }
        throw new AssertionError("No technicolor torch block entity: " + be);
    }

    // ---------------------------------------------------------------- helpers

    private record Scene(ClientGameTestContext context, TestSingleplayerContext singleplayer, TestServerConnection connection) {
        void runOnServer(Consumer<ServerLevel> action) {
            singleplayer.getServer().runOnServer(_ -> action.accept(connection.getServerLevel()));
        }

        /// A camera position: the player becomes a spectator (no gravity), so any position holds.
        void view(double x, double y, double z, float yaw, float pitch) {
            gameMode("spectator");
            teleport(x, y, z, yaw, pitch);
        }

        /// Stands the player (in creative, able to use things) on the ground at y = -60.
        void stand(double x, double z, float yaw, float pitch) {
            gameMode("creative");
            teleport(x, -60.0, z, yaw, pitch);
        }

        private void gameMode(String mode) {
            singleplayer.getServer().runCommand("gamemode " + mode + " @a");
            connection.waitForClientboundPackets();
        }

        private void teleport(double x, double y, double z, float yaw, float pitch) {
            singleplayer.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.3f %.3f %.3f %.1f %.1f", x, y, z, yaw, pitch));
            connection.waitForClientboundPackets();
            context.waitTicks(3);
            connection.waitForChunksRender();
            Vec3 at = new Vec3(x, y, z);
            double off = context.computeOnClient(mc -> Objects.requireNonNull(mc.player).position().distanceTo(at));
            if (off > 0.05) {
                throw new AssertionError("Player is not at " + at + " (off by " + off + ")");
            }
        }

        /// Uses `item` on a face of `support` (made stone), as a server-side player looking at `yaw`.
        void placeOnServer(Item item, BlockPos support, Direction face, float yaw) {
            gameMode("creative");
            runOnServer(level -> {
                ServerPlayer player = connection.getServerPlayer();
                level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
                player.setYRot(yaw);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                Vec3 hit = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(hit, face, support, false)));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            });
            connection.waitForClientboundPackets();
        }

        void setMedia(BlockPos pos, MediaSource source) {
            runOnServer(level -> screen(level.getBlockEntity(pos)).setMedia(source));
            connection.waitForClientboundPackets();
        }

        void pauseAt(BlockPos pos, long positionMs) {
            runOnServer(level -> {
                ScreenBlockEntity be = screen(level.getBlockEntity(pos));
                long now = ServerClock.nowMs();
                be.setPlayback(be.playback().pause(now).seek(positionMs, now));
            });
            connection.waitForClientboundPackets();
        }

        /// Waits until the projector's mesh is built, and a little longer for the light around it to settle.
        void waitForProjection(BlockPos pos) {
            context.waitFor(mc -> projectors(mc).quadCount(pos) > 0, 400);
            context.waitTicks(15);
        }

        /// Waits until the screen shows a decoded picture, and a little longer for a new still frame to arrive.
        void waitForPicture(BlockPos pos) {
            context.waitFor(_ -> {
                MediaPlayer player = PlayerManager.playerAt(pos);
                return player != null && player.texture() != null;
            }, 600);
            context.waitTicks(15);
        }
    }

    private static void assertScreenshot(ClientGameTestContext context, String name) {
        // Stray particles would make the comparison flaky.
        context.runOnClient(mc -> mc.particleEngine.clearParticles());
        context.waitTicks(1);
        context.assertScreenshotEquals(TestScreenshotComparisonOptions.of(name)
            .withAlgorithm(TestScreenshotComparisonAlgorithm.meanSquaredDifference(SCREENSHOT_TOLERANCE))
            .save());
    }

    private static void sendControl(Scene scene, RfilmPayloads.Action action, long value) {
        scene.context.runOnClient(_ -> ClientPlayNetworking.send(new RfilmPayloads.Control(CONTROLLER, action, value)));
        scene.connection.waitForServerboundPackets();
        scene.connection.waitForClientboundPackets();
    }

    private static PlaybackState clientState(Scene scene, BlockPos pos) {
        return scene.context.computeOnClient(_ -> screen(scene.connection.getClientLevel().getBlockEntity(pos)).playback());
    }

    private static long clientPosition(Scene scene, BlockPos pos) {
        return scene.context.computeOnClient(_ ->
            screen(scene.connection.getClientLevel().getBlockEntity(pos)).playback().positionAt(ClientClock.serverNowMs()));
    }

    /// Asserts that the client's copy of the screen state equals the server's, and returns it.
    private static PlaybackState assertSynced(Scene scene, BlockPos pos) {
        PlaybackState server = scene.singleplayer.getServer().computeOnServer(_ -> screen(scene.connection.getServerLevel().getBlockEntity(pos)).playback());
        PlaybackState client = clientState(scene, pos);
        assertEquals(server, client, "client playback state");
        return server;
    }

    private static ProjectorTracker projectors(Minecraft mc) {
        return ProjectorTracker.of(Objects.requireNonNull(mc.level));
    }

    private static ScreenBlockEntity screen(@Nullable Object be) {
        if (be instanceof ScreenBlockEntity screen) {
            return screen;
        }
        throw new AssertionError("No screen block entity: " + be);
    }

    private static void assertEquals(@Nullable Object expected, @Nullable Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static Path extract(String... names) {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("rfilm-test");
        try {
            Files.createDirectories(dir);
            for (String name : names) {
                try (InputStream in = RfilmClientGameTest.class.getResourceAsStream("/rfilm-test/" + name)) {
                    if (in == null) {
                        throw new AssertionError("Missing test resource " + name);
                    }
                    Files.copy(in, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException e) {
            throw new AssertionError("Could not extract test media", e);
        }
        return dir;
    }
}
