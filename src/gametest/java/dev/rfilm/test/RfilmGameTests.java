package dev.rfilm.test;

import dev.rfilm.block.LitScreen;
import dev.rfilm.block.MultiCellBlock;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.ProjectorBlock;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.block.TechnicolorTorchBlock;
import dev.rfilm.block.entity.PanelBlockEntity;
import dev.rfilm.block.entity.RtvBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.item.RemoteItem;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.PanelRectangleFinder;
import dev.rfilm.multiblock.ProjectorGeometry;
import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.network.RfilmPayloads;
import dev.rfilm.network.ScreenControl;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModDataComponents;
import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public class RfilmGameTests {
    private static final String ARENA = "rfilm-test:arena";

    // ---------------------------------------------------------------- helpers

    private static void place(GameTestHelper h, Player player, Item item, BlockPos supportRel, Direction face) {
        BlockPos abs = h.absolutePos(supportRel);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        Vec3 hitPoint = Vec3.atCenterOf(abs).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        BlockHitResult hit = new BlockHitResult(hitPoint, face, abs, false);
        player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static void assertCells(GameTestHelper h, Block block, BlockPos anchorRel, Direction facing, int width, int height) {
        assertCellsResolveTo(h, block, anchorRel, facing, width, height);
        ScreenFrame frame = ScreenFrame.of(facing);
        h.assertFalse(h.getBlockState(frame.cell(anchorRel, width, 0)).is(block), "structure too wide");
        h.assertFalse(h.getBlockState(frame.cell(anchorRel, 0, height)).is(block), "structure too tall");
    }

    private static void assertCellsResolveTo(GameTestHelper h, Block block, BlockPos anchorRel, Direction facing, int width, int height) {
        ScreenFrame frame = ScreenFrame.of(facing);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                BlockPos cell = frame.cell(anchorRel, x, y);
                BlockState state = h.getBlockState(cell);
                h.assertTrue(state.is(block), "expected " + block + " at " + cell + " but found " + state);
                h.assertTrue(state.getValue(MultiCellBlock.FACING) == facing, "wrong facing at " + cell + ": " + state);
                h.assertTrue(state.getValue(MultiCellBlock.CONTROLLER) == (x == 0 && y == 0), "wrong controller flag at " + cell + ": " + state);
                BlockPos controller = ((MultiCellBlock) block).controllerOf(h.getLevel(), state, h.absolutePos(cell));
                h.assertTrue(Objects.equals(h.absolutePos(anchorRel), controller), "cell " + cell + " resolves to controller " + controller);
            }
        }
    }

    private static void assertCellsGone(GameTestHelper h, Block block, BlockPos anchorRel, Direction facing, int width, int height) {
        ScreenFrame frame = ScreenFrame.of(facing);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                h.assertTrue(h.getBlockState(frame.cell(anchorRel, x, y)).isAir(), "cell left behind at " + frame.cell(anchorRel, x, y));
            }
        }
    }

    private static BlockPos anchorFor(BlockPos placedRel, Direction facing, int width) {
        return ScreenFrame.of(facing).anchorFrom(placedRel, (width - 1) / 2, 0);
    }

    private static BlockPos wallRtv(GameTestHelper h, Player player, BlockPos support, Direction facing) {
        h.setBlock(support, Blocks.STONE);
        place(h, player, ModItems.RTV_SMALL, support, facing);
        return anchorFor(support.relative(facing), facing, 3);
    }

    // ---------------------------------------------------------------- RTV placement

    @GameTest(structure = ARENA)
    public void rtvWallMountedAllFacings(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        int i = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos support = new BlockPos(5 + (i % 2) * 12, 3, 5 + (i / 2) * 12);
            BlockPos anchor = wallRtv(h, player, support, facing);
            assertCells(h, ModBlocks.RTV_SMALL, anchor, facing, 3, 2);
            h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(anchor)) instanceof RtvBlockEntity, "controller has no block entity");
            i++;
        }
        h.succeed();
    }

    // Light propagates on the light engine's worker thread, which can fall well behind the server thread on a slow CI
    // runner.
    @GameTest(structure = ARENA, maxTicks = 200)
    public void screensGlowForwardWhileShowingAPicture(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        player.setYRot(Direction.NORTH.toYRot());
        BlockPos floor = new BlockPos(8, 0, 8);
        place(h, player, ModItems.RTV_LARGE, floor, Direction.UP);
        Direction facing = Direction.SOUTH;
        BlockPos anchor = h.absolutePos(anchorFor(floor.above(), facing, 6));
        BlockState controller = h.getLevel().getBlockState(anchor);
        RtvBlock rtv = (RtvBlock) controller.getBlock();
        List<BlockPos> cells = rtv.cells(controller, anchor);
        BlockPos middle = rtv.frame(controller).cell(anchor, 1, 0);
        h.assertFalse(controller.getValue(LitScreen.LIT), "dark before any media");

        ScreenBlockEntity screen = (ScreenBlockEntity) Objects.requireNonNull(h.getLevel().getBlockEntity(anchor));
        screen.setMedia(MediaSource.online("https://example.com/video", "Video", 60_000L));
        for (BlockPos cell : cells) {
            h.assertTrue(h.getLevel().getBlockState(cell).getValue(LitScreen.LIT), "cell " + cell + " lit");
        }
        h.succeedWhen(() -> {
            int front = h.getLevel().getBrightness(LightLayer.BLOCK, middle.relative(facing));
            int behind = h.getLevel().getBrightness(LightLayer.BLOCK, middle.relative(facing.getOpposite()));
            h.assertValueEqual(front, 14, "block light in front of the screen");
            // The back slab stops the light: it only reaches behind by going round the screen's edges.
            h.assertTrue(behind <= 12, "block light behind the screen is " + behind);
        });
    }

    @GameTest(structure = ARENA)
    public void rtvStandingAllFacings(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        int i = 0;
        for (Direction look : Direction.Plane.HORIZONTAL) {
            player.setYRot(look.toYRot());
            BlockPos floor = new BlockPos(5 + (i % 2) * 12, 0, 5 + (i / 2) * 12);
            place(h, player, ModItems.RTV_SMALL, floor, Direction.UP);
            Direction facing = look.getOpposite();
            assertCells(h, ModBlocks.RTV_SMALL, anchorFor(floor.above(), facing, 3), facing, 3, 2);
            i++;
        }
        h.succeed();
    }

    @GameTest(structure = ARENA)
    public void rtvObstructedPlacementFails(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = new BlockPos(10, 2, 10);
        BlockPos placed = support.north();
        h.setBlock(support, Blocks.STONE);
        h.setBlock(placed.above(), Blocks.STONE);
        place(h, player, ModItems.RTV_SMALL, support, Direction.NORTH);
        h.assertTrue(h.getBlockState(placed).isAir(), "RTV was placed despite an obstruction");
        h.succeed();
    }

    /// Cells don't store their position in the structure, so touching structures must still resolve apart.
    @GameTest(structure = ARENA)
    public void touchingRtvsStaySeparate(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        Direction facing = Direction.NORTH;
        Direction right = ScreenFrame.of(facing).right();
        BlockPos supportA = new BlockPos(10, 2, 6);
        BlockPos anchorA = wallRtv(h, player, supportA, facing);
        BlockPos anchorB = wallRtv(h, player, supportA.relative(right, 3), facing);
        h.assertTrue(anchorB.equals(anchorA.relative(right, 3)), "the second RTV is not right next to the first");
        assertCellsResolveTo(h, ModBlocks.RTV_SMALL, anchorA, facing, 3, 2);
        assertCellsResolveTo(h, ModBlocks.RTV_SMALL, anchorB, facing, 3, 2);

        h.getLevel().removeBlock(h.absolutePos(ScreenFrame.of(facing).cell(anchorA, 2, 1)), false);
        h.succeedWhen(() -> {
            assertCellsGone(h, ModBlocks.RTV_SMALL, anchorA, facing, 3, 2);
            assertCellsResolveTo(h, ModBlocks.RTV_SMALL, anchorB, facing, 3, 2);
        });
    }

    @GameTest(structure = ARENA)
    public void rtvBreakingAnyCellRemovesAllAndDropsOne(GameTestHelper h) {
        Player creative = h.makeMockPlayer(GameType.CREATIVE);
        Player survival = h.makeMockPlayer(GameType.SURVIVAL);
        // Break a non-controller cell as a survival player.
        BlockPos anchorA = wallRtv(h, creative, new BlockPos(6, 2, 6), Direction.NORTH);
        BlockPos cell = ScreenFrame.of(Direction.NORTH).cell(anchorA, 2, 1);
        BlockPos cellAbs = h.absolutePos(cell);
        BlockState cellState = h.getBlockState(cell);
        cellState.getBlock().playerWillDestroy(h.getLevel(), cellAbs, cellState, survival);
        h.getLevel().removeBlock(cellAbs, false);
        // Break the controller of another one directly.
        BlockPos anchorB = wallRtv(h, creative, new BlockPos(16, 2, 16), Direction.NORTH);
        h.getLevel().destroyBlock(h.absolutePos(anchorB), true);

        h.succeedWhen(() -> {
            assertCellsGone(h, ModBlocks.RTV_SMALL, anchorA, Direction.NORTH, 3, 2);
            assertCellsGone(h, ModBlocks.RTV_SMALL, anchorB, Direction.NORTH, 3, 2);
            h.assertItemEntityCountIs(ModItems.RTV_SMALL, anchorA, 4.0, 1);
            h.assertItemEntityCountIs(ModItems.RTV_SMALL, anchorB, 4.0, 1);
        });
    }

    @GameTest(structure = ARENA)
    public void rtvOrientationToggle(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        RtvBlock rtv = (RtvBlock) ModBlocks.RTV_SMALL;
        BlockPos anchor = wallRtv(h, player, new BlockPos(6, 2, 6), Direction.NORTH);
        h.assertTrue(rtv.toggleOrientation(h.getLevel(), h.absolutePos(anchor)), "toggle failed with room");
        h.assertTrue(RtvBlock.isPortrait(h.getBlockState(anchor)), "not portrait");
        assertCells(h, ModBlocks.RTV_SMALL, anchor, Direction.NORTH, 2, 3);
        h.assertTrue(rtv.toggleOrientation(h.getLevel(), h.absolutePos(anchor)), "toggle back failed");
        assertCells(h, ModBlocks.RTV_SMALL, anchor, Direction.NORTH, 3, 2);

        // No room: a block where the portrait top row would go.
        BlockPos blocked = wallRtv(h, player, new BlockPos(16, 2, 16), Direction.NORTH);
        h.setBlock(ScreenFrame.of(Direction.NORTH).cell(blocked, 0, 2), Blocks.STONE);
        h.assertFalse(rtv.toggleOrientation(h.getLevel(), h.absolutePos(blocked)), "toggle succeeded without room");
        assertCells(h, ModBlocks.RTV_SMALL, blocked, Direction.NORTH, 3, 2);
        h.succeed();
    }

    // ---------------------------------------------------------------- panels

    @GameTest(structure = ARENA)
    public void panelsFormLargestRectangleAndUnform(GameTestHelper h) {
        BlockState panel = ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH);
        for (int x = 2; x <= 5; x++) {
            for (int y = 1; y <= 3; y++) {
                h.setBlock(new BlockPos(x, y, 10), panel);
            }
        }
        BlockPos stragglerSide = new BlockPos(6, 1, 10);
        BlockPos stragglerTop = new BlockPos(2, 4, 10);
        h.setBlock(stragglerSide, panel);
        h.setBlock(stragglerTop, panel);
        // A panel facing another way in the same plane is not part of the group.
        h.setBlock(new BlockPos(6, 2, 10), ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.UP));

        PanelRectangleFinder.Rect rect = ((PanelBlock) ModBlocks.SCREEN_PANEL).form(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 10)));
        h.assertTrue(rect != null && rect.width() == 4 && rect.height() == 3, "expected a 4x3 screen, got " + rect);
        int masters = 0;
        for (int x = 2; x <= 5; x++) {
            for (int y = 1; y <= 3; y++) {
                BlockPos pos = new BlockPos(x, y, 10);
                h.assertTrue(h.getBlockState(pos).getValue(PanelBlock.FORMED), "panel not formed at " + pos);
                PanelBlockEntity be = h.getBlockEntity(pos, PanelBlockEntity.class);
                if (be.isMaster()) {
                    masters++;
                    h.assertTrue(be.width() == 4 && be.height() == 3, "master has wrong size");
                }
            }
        }
        h.assertTrue(masters == 1, "expected one master, found " + masters);
        h.assertFalse(h.getBlockState(stragglerSide).getValue(PanelBlock.FORMED), "side straggler joined");
        h.assertFalse(h.getBlockState(stragglerTop).getValue(PanelBlock.FORMED), "top straggler joined");

        h.destroyBlock(new BlockPos(4, 2, 10));
        h.succeedWhen(() -> {
            for (int x = 2; x <= 5; x++) {
                for (int y = 1; y <= 3; y++) {
                    BlockPos pos = new BlockPos(x, y, 10);
                    BlockState state = h.getBlockState(pos);
                    if (state.is(ModBlocks.SCREEN_PANEL)) {
                        h.assertFalse(state.getValue(PanelBlock.FORMED), "still formed at " + pos);
                    }
                }
            }
        });
    }

    private static InteractionResult clickPanel(GameTestHelper h, Player player, BlockPos rel) {
        BlockPos abs = h.absolutePos(rel);
        BlockState state = h.getBlockState(rel);
        Direction facing = state.getValue(PanelBlock.FACING);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), facing, abs, false);
        ItemStack held = player.getMainHandItem();
        InteractionResult result = state.useItemOn(held, h.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        if (result instanceof InteractionResult.TryEmptyHandInteraction) {
            result = state.useWithoutItem(h.getLevel(), player, hit);
        }
        return result;
    }

    @GameTest(structure = ARENA)
    public void panelsFormOnlyWithBareHand(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockState panel = ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH);
        ScreenFrame frame = ScreenFrame.of(Direction.NORTH);
        BlockPos origin = new BlockPos(10, 2, 10);
        for (int x = 0; x < 2; x++) {
            for (int y = 0; y < 2; y++) {
                h.setBlock(frame.cell(origin, x, y), panel);
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.SCREEN_PANEL));
        clickPanel(h, player, origin);
        h.assertFalse(h.getBlockState(origin).getValue(PanelBlock.FORMED), "formed while holding an item");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        clickPanel(h, player, origin);
        h.assertTrue(h.getBlockState(origin).getValue(PanelBlock.FORMED), "not formed with a bare hand");
        h.succeed();
    }

    @GameTest(structure = ARENA)
    public void formedPanelsJoinEdgesAndGrowKeepingPlayback(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockState panel = ModBlocks.SCREEN_PANEL.defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH);
        ScreenFrame frame = ScreenFrame.of(Direction.NORTH);
        BlockPos origin = new BlockPos(12, 2, 10);
        for (int x = 0; x < 2; x++) {
            for (int y = 0; y < 2; y++) {
                h.setBlock(frame.cell(origin, x, y), panel);
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        clickPanel(h, player, origin);
        BlockState bottomLeft = h.getBlockState(origin);
        h.assertTrue(bottomLeft.getValue(PanelBlock.JOINED_RIGHT) && bottomLeft.getValue(PanelBlock.JOINED_UP)
            && !bottomLeft.getValue(PanelBlock.JOINED_LEFT) && !bottomLeft.getValue(PanelBlock.JOINED_DOWN), "wrong edges " + bottomLeft);
        BlockState topRight = h.getBlockState(frame.cell(origin, 1, 1));
        h.assertTrue(topRight.getValue(PanelBlock.JOINED_LEFT) && topRight.getValue(PanelBlock.JOINED_DOWN)
            && !topRight.getValue(PanelBlock.JOINED_RIGHT) && !topRight.getValue(PanelBlock.JOINED_UP), "wrong edges " + topRight);

        PanelBlockEntity master = h.getBlockEntity(origin, PanelBlockEntity.class);
        MediaSource source = MediaSource.online("https://example.com/video", "Video", 60_000L);
        master.setMedia(source);

        // Clicking without new panels is normal screen use: nothing changes.
        clickPanel(h, player, frame.cell(origin, 1, 0));
        h.assertTrue(master.isMaster() && master.width() == 2 && master.height() == 2, "screen changed without new panels");

        // Add a column on the left and a full row on top: the screen grows to 3x3 and keeps its media.
        BlockPos newOrigin = frame.cell(origin, -1, 0);
        for (int y = 0; y < 3; y++) {
            h.setBlock(frame.cell(newOrigin, 0, y), panel);
        }
        for (int x = 1; x < 3; x++) {
            h.setBlock(frame.cell(newOrigin, x, 2), panel);
        }
        clickPanel(h, player, frame.cell(origin, 1, 1));
        PanelBlockEntity grown = h.getBlockEntity(newOrigin, PanelBlockEntity.class);
        h.assertTrue(grown.isMaster() && grown.width() == 3 && grown.height() == 3, "screen did not grow to 3x3");
        h.assertValueEqual(Optional.ofNullable(grown.playback().source()), Optional.of(source), "media after growing");
        h.assertFalse(h.getBlockEntity(origin, PanelBlockEntity.class).isMaster(), "old master still a master");
        BlockState middle = h.getBlockState(frame.cell(newOrigin, 1, 1));
        h.assertTrue(middle.getValue(PanelBlock.JOINED_LEFT) && middle.getValue(PanelBlock.JOINED_RIGHT)
            && middle.getValue(PanelBlock.JOINED_UP) && middle.getValue(PanelBlock.JOINED_DOWN), "middle panel not joined on all sides");
        h.succeed();
    }

    // ---------------------------------------------------------------- remote and speakers

    @GameTest(structure = ARENA)
    public void speakerLinksOnlyWithinRange(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos anchor = wallRtv(h, player, new BlockPos(3, 2, 3), Direction.SOUTH);
        BlockPos near = new BlockPos(3, 1, 8);
        BlockPos far = new BlockPos(22, 1, 22);
        h.setBlock(near, ModBlocks.SPEAKER_SMALL);
        h.setBlock(far, ModBlocks.SPEAKER_SMALL);
        BlockPos screenAbs = h.absolutePos(anchor);

        ItemStack remote = new ItemStack(ModItems.RREMOTE);
        RemoteItem.interact(h.getLevel(), h.absolutePos(near), player, remote);
        h.assertTrue(Objects.requireNonNull(remote.get(ModDataComponents.REMOTE)).pendingSpeaker().isPresent(), "speaker not selected");
        RemoteItem.interact(h.getLevel(), screenAbs, player, remote);
        SpeakerBlockEntity nearBe = h.getBlockEntity(near, SpeakerBlockEntity.class);
        ScreenBlockEntity screen = h.getBlockEntity(anchor, ScreenBlockEntity.class);
        h.assertValueEqual(Optional.ofNullable(nearBe.linkedScreen()), Optional.of(screenAbs), "near speaker link");
        h.assertTrue(screen.speakers().contains(h.absolutePos(near)), "screen does not list the near speaker");

        RemoteItem.interact(h.getLevel(), h.absolutePos(far), player, remote);
        RemoteItem.interact(h.getLevel(), screenAbs, player, remote);
        h.assertTrue(h.getBlockEntity(far, SpeakerBlockEntity.class).linkedScreen() == null, "far speaker was linked");
        h.assertFalse(screen.speakers().contains(h.absolutePos(far)), "screen lists the far speaker");

        // Breaking the speaker unlinks it.
        h.destroyBlock(near);
        h.succeedWhen(() -> h.assertTrue(screen.speakers().isEmpty(), "broken speaker still linked"));
    }

    @GameTest(structure = ARENA)
    public void rtvCellsShowTheirOwnPartOfTheModel(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos anchor = wallRtv(h, player, new BlockPos(10, 2, 6), Direction.NORTH);
        assertRtvParts(h, anchor, false);
        RtvBlock rtv = (RtvBlock) ModBlocks.RTV_SMALL;
        h.assertTrue(rtv.toggleOrientation(h.getLevel(), h.absolutePos(anchor)), "could not turn the RTV");
        assertRtvParts(h, anchor, true);
        h.succeed();
    }

    private static void assertRtvParts(GameTestHelper h, BlockPos anchor, boolean portrait) {
        RtvBlock.Size size = RtvBlock.Size.SMALL;
        int width = portrait ? size.shortSide : size.longSide;
        int height = portrait ? size.longSide : size.shortSide;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                BlockState state = h.getBlockState(ScreenFrame.of(Direction.NORTH).cell(anchor, x, y));
                h.assertValueEqual(state.getValue(size.offsetLong), portrait ? y : x, "long side offset of cell " + x + "," + y);
                h.assertValueEqual(state.getValue(size.offsetShort), portrait ? x : y, "short side offset of cell " + x + "," + y);
            }
        }
    }

    @GameTest(structure = ARENA)
    public void largeSpeakerTiersPickTheirOwnVariant(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        player.setYRot(Direction.NORTH.toYRot());
        BlockPos floor = new BlockPos(6, 0, 6);
        place(h, player, ModItems.SPEAKER_LARGE, floor, Direction.UP);
        BlockPos anchor = floor.above();
        assertCells(h, ModBlocks.SPEAKER_LARGE, anchor, Direction.SOUTH, 2, 3);
        ScreenFrame frame = ScreenFrame.of(Direction.SOUTH);
        for (int y = 0; y < 3; y++) {
            int tierVariant = SpeakerBlock.variantAt(h.absolutePos(frame.cell(anchor, 0, y)));
            for (int x = 0; x < 2; x++) {
                BlockState state = h.getBlockState(frame.cell(anchor, x, y));
                h.assertValueEqual(state.getValue(SpeakerBlock.VARIANT), tierVariant, "variant of cell " + x + "," + y);
            }
        }

        // Medium art spans both cells, so it must keep one variant.
        BlockPos mediumFloor = new BlockPos(10, 0, 6);
        place(h, player, ModItems.SPEAKER_MEDIUM, mediumFloor, Direction.UP);
        int lower = h.getBlockState(mediumFloor.above()).getValue(SpeakerBlock.VARIANT);
        h.assertValueEqual(h.getBlockState(mediumFloor.above(2)).getValue(SpeakerBlock.VARIANT), lower, "medium upper variant");

        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            seen.add(SpeakerBlock.variantAt(new BlockPos(i, 64, i * 7)));
        }
        h.assertValueEqual(seen.size(), SpeakerBlock.VARIANTS, "variants used across positions");
        h.succeed();
    }

    @GameTest(structure = ARENA)
    public void smallSpeakerIsShavedAcrossItsFront(GameTestHelper h) {
        BlockPos northPos = new BlockPos(4, 1, 4);
        BlockPos eastPos = new BlockPos(8, 1, 4);
        h.setBlock(northPos, ModBlocks.SPEAKER_SMALL.defaultBlockState().setValue(MultiCellBlock.FACING, Direction.NORTH));
        h.setBlock(eastPos, ModBlocks.SPEAKER_SMALL.defaultBlockState().setValue(MultiCellBlock.FACING, Direction.EAST));
        AABB north = h.getBlockState(northPos).getShape(h.getLevel(), h.absolutePos(northPos)).bounds();
        AABB east = h.getBlockState(eastPos).getShape(h.getLevel(), h.absolutePos(eastPos)).bounds();
        h.assertValueEqual(north.getXsize(), 12.0 / 16.0, "north-facing width");
        h.assertValueEqual(north.getZsize(), 1.0, "north-facing depth");
        h.assertValueEqual(east.getZsize(), 12.0 / 16.0, "east-facing width");
        h.assertValueEqual(east.getXsize(), 1.0, "east-facing depth");
        h.succeed();
    }

    // ---------------------------------------------------------------- projector

    @GameTest(structure = ARENA)
    public void projectorNeedsWallBetween2And15Blocks(GameTestHelper h) {
        int[] distances = {1, 2, 15, 16};
        for (int i = 0; i < distances.length; i++) {
            int z = 3 + i * 4;
            BlockPos projector = new BlockPos(1, 2, z);
            h.setBlock(projector, ModBlocks.PROJECTOR.defaultBlockState().setValue(ProjectorBlock.FACING, Direction.EAST));
            h.setBlock(new BlockPos(1 + distances[i], 2, z), Blocks.STONE);
        }
        BlockPos lonely = new BlockPos(1, 5, 20);
        h.setBlock(lonely, Blocks.AIR);

        for (int i = 0; i < distances.length; i++) {
            BlockPos abs = h.absolutePos(new BlockPos(1, 2, 3 + i * 4));
            ProjectorGeometry.Projection p = ProjectorGeometry.compute(h.getLevel(), abs, Direction.EAST);
            int d = distances[i];
            if (d < 2 || d > 15) {
                h.assertTrue(p == null, "wall at " + d + " should give no image, got " + p);
            } else {
                Objects.requireNonNull(p, "wall at " + d + " should give an image");
                h.assertTrue(Math.abs(p.distance() - d) < 1e-6, "distance " + p.distance() + " for wall at " + d);
                h.assertTrue(Math.abs(p.rect().width() - 0.6 * d) < 1e-6, "width " + p.rect().width() + " for wall at " + d);
            }
        }
        h.assertTrue(ProjectorGeometry.compute(h.getLevel(), h.absolutePos(lonely), Direction.EAST) == null, "image without a wall");
        h.succeed();
    }

    // ---------------------------------------------------------------- playback control

    @GameTest(structure = ARENA)
    @SuppressWarnings("removal")
    public void screenControlPlayPauseSeek(GameTestHelper h) {
        Player placer = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos anchor = wallRtv(h, placer, new BlockPos(6, 2, 6), Direction.NORTH);
        BlockPos abs = h.absolutePos(anchor);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        try {
            Vec3 stand = Vec3.atCenterOf(abs.north(3));
            player.setPos(stand.x, stand.y, stand.z);
            ScreenBlockEntity screen = h.getBlockEntity(anchor, ScreenBlockEntity.class);

            MediaSource source = MediaSource.online("https://example.com/video", "Test", 60_000);
            h.assertValueEqual(ScreenControl.setMedia(player, abs, source), ScreenControl.Result.OK, "set media");
            h.assertValueEqual(screen.playback().status(), PlaybackState.Status.WAITING, "status after set media");

            h.assertValueEqual(ScreenControl.apply(player, abs, RfilmPayloads.Action.PAUSE, 0), ScreenControl.Result.OK, "pause");
            h.assertValueEqual(screen.playback().status(), PlaybackState.Status.PAUSED, "status after pause");

            h.assertValueEqual(ScreenControl.apply(player, abs, RfilmPayloads.Action.SEEK, 30_000), ScreenControl.Result.OK, "seek");
            h.assertValueEqual(screen.playback().anchorOffsetMs(), 30_000L, "offset after seek");
            h.assertValueEqual(screen.playback().status(), PlaybackState.Status.PAUSED, "seek keeps paused");

            h.assertValueEqual(ScreenControl.apply(player, abs, RfilmPayloads.Action.PLAY, 0), ScreenControl.Result.OK, "play");
            h.assertValueEqual(screen.playback().status(), PlaybackState.Status.WAITING, "status after play");
            h.assertValueEqual(screen.playback().anchorOffsetMs(), 30_000L, "play resumes from seek point");

            h.assertValueEqual(ScreenControl.setMedia(player, abs, MediaSource.online("ftp://bad", "x", 0)), ScreenControl.Result.INVALID, "invalid media");

            // Out of reach and without a remote: refused.
            Vec3 away = Vec3.atCenterOf(abs.north(40));
            player.setPos(away.x, away.y, away.z);
            h.assertValueEqual(ScreenControl.apply(player, abs, RfilmPayloads.Action.PAUSE, 0), ScreenControl.Result.NO_ACCESS, "control from far away");
        } finally {
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    @GameTest(structure = ARENA)
    @SuppressWarnings("removal")
    public void onlineMediaWaitsForNearbyPlayers(GameTestHelper h) {
        Player placer = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos anchor = wallRtv(h, placer, new BlockPos(6, 2, 6), Direction.NORTH);
        BlockPos abs = h.absolutePos(anchor);
        ScreenBlockEntity screen = h.getBlockEntity(anchor, ScreenBlockEntity.class);
        ServerPlayer near = h.makeMockServerPlayerInLevel();
        ServerPlayer far = h.makeMockServerPlayerInLevel();
        Vec3 stand = Vec3.atCenterOf(abs.north(3));
        near.setPos(stand.x, stand.y, stand.z);
        Vec3 away = Vec3.atCenterOf(abs.north(100));
        far.setPos(away.x, away.y, away.z);
        // Mock players are sent no chunks.
        ChunkTrackingView view = ChunkTrackingView.of(ChunkPos.containing(abs), 1);
        near.setChunkTrackingView(view);
        far.setChunkTrackingView(view);

        screen.setMedia(MediaSource.online("https://example.com/video", "Video", 60_000L));
        long waitStart = screen.playback().anchorWallMs();
        h.startSequence()
            .thenExecuteAfter(5, () -> {
                h.assertValueEqual(screen.playback().status(), PlaybackState.Status.WAITING, "status while the near player loads");
                ScreenControl.readyToPlay(near, abs, waitStart - 1);
                ScreenControl.readyToPlay(far, abs, waitStart);
            })
            .thenExecuteAfter(2, () -> {
                h.assertValueEqual(screen.playback().status(), PlaybackState.Status.WAITING, "status after a stale report");
                ScreenControl.readyToPlay(near, abs, waitStart);
            })
            .thenExecuteAfter(1, () -> {
                h.assertValueEqual(screen.playback().status(), PlaybackState.Status.PLAYING, "status once the near player is ready");
                h.assertValueEqual(screen.playback().anchorOffsetMs(), 0L, "plays from the start");
            })
            .thenExecute(() -> {
                h.getLevel().getServer().getPlayerList().remove(near);
                h.getLevel().getServer().getPlayerList().remove(far);
            })
            .thenSucceed();
    }

    // ---------------------------------------------------------------- technicolor torch

    private static void useOn(Player player, ItemStack stack, BlockPos absSupport, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 hitPoint = Vec3.atCenterOf(absSupport).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(hitPoint, face, absSupport, false)));
    }

    private static ItemStack coloredTorch(int rgb) {
        ItemStack stack = new ItemStack(ModItems.TECHNICOLOR_TORCH);
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
        return stack;
    }

    @GameTest(structure = ARENA)
    public void technicolorTorchWorksLikeARedstoneTorch(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos support = new BlockPos(4, 2, 4);
        BlockPos torch = support.above();
        BlockPos lamp = torch.east();
        h.setBlock(support, Blocks.STONE);
        h.setBlock(lamp, Blocks.REDSTONE_LAMP);
        place(h, player, ModItems.TECHNICOLOR_TORCH, support, Direction.UP);
        h.assertBlockPresent(ModBlocks.TECHNICOLOR_TORCH, torch);

        BlockPos wallSupport = new BlockPos(10, 2, 10);
        h.setBlock(wallSupport, Blocks.STONE);
        place(h, player, ModItems.TECHNICOLOR_TORCH, wallSupport, Direction.EAST);
        h.assertBlockPresent(ModBlocks.TECHNICOLOR_WALL_TORCH, wallSupport.east());
        h.assertValueEqual(h.getBlockState(wallSupport.east()).getValue(RedstoneWallTorchBlock.FACING), Direction.EAST, "wall torch facing");

        h.runAfterDelay(4, () -> {
            h.assertTrue(h.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "the lit torch powers the lamp");
            h.assertValueEqual(h.getBlockState(torch).getLightEmission(), TechnicolorTorchBlock.LIGHT_LEVEL, "lit torch light");
            h.setBlock(support, Blocks.REDSTONE_BLOCK);
            h.succeedWhen(() -> {
                h.assertFalse(h.getBlockState(torch).getValue(RedstoneTorchBlock.LIT), "a powering support turns the torch off");
                h.assertFalse(h.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "the unlit torch stops powering the lamp");
                h.assertValueEqual(h.getBlockState(torch).getLightEmission(), 0, "unlit torch light");
            });
        });
    }

    @GameTest(structure = ARENA)
    public void technicolorTorchColorTravelsWithTheItem(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        int color = 0x3366FF;
        BlockPos support = new BlockPos(4, 2, 4);
        h.setBlock(support, Blocks.STONE);
        useOn(player, coloredTorch(color), h.absolutePos(support), Direction.UP);
        BlockPos torch = h.absolutePos(support.above());
        TechnicolorTorchBlockEntity be = h.getBlockEntity(support.above(), TechnicolorTorchBlockEntity.class);
        h.assertValueEqual(be.color(), color, "placed torch color");
        assertDropsColor(h, torch, color);

        BlockPos wallSupport = new BlockPos(10, 2, 10);
        h.setBlock(wallSupport, Blocks.STONE);
        useOn(player, coloredTorch(color), h.absolutePos(wallSupport), Direction.NORTH);
        BlockPos wallTorch = h.absolutePos(wallSupport.north());
        h.assertValueEqual(h.getBlockEntity(wallSupport.north(), TechnicolorTorchBlockEntity.class).color(), color, "placed wall torch color");
        assertDropsColor(h, wallTorch, color);

        BlockPos plainSupport = new BlockPos(4, 2, 10);
        h.setBlock(plainSupport, Blocks.STONE);
        place(h, player, ModItems.TECHNICOLOR_TORCH, plainSupport, Direction.UP);
        h.assertValueEqual(h.getBlockEntity(plainSupport.above(), TechnicolorTorchBlockEntity.class).color(), TechnicolorTorchBlockEntity.DEFAULT_COLOR,
            "uncolored torch");
        List<ItemStack> plainDrops = drops(h, h.absolutePos(plainSupport.above()));
        h.assertTrue(plainDrops.size() == 1 && ItemStack.isSameItemSameComponents(plainDrops.getFirst(), new ItemStack(ModItems.TECHNICOLOR_TORCH)),
            "an uncolored torch drops a plain item that stacks with crafted ones: " + plainDrops);
        h.succeed();
    }

    private static List<ItemStack> drops(GameTestHelper h, BlockPos absPos) {
        return Block.getDrops(h.getLevel().getBlockState(absPos), h.getLevel(), absPos, h.getLevel().getBlockEntity(absPos), null, ItemStack.EMPTY);
    }

    private static void assertDropsColor(GameTestHelper h, BlockPos absPos, int color) {
        List<ItemStack> drops = drops(h, absPos);
        h.assertValueEqual(drops.size(), 1, "drop count at " + absPos);
        ItemStack drop = drops.getFirst();
        h.assertTrue(drop.is(ModItems.TECHNICOLOR_TORCH), "dropped " + drop);
        DyedItemColor dyed = drop.get(DataComponents.DYED_COLOR);
        h.assertTrue(dyed != null && dyed.rgb() == color, "dropped color " + dyed);
    }

    @GameTest(structure = ARENA)
    @SuppressWarnings("removal")
    public void technicolorTorchColorNeedsReach(GameTestHelper h) {
        BlockPos support = new BlockPos(6, 2, 6);
        h.setBlock(support, Blocks.STONE);
        h.setBlock(support.above(), ModBlocks.TECHNICOLOR_TORCH);
        BlockPos torch = h.absolutePos(support.above());
        TechnicolorTorchBlockEntity be = h.getBlockEntity(support.above(), TechnicolorTorchBlockEntity.class);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        try {
            Vec3 near = Vec3.atCenterOf(torch.north(2));
            player.setPos(near.x, near.y, near.z);
            h.assertTrue(TechnicolorTorchBlockEntity.setColorAsPlayer(player, torch, 0xFF8000), "recolor from nearby");
            h.assertValueEqual(be.color(), 0xFF8000, "color after recoloring");
            h.assertTrue(TechnicolorTorchBlockEntity.setColorAsPlayer(player, torch, 0x7F123456), "recolor with stray alpha bits");
            h.assertValueEqual(be.color(), 0x123456, "alpha is dropped");

            Vec3 away = Vec3.atCenterOf(torch.north(20));
            player.setPos(away.x, away.y, away.z);
            h.assertFalse(TechnicolorTorchBlockEntity.setColorAsPlayer(player, torch, 0x00FF00), "recolor from far away");
            h.assertValueEqual(be.color(), 0x123456, "color after a refused recolor");
            h.assertFalse(TechnicolorTorchBlockEntity.setColorAsPlayer(player, h.absolutePos(support), 0x00FF00), "recolor something that is not a torch");
        } finally {
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }
}
