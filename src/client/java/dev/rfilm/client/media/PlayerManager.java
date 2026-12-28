package dev.rfilm.client.media;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.client.render.ScreenEffects;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.network.RfilmPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/// A screen decodes video only while its block entity is being rendered (within the block entity view distance and
/// on screen), and decodes audio only while the listener is within range of the screen or of one of its linked
/// speakers. Everything else is stopped, so screens out of range cost nothing and show their black block model.
public final class PlayerManager {
    private static final int RENDER_GRACE_TICKS = 20;
    public static final double LARGE_SPEAKER_NEAR_RANGE = 12.0;
    public static final float LARGE_SPEAKER_BOOST = 0.8F;
    private static final float SHAKE_START = 0.08F;
    private static final float SHAKE_FULL = 0.30F;

    private static float shake;

    /// Only a failsafe: block entities are removed from here when they unload and when the client leaves their level.
    private static final Set<ScreenBlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static long tickCounter;

    private PlayerManager() {
    }

    public static void onLoad(ScreenBlockEntity be) {
        LOADED.add(be);
    }

    public static void onUnload(ScreenBlockEntity be) {
        LOADED.remove(be);
    }

    public static @Nullable MediaPlayer onRendered(ScreenBlockEntity be) {
        ScreenClientState state = ScreenClientState.getOrCreate(be);
        MediaPlayer player = state.player();
        if (player == null) {
            state.renderRequested = true;
            return null;
        }
        state.lastRenderedTick = tickCounter;
        player.uploadFrame();
        return player;
    }

    public static @Nullable MediaPlayer playerOf(ScreenBlockEntity be) {
        ScreenClientState state = ScreenClientState.get(be);
        return state == null ? null : state.player();
    }

    public static @Nullable MediaPlayer playerAt(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.getBlockEntity(pos) instanceof ScreenBlockEntity be ? playerOf(be) : null;
    }

    public static void tick(Minecraft mc) {
        tickCounter++;
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            clear();
            return;
        }
        Vec3 listener = mc.player.getEyePosition();
        float volume = mc.options.getFinalSoundSourceVolume(SoundSource.RECORDS);

        List<ScreenBlockEntity> active = new ArrayList<>();
        Iterator<ScreenBlockEntity> it = LOADED.iterator();
        while (it.hasNext()) {
            ScreenBlockEntity be = it.next();
            if (be.isRemoved() || be.getLevel() != level) {
                be.discardClientData();
                it.remove();
                continue;
            }
            ScreenClientState state = ScreenClientState.get(be);
            if (!be.isActiveScreen() || be.playback().source() == null || be.playback().status() == PlaybackState.Status.STOPPED) {
                if (state != null) {
                    state.stopPlayer();
                    state.renderRequested = false;
                }
                continue;
            }
            MediaPlayer player = state == null ? null : state.player();
            if (state != null && player != null && !player.source().equals(be.playback().source())) {
                state.stopPlayer();
            }
            active.add(be);
        }

        for (ScreenBlockEntity be : active) {
            PlaybackState playback = be.playback();
            float gain = gainFor(level, be, listener) * volume * playback.volume();
            ScreenClientState state = ScreenClientState.getOrCreate(be);
            boolean rendered = state.renderRequested || tickCounter - state.lastRenderedTick <= RENDER_GRACE_TICKS;
            state.renderRequested = false;
            boolean audible = gain > 0.0F;
            if (!rendered && !audible) {
                state.stopPlayer();
                // Nobody should wait for a screen this client neither shows nor plays.
                reportReady(be, state, playback);
                continue;
            }
            MediaPlayer player = state.player();
            if (player == null) {
                // Screens without a source were left out of the active ones above.
                MediaSource source = Objects.requireNonNull(playback.source());
                player = new MediaPlayer(source, ClientClock::serverNowMs, ClientClock::isFrozen);
                state.setPlayer(player);
                if (rendered) {
                    state.lastRenderedTick = tickCounter;
                }
            }
            player.update(playback, rendered, audible, gain);
            if (player.isReadyToStart()) {
                reportReady(be, state, playback);
            }
        }
        updateShake(level, listener, active, volume);
        PhoneSession.tick(volume);
    }

    private static void reportReady(ScreenBlockEntity be, ScreenClientState state, PlaybackState playback) {
        if (playback.status() != PlaybackState.Status.WAITING || state.readyReportedFor == playback.anchorWallMs()
            || !ClientPlayNetworking.canSend(RfilmPayloads.ReadyToPlay.TYPE)) {
            return;
        }
        state.readyReportedFor = playback.anchorWallMs();
        state.readyReportedAtNanos = System.nanoTime();
        ClientPlayNetworking.send(new RfilmPayloads.ReadyToPlay(be.getBlockPos(), playback.anchorWallMs()));
    }

    /// Large speakers make the view shake while the player stands on the ground near them and they play loud sound: the
    /// intensity follows the loudness of the audio actually playing, so quiet passages stay calm and beats are felt.
    private static void updateShake(ClientLevel level, Vec3 listener, List<ScreenBlockEntity> active, float volume) {
        float target = 0.0F;
        // The sound shakes the ground: only felt while standing on it.
        var localPlayer = Minecraft.getInstance().player;
        boolean grounded = localPlayer != null && localPlayer.onGround();
        for (ScreenBlockEntity be : grounded ? active : List.<ScreenBlockEntity>of()) {
            MediaPlayer player = playerOf(be);
            if (player == null) {
                continue;
            }
            double proximity = largeSpeakerProximity(level, be, listener);
            if (proximity <= 0.0) {
                continue;
            }
            float loud = player.loudness() * be.playback().volume() * volume;
            float strength = Math.clamp((loud - SHAKE_START) / (SHAKE_FULL - SHAKE_START), 0.0F, 1.0F);
            target = Math.max(target, (float) proximity * strength);
        }
        shake = Math.max(target, shake * 0.7F);
        if (shake < 0.01F) {
            shake = 0.0F;
        }
        ScreenEffects.setShake(shake);
    }

    private static double largeSpeakerProximity(ClientLevel level, ScreenBlockEntity be, Vec3 listener) {
        double best = 0.0;
        for (BlockPos pos : be.speakers()) {
            if (level.getBlockEntity(pos) instanceof SpeakerBlockEntity speaker && Objects.equals(be.getBlockPos(), speaker.linkedScreen())
                && isLarge(speaker)) {
                best = Math.max(best, 1.0 - speaker.center().distanceTo(listener) / LARGE_SPEAKER_NEAR_RANGE);
            }
        }
        return best;
    }

    private static boolean isLarge(SpeakerBlockEntity speaker) {
        return speaker.getBlockState().getBlock() instanceof SpeakerBlock block && block.size() == SpeakerBlock.Size.LARGE;
    }

    public static float gainFor(ClientLevel level, ScreenBlockEntity be, Vec3 listener) {
        ScreenRect rect = be.screenRect();
        double screenDistance = rect != null ? rect.distanceTo(listener) : Vec3.atCenterOf(be.getBlockPos()).distanceTo(listener);
        float gain = AudioFalloff.gain(screenDistance, RfilmConstants.SCREEN_AUDIO_RANGE);
        for (BlockPos pos : be.speakers()) {
            if (level.getBlockEntity(pos) instanceof SpeakerBlockEntity speaker && Objects.equals(be.getBlockPos(), speaker.linkedScreen())) {
                double distance = speaker.center().distanceTo(listener);
                float g = AudioFalloff.gain(distance, speaker.range());
                if (isLarge(speaker) && distance < LARGE_SPEAKER_NEAR_RANGE) {
                    double near = 1.0 - distance / LARGE_SPEAKER_NEAR_RANGE;
                    g *= 1.0F + LARGE_SPEAKER_BOOST * (float) (near * near);
                }
                gain = Math.max(gain, g);
            }
        }
        return gain;
    }

    public static void clear() {
        shake = 0.0F;
        ScreenEffects.setShake(0.0F);
        LOADED.forEach(ScreenBlockEntity::discardClientData);
    }

    public static void onDisconnect() {
        clear();
        LOADED.clear();
        PhoneSession.close();
    }
}
