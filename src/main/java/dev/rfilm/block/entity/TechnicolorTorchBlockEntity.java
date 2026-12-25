package dev.rfilm.block.entity;

import dev.rfilm.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.CommonColors;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The color travels on the item as [DataComponents#DYED_COLOR], so a broken torch keeps it when placed again.
public class TechnicolorTorchBlockEntity extends BlockEntity {
    public static final int DEFAULT_COLOR = CommonColors.WHITE & 0xFFFFFF;
    private static final String COLOR_KEY = "color";

    private int color = DEFAULT_COLOR;

    public TechnicolorTorchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TECHNICOLOR_TORCH, pos, state);
    }

    /// RGB, without alpha.
    public int color() {
        return color;
    }

    public void setColor(int rgb) {
        color = rgb & 0xFFFFFF;
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /// Returns whether the color was applied: only a player who could still click the torch may recolor it.
    public static boolean setColorAsPlayer(ServerPlayer player, BlockPos pos, int rgb) {
        if (!player.mayBuild() || !player.isWithinBlockInteractionRange(pos, 1.0) || !player.level().isLoaded(pos)
            || !(player.level().getBlockEntity(pos) instanceof TechnicolorTorchBlockEntity torch)) {
            return false;
        }
        torch.setColor(rgb);
        return true;
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        color = input.getIntOr(COLOR_KEY, DEFAULT_COLOR) & 0xFFFFFF;
        // The flame is tinted when the chunk is meshed, so a new color needs the block re-meshed.
        if (level != null && level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt(COLOR_KEY, color);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        DyedItemColor dyed = components.get(DataComponents.DYED_COLOR);
        color = dyed == null ? DEFAULT_COLOR : dyed.rgb() & 0xFFFFFF;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        // Left off for the default, so a broken white torch still stacks with freshly crafted ones.
        if (color != DEFAULT_COLOR) {
            components.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
        }
    }

    @Override
    public void removeComponentsFromTag(ValueOutput output) {
        output.discard(COLOR_KEY);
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
