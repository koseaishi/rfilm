package dev.rfilm.block.entity;

import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public class SpeakerBlockEntity extends BlockEntity {
    private @Nullable BlockPos linkedScreen;

    public SpeakerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPEAKER, pos, state);
    }

    public @Nullable BlockPos linkedScreen() {
        return linkedScreen;
    }

    public void setLinkedScreen(@Nullable BlockPos screen) {
        this.linkedScreen = screen == null ? null : screen.immutable();
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public double range() {
        return getBlockState().getBlock() instanceof SpeakerBlock speaker ? speaker.size().range : 0.0;
    }

    /// Centre of the whole speaker structure, where its sound is emitted from.
    public Vec3 center() {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SpeakerBlock speaker)) {
            return Vec3.atCenterOf(worldPosition);
        }
        var frame = speaker.frame(state);
        Vec3 right = Vec3.atLowerCornerOf(frame.right().getUnitVec3i());
        Vec3 up = Vec3.atLowerCornerOf(frame.up().getUnitVec3i());
        return Vec3.atCenterOf(worldPosition)
            .add(right.scale((speaker.width(state) - 1) / 2.0))
            .add(up.scale((speaker.height(state) - 1) / 2.0));
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide() && linkedScreen != null
            && level.getBlockEntity(linkedScreen) instanceof ScreenBlockEntity screen) {
            screen.removeSpeaker(worldPosition);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        linkedScreen = input.read("linked_screen", BlockPos.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        Optional.ofNullable(linkedScreen).ifPresent(p -> output.store("linked_screen", BlockPos.CODEC, p));
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }
}
