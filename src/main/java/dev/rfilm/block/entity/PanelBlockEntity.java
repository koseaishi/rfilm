package dev.rfilm.block.entity;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Block entity of a screen panel. In a formed screen the bottom-left panel is the master (it owns the playback state
/// and the size); every other panel stores the offset to its master.
public class PanelBlockEntity extends ScreenBlockEntity {
    private int width;
    private int height;
    private @Nullable BlockPos masterOffset;

    public PanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PANEL, pos, state);
    }

    public boolean isFormed() {
        BlockState state = getBlockState();
        return state.hasProperty(PanelBlock.FORMED) && state.getValue(PanelBlock.FORMED);
    }

    public boolean isMaster() {
        return isFormed() && masterOffset == null && width > 0 && height > 0;
    }

    @Override
    public boolean isActiveScreen() {
        return isMaster();
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public BlockPos masterPos() {
        return masterOffset == null ? worldPosition : worldPosition.offset(masterOffset);
    }

    public Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(PanelBlock.FACING) ? state.getValue(PanelBlock.FACING) : Direction.NORTH;
    }

    @Override
    public @Nullable ScreenRect screenRect() {
        if (!isMaster()) {
            return null;
        }
        return ScreenRect.ofCells(worldPosition, ScreenFrame.of(facing()), width, height, RfilmConstants.PANEL_DEPTH);
    }

    public void makeMaster(int width, int height) {
        this.width = width;
        this.height = height;
        this.masterOffset = null;
        setPlayback(PlaybackState.EMPTY);
    }

    public void makeSlave(BlockPos offsetToMaster) {
        this.width = 0;
        this.height = 0;
        this.masterOffset = offsetToMaster.immutable();
        sync();
    }

    public void makeUnformed() {
        this.width = 0;
        this.height = 0;
        this.masterOffset = null;
        clearSpeakers();
        setPlayback(PlaybackState.EMPTY);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level == null || level.isClientSide() || !isFormed()) {
            return;
        }
        BlockPos master = masterPos();
        if (level.getBlockEntity(master) instanceof PanelBlockEntity m && m.isMaster()) {
            PanelBlock.unform(level, master, m.width, m.height, m.facing(), worldPosition);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        width = input.getIntOr("width", 0);
        height = input.getIntOr("height", 0);
        masterOffset = input.read("master_offset", BlockPos.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("width", width);
        output.putInt("height", height);
        if (masterOffset != null) {
            output.store("master_offset", BlockPos.CODEC, masterOffset);
        }
    }
}
