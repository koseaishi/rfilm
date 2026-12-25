package dev.rfilm.test;

import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.ClientConfig;
import dev.rfilm.client.gui.LocalFilePicker;
import dev.rfilm.client.gui.LocalFileScreen;
import dev.rfilm.client.gui.MediaControlScreen;
import dev.rfilm.client.gui.MediaTarget;
import dev.rfilm.client.gui.PhoneScreen;
import dev.rfilm.client.interact.ScreenInteraction;
import dev.rfilm.client.media.BinaryLocator;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.PhoneSession;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.client.projection.CpuRaycaster;
import dev.rfilm.client.projection.ProjectionCompute;
import dev.rfilm.client.projection.ProjectionManager;
import dev.rfilm.client.projection.ProjectionMath;
import dev.rfilm.client.projection.ProjectionMesh;
import dev.rfilm.client.projection.ProjectionQuality;
import dev.rfilm.client.projection.ProjectionRaycaster;
import dev.rfilm.client.projection.RaycastJob;
import dev.rfilm.client.projection.RaycastResult;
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
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Objects;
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
        Path dir = extract("clip.mp4", "clip.en.srt", "picture.png");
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
            typedPathChoosesLocalFile(context, clip);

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
            projector(scene, image);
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

    private static void projector(Scene scene, MediaSource image) {
        // On a block, so the picture (centered on the lens) clears the ground. A block in the beam casts a shadow on
        // the wall, and the pillars beside the beam catch the picture on their sides (fancy mode only).
        BlockPos projector = new BlockPos(100, -59, 0);
        scene.runOnServer(level -> {
            level.setBlockAndUpdate(projector.below(), Blocks.STONE.defaultBlockState());
            for (int x = 92; x <= 108; x++) {
                for (int y = -60; y <= -50; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, 8), Blocks.STONE.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(new BlockPos(100, -59, 4), Blocks.STONE.defaultBlockState());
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
        assertScreenshot(scene.context, "projector_fancy_day");

        scene.singleplayer.getServer().runCommand("time set midnight");
        scene.connection.waitForClientboundPackets();
        scene.context.waitTicks(25);
        assertScreenshot(scene.context, "projector_fancy_night");

        scene.context.runOnClient(_ -> {
            ClientConfig.get().projection = ProjectionQuality.FAST;
            ProjectionManager.invalidateAll();
        });
        scene.context.waitTicks(25);
        assertScreenshot(scene.context, "projector_fast_night");
        scene.context.runOnClient(_ -> {
            ClientConfig.get().projection = ProjectionQuality.FANCY;
            ProjectionManager.invalidateAll();
        });
        scene.singleplayer.getServer().runCommand("time set noon");
        scene.connection.waitForClientboundPackets();

        gpuMatchesCpu(scene, projector);
    }

    /// The compute shader (Vulkan or OpenGL, whichever the game uses) gives the same projection as the CPU code.
    private static void gpuMatchesCpu(Scene scene, BlockPos projector) {
        scene.context.waitFor(_ -> {
            ProjectionCompute.get();
            return ProjectionCompute.activeName() != null;
        }, 400);
        String name = scene.context.computeOnClient(_ -> ProjectionCompute.activeName());
        System.out.println("[rfilm-test] projections computed with " + name);
        if (!Boolean.getBoolean("rfilm.projection.cpu") && "CPU".equals(name)) {
            throw new AssertionError("Projections fell back to the CPU: the GPU compute path failed (see the log)");
        }
        RaycastJob job = scene.context.computeOnClient(mc -> {
            int[] occupancy = ProjectionManager.scan(Objects.requireNonNull(mc.level), projector, Direction.SOUTH);
            float[] tan = ProjectionMath.tangents(16.0 / 9.0);
            return new RaycastJob(occupancy, ProjectionMath.candidateFaces(occupancy, tan[0], tan[1]), tan[0], tan[1]);
        });
        ProjectionRaycaster.Pending pending = scene.context.computeOnClient(_ -> ProjectionCompute.get().submit(job));
        @Nullable RaycastResult[] gpu = new RaycastResult[1];
        scene.context.waitFor(_ -> {
            try {
                gpu[0] = pending.poll();
            } catch (Exception e) {
                throw new AssertionError("GPU raycast failed", e);
            }
            return gpu[0] != null;
        }, 200);
        RaycastResult gpuResult = Objects.requireNonNull(gpu[0]);
        RaycastResult cpu = CpuRaycaster.run(job);

        int faces = job.faces().length;
        int lit = 0;
        int differing = 0;
        int shadowed = 0;
        for (int f = 0; f < faces; f++) {
            lit += Integer.bitCount(cpu.masks()[f]);
            differing += Integer.bitCount(cpu.masks()[f] ^ gpuResult.masks()[f]);
            if (cpu.masks()[f] != 0 && cpu.masks()[f] != 0xFFFF) {
                shadowed++;
            }
        }
        float uvError = 0;
        for (int i = 0; i < cpu.uvs().length; i++) {
            uvError = Math.max(uvError, Math.abs(cpu.uvs()[i] - gpuResult.uvs()[i]));
        }
        System.out.printf(Locale.ROOT, "[rfilm-test] %d faces, %d lit parts, %d differ, %d partly shadowed faces, UV error %.2e%n",
            faces, lit, differing, shadowed, uvError);
        if (faces < 20 || lit < 100 || shadowed == 0) {
            throw new AssertionError("Test scene too simple: " + faces + " faces, " + lit + " lit");
        }
        // Float rounding may differ between GPU and CPU on rays grazing an edge; anything more is a real difference.
        if (differing > lit / 200) {
            throw new AssertionError(differing + " of " + lit + " lit parts differ between " + name + " and the CPU");
        }
        if (uvError > 1.0E-4F) {
            throw new AssertionError("UVs differ by " + uvError + " between " + name + " and the CPU");
        }
    }

    private static void phone(Scene scene, MediaSource image) {
        ClientGameTestContext context = scene.context;
        context.setScreen(PhoneScreen::new);
        context.runOnClient(_ -> MediaTarget.Phone.INSTANCE.setMedia(image));
        context.waitFor(_ -> PhoneSession.player() != null && PhoneSession.player().texture() != null, 600);
        context.waitTicks(5);
        assertScreenshot(context, "phone_image");
        context.setScreen(() -> null);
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
        context.setScreen(() -> null);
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

        /// Waits until the projector's projection is computed and baked with light.
        void waitForProjection(BlockPos pos) {
            context.waitFor(_ -> {
                ProjectionMesh mesh = ProjectionManager.meshAt(pos);
                return mesh != null && mesh.polygonCount() > 0;
            }, 400);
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
