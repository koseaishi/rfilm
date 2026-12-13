package dev.rfilm.block;

import dev.rfilm.RfilmConstants;
import dev.rfilm.RfilmHooks;
import dev.rfilm.block.entity.PanelBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.item.RemoteItem;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.PanelRectangleFinder;
import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/// A 1x1 screen panel. Right clicking panels with an empty hand combines the connected, coplanar panels around the
/// clicked one into the largest exact rectangle containing it; panels that do not fit are ignored. Right clicking a
/// formed screen after more panels were added grows it to the new, larger rectangle (keeping what it plays).
///
/// The `joined_*` properties tell the model which edges continue into another panel of the same screen
/// (relative to the screen's own right/up directions), so formed screens show one seamless bezel around the outside.
public class PanelBlock extends BaseEntityBlock implements LitScreen {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    public static final BooleanProperty JOINED_UP = BooleanProperty.create("joined_up");
    public static final BooleanProperty JOINED_DOWN = BooleanProperty.create("joined_down");
    public static final BooleanProperty JOINED_LEFT = BooleanProperty.create("joined_left");
    public static final BooleanProperty JOINED_RIGHT = BooleanProperty.create("joined_right");

    public PanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false)
            .setValue(JOINED_UP, false).setValue(JOINED_DOWN, false).setValue(JOINED_LEFT, false).setValue(JOINED_RIGHT, false).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FORMED, JOINED_UP, JOINED_DOWN, JOINED_LEFT, JOINED_RIGHT, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    private static BlockState unformedState(BlockState state) {
        return state.setValue(FORMED, false).setValue(JOINED_UP, false).setValue(JOINED_DOWN, false)
            .setValue(JOINED_LEFT, false).setValue(JOINED_RIGHT, false).setValue(LIT, false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        boolean bareHand = player.getMainHandItem().isEmpty();
        if (!state.getValue(FORMED)) {
            if (!bareHand) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide()) {
                PanelRectangleFinder.Rect rect = form(level, pos);
                if (rect != null) {
                    player.sendOverlayMessage(Component.translatable("message.rfilm.panel.formed", rect.width(), rect.height()));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof PanelBlockEntity panel)) {
            return InteractionResult.PASS;
        }
        // Both sides work out whether the screen can grow, so the client knows not to treat the click as screen input.
        if (bareHand && planGrowth(level, pos, panel.masterPos()) != null) {
            if (!level.isClientSide()) {
                PanelRectangleFinder.Rect rect = grow(level, pos);
                if (rect != null) {
                    player.sendOverlayMessage(Component.translatable("message.rfilm.panel.formed", rect.width(), rect.height()));
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide()) {
            RfilmHooks.client().useScreen(panel.masterPos(), hit, player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof RemoteItem) {
            return InteractionResult.PASS;
        }
        // Holding something, an unformed panel behaves like any block (e.g. lets the player place more panels).
        if (!stack.isEmpty() && !state.getValue(FORMED)) {
            return InteractionResult.PASS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    /// Where a screen would be formed: the rectangle in frame coordinates relative to `clicked`.
    private record Plan(ScreenFrame frame, BlockPos clicked, PanelRectangleFinder.Rect rect) {
        BlockPos master() {
            return frame.cell(clicked, rect.x(), rect.y());
        }
    }

    /// Finds the largest rectangle around `clicked` made of unformed panels and, if `ownMaster` is given,
    /// panels of the screen with that master.
    private @Nullable Plan plan(Level level, BlockPos clicked, @Nullable BlockPos ownMaster) {
        BlockState clickedState = level.getBlockState(clicked);
        if (!clickedState.is(this)) {
            return null;
        }
        Direction facing = clickedState.getValue(FACING);
        ScreenFrame frame = ScreenFrame.of(facing);
        int limit = RfilmConstants.PANEL_MAX_SIZE - 1;

        Set<Long> filled = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(clicked);
        Set<BlockPos> visited = new HashSet<>();
        visited.add(clicked);
        int minX = 0;
        int minY = 0;
        int maxX = 0;
        int maxY = 0;
        while (!queue.isEmpty()) {
            BlockPos cell = queue.poll();
            int[] c = frame.coordsOf(clicked, cell);
            filled.add(pack(c[0], c[1]));
            minX = Math.min(minX, c[0]);
            minY = Math.min(minY, c[1]);
            maxX = Math.max(maxX, c[0]);
            maxY = Math.max(maxY, c[1]);
            for (Direction d : new Direction[]{frame.right(), frame.right().getOpposite(), frame.up(), frame.up().getOpposite()}) {
                BlockPos next = cell.relative(d);
                if (visited.contains(next)) {
                    continue;
                }
                int[] n = frame.coordsOf(clicked, next);
                if (Math.abs(n[0]) > limit || Math.abs(n[1]) > limit) {
                    continue;
                }
                if (isFormable(level, next, facing, ownMaster)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }

        PanelRectangleFinder.Rect rect = PanelRectangleFinder.find((x, y) -> filled.contains(pack(x, y)), minX, minY, maxX, maxY, 0, 0);
        return rect == null ? null : new Plan(frame, clicked, clampToMaxSize(rect));
    }

    private boolean isFormable(Level level, BlockPos pos, Direction facing, @Nullable BlockPos ownMaster) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(this) || state.getValue(FACING) != facing) {
            return false;
        }
        if (!state.getValue(FORMED)) {
            return true;
        }
        return ownMaster != null && level.getBlockEntity(pos) instanceof PanelBlockEntity panel && panel.masterPos().equals(ownMaster);
    }

    /// The plan to grow the formed screen with master `master` from its panel `clicked`, or null if no
    /// strictly larger rectangle containing the whole current screen is available.
    private @Nullable Plan planGrowth(Level level, BlockPos clicked, BlockPos master) {
        if (!(level.getBlockEntity(master) instanceof PanelBlockEntity m) || !m.isMaster()) {
            return null;
        }
        Plan plan = plan(level, clicked, master);
        if (plan == null) {
            return null;
        }
        PanelRectangleFinder.Rect r = plan.rect();
        if (r.width() * r.height() <= m.width() * m.height()) {
            return null;
        }
        int[] c = plan.frame().coordsOf(clicked, master);
        boolean containsOld = c[0] >= r.x() && c[1] >= r.y()
            && c[0] + m.width() <= r.x() + r.width() && c[1] + m.height() <= r.y() + r.height();
        return containsOld ? plan : null;
    }

    /// Combines the panels around `clicked` into one screen.
    ///
    /// @return the rectangle in screen-frame coordinates relative to the clicked panel, or null if nothing was formed
    public PanelRectangleFinder.@Nullable Rect form(Level level, BlockPos clicked) {
        BlockState clickedState = level.getBlockState(clicked);
        if (!clickedState.is(this) || clickedState.getValue(FORMED)) {
            return null;
        }
        Plan plan = plan(level, clicked, null);
        if (plan == null) {
            return null;
        }
        apply(level, plan, PlaybackState.EMPTY, List.of());
        return plan.rect();
    }

    /// Grows the formed screen containing `clicked` to the largest rectangle that also includes newly added
    /// panels. What it plays and its linked speakers carry over.
    ///
    /// @return the new rectangle, or null if the screen cannot grow
    public PanelRectangleFinder.@Nullable Rect grow(Level level, BlockPos clicked) {
        if (!(level.getBlockEntity(clicked) instanceof PanelBlockEntity panel) || !panel.isFormed()) {
            return null;
        }
        BlockPos oldMaster = panel.masterPos();
        Plan plan = planGrowth(level, clicked, oldMaster);
        if (plan == null || !(level.getBlockEntity(oldMaster) instanceof PanelBlockEntity m)) {
            return null;
        }
        PlaybackState playback = m.playback();
        List<BlockPos> speakers = m.speakers();
        unform(level, oldMaster, m.width(), m.height(), m.facing(), null);
        apply(level, plan, playback, speakers);
        BlockPos newMaster = plan.master();
        if (!newMaster.equals(oldMaster)) {
            for (BlockPos speakerPos : speakers) {
                if (level.getBlockEntity(speakerPos) instanceof SpeakerBlockEntity speaker && Objects.equals(oldMaster, speaker.linkedScreen())) {
                    speaker.setLinkedScreen(newMaster);
                }
            }
        }
        return plan.rect();
    }

    private void apply(Level level, Plan plan, PlaybackState playback, List<BlockPos> speakers) {
        PanelRectangleFinder.Rect rect = plan.rect();
        BlockPos master = plan.master();
        ScreenFrame frame = plan.frame();
        for (int x = 0; x < rect.width(); x++) {
            for (int y = 0; y < rect.height(); y++) {
                BlockPos cell = frame.cell(master, x, y);
                BlockState state = level.getBlockState(cell).setValue(FORMED, true)
                    .setValue(JOINED_LEFT, x > 0).setValue(JOINED_RIGHT, x < rect.width() - 1)
                    .setValue(JOINED_DOWN, y > 0).setValue(JOINED_UP, y < rect.height() - 1);
                level.setBlock(cell, state, Block.UPDATE_ALL);
                if (level.getBlockEntity(cell) instanceof PanelBlockEntity panel) {
                    if (x == 0 && y == 0) {
                        panel.makeMaster(rect.width(), rect.height());
                        if (playback != PlaybackState.EMPTY) {
                            panel.setPlayback(playback);
                        }
                        speakers.forEach(panel::addSpeaker);
                    } else {
                        panel.makeSlave(master.subtract(cell));
                    }
                }
            }
        }
        if (level.getBlockEntity(master) instanceof PanelBlockEntity panel) {
            panel.updateLight();
        }
    }

    private static PanelRectangleFinder.Rect clampToMaxSize(PanelRectangleFinder.Rect r) {
        int max = RfilmConstants.PANEL_MAX_SIZE;
        int x = r.x();
        int y = r.y();
        int w = r.width();
        int h = r.height();
        if (w > max) {
            x = Math.max(x, Math.min(0, x + w - max));
            w = max;
        }
        if (h > max) {
            y = Math.max(y, Math.min(0, y + h - max));
            h = max;
        }
        return new PanelRectangleFinder.Rect(x, y, w, h);
    }

    /// Splits a formed screen back into individual panels.
    public static void unform(Level level, BlockPos master, int width, int height, Direction facing, @Nullable BlockPos except) {
        ScreenFrame frame = ScreenFrame.of(facing);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                BlockPos cell = frame.cell(master, x, y);
                if (Objects.equals(cell, except)) {
                    continue;
                }
                BlockState state = level.getBlockState(cell);
                if (state.getBlock() instanceof PanelBlock && state.getValue(FORMED)) {
                    if (level.getBlockEntity(cell) instanceof PanelBlockEntity panel) {
                        panel.makeUnformed();
                    }
                    level.setBlock(cell, unformedState(state), Block.UPDATE_ALL);
                }
            }
        }
    }

    private static long pack(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return MultiCellBlock.slabShape(state.getValue(FACING), 2);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state) {
        return MultiCellBlock.slabShape(state.getValue(FACING), 1);
    }

    @Override
    public List<BlockPos> screenCells(Level level, BlockPos controller, BlockState controllerState) {
        if (!(level.getBlockEntity(controller) instanceof PanelBlockEntity master) || !master.isMaster()) {
            return List.of(controller);
        }
        ScreenFrame frame = ScreenFrame.of(controllerState.getValue(FACING));
        List<BlockPos> cells = new java.util.ArrayList<>();
        for (int x = 0; x < master.width(); x++) {
            for (int y = 0; y < master.height(); y++) {
                cells.add(frame.cell(controller, x, y));
            }
        }
        return cells;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PanelBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || !state.getValue(FORMED)) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.PANEL, ScreenBlockEntity::serverTick);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }
}
