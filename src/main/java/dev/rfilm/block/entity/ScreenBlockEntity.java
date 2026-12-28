package dev.rfilm.block.entity;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.LitScreen;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.util.ServerClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/// The server owns the [PlaybackState]. It reaches clients through the normal block entity update packet,
/// which is sent when the chunk is first sent and whenever the state changes - never periodically.
public abstract class ScreenBlockEntity extends BlockEntity {
    private static final long PREDICTION_TIMEOUT_NANOS = 2_000_000_000L;

    private PlaybackState playback = PlaybackState.EMPTY;
    private @Nullable PlaybackState predicted;
    private long predictedAtNanos;
    private final List<BlockPos> speakers = new ArrayList<>();
    /// Server side: the players a [PlaybackState.Status#WAITING] state still waits for. Not saved: a wait that outlives
    /// the server has nobody left to wait for.
    private final Set<UUID> awaitedPlayers = new HashSet<>();
    private @Nullable ClientData clientData;

    /// Lets the client attach decoders and other per-screen state that must be released together with the block
    /// entity, without the common code knowing about client classes. Always null on the logical server.
    public interface ClientData extends AutoCloseable {
        @Override
        void close();
    }

    protected ScreenBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public @Nullable ClientData clientData() {
        return clientData;
    }

    public void setClientData(ClientData data) {
        discardClientData();
        clientData = data;
    }

    public void discardClientData() {
        if (clientData != null) {
            clientData.close();
            clientData = null;
        }
    }

    /// Vanilla calls this when the block is removed or replaced and when its chunk is unloaded or resent, but not
    /// when the client leaves the level (disconnect or dimension change): the client cleans those up itself.
    @Override
    public void setRemoved() {
        super.setRemoved();
        discardClientData();
    }

    public abstract @Nullable ScreenRect screenRect();

    public boolean isActiveScreen() {
        return true;
    }

    public PlaybackState playback() {
        if (predicted != null) {
            if (System.nanoTime() - predictedAtNanos < PREDICTION_TIMEOUT_NANOS) {
                return predicted;
            }
            predicted = null;
        }
        return playback;
    }

    /// Client side: shows the expected result of a request sent to the server right away. The next state the server
    /// sends replaces it; if none arrives (the request was refused or changed nothing) it expires after a moment.
    public void predictPlayback(PlaybackState state) {
        predicted = state;
        predictedAtNanos = System.nanoTime();
    }

    public List<BlockPos> speakers() {
        return List.copyOf(speakers);
    }

    public void setPlayback(PlaybackState state) {
        PlaybackState previous = this.playback;
        this.playback = state;
        if (state.status() != PlaybackState.Status.WAITING) {
            awaitedPlayers.clear();
        } else if (previous.status() != PlaybackState.Status.WAITING || previous.anchorWallMs() != state.anchorWallMs()) {
            startWaiting();
        }
        sync();
        updateLight();
    }

    private void startWaiting() {
        awaitedPlayers.clear();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        ChunkPos chunk = ChunkPos.containing(worldPosition);
        for (ServerPlayer player : serverLevel.players()) {
            if (player.getChunkTrackingView().contains(chunk) && mightPlay(serverLevel, player.getEyePosition())) {
                awaitedPlayers.add(player.getUUID());
            }
        }
    }

    /// Generous on purpose: clients that turn out not to play the media report so straight away.
    private boolean mightPlay(Level level, Vec3 eye) {
        ScreenRect rect = screenRect();
        double distance = rect != null ? rect.distanceTo(eye) : Vec3.atCenterOf(worldPosition).distanceTo(eye);
        if (distance <= RfilmConstants.PLAY_WAIT_RANGE) {
            return true;
        }
        for (BlockPos pos : speakers) {
            if (level.getBlockEntity(pos) instanceof SpeakerBlockEntity speaker && speaker.center().distanceTo(eye) <= speaker.range()) {
                return true;
            }
        }
        return false;
    }

    public void markReady(ServerPlayer player, long waitStartMs) {
        if (playback.status() == PlaybackState.Status.WAITING && playback.anchorWallMs() == waitStartMs) {
            awaitedPlayers.remove(player.getUUID());
        }
    }

    public boolean showsPicture() {
        return playback.source() != null && playback.status() != PlaybackState.Status.STOPPED;
    }

    public void updateLight() {
        if (level == null || level.isClientSide() || !(getBlockState().getBlock() instanceof LitScreen screen)) {
            return;
        }
        boolean lit = showsPicture();
        for (BlockPos cell : screen.screenCells(level, worldPosition, getBlockState())) {
            BlockState state = level.getBlockState(cell);
            if (state.hasProperty(LitScreen.LIT) && state.getValue(LitScreen.LIT) != lit) {
                level.setBlock(cell, state.setValue(LitScreen.LIT, lit), Block.UPDATE_CLIENTS);
            }
        }
    }

    public void setMedia(@Nullable MediaSource source) {
        setPlayback(playback.withSource(source, ServerClock.nowMs()));
    }

    public void addSpeaker(BlockPos speaker) {
        if (!speakers.contains(speaker)) {
            speakers.add(speaker.immutable());
            sync();
        }
    }

    public void removeSpeaker(BlockPos speaker) {
        if (speakers.remove(speaker)) {
            sync();
        }
    }

    public void clearSpeakers() {
        if (!speakers.isEmpty()) {
            speakers.clear();
            sync();
        }
    }

    protected void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ScreenBlockEntity be) {
        long now = ServerClock.nowMs();
        if (be.playback.hasFinishedAt(now)) {
            be.setPlayback(be.playback.end());
        } else if (be.playback.status() == PlaybackState.Status.WAITING) {
            // Players who left the level would never report.
            be.awaitedPlayers.removeIf(id -> level.getPlayerByUUID(id) == null);
            if (be.awaitedPlayers.isEmpty() || be.playback.waitExpiredAt(now)) {
                be.setPlayback(be.playback.finishWaiting(now));
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        playback = input.read("playback", PlaybackState.CODEC).orElse(PlaybackState.EMPTY);
        predicted = null;
        speakers.clear();
        input.listOrEmpty("speakers", BlockPos.CODEC).forEach(speakers::add);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("playback", PlaybackState.CODEC, playback);
        ValueOutput.TypedOutputList<BlockPos> list = output.list("speakers", BlockPos.CODEC);
        speakers.forEach(list::add);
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
