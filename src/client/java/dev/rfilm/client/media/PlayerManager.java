package dev.rfilm.client.media;

import dev.rfilm.RfilmConstants;
import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.client.render.ScreenEffects;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.util.AudioFalloff;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/// Owns the media players of the screens around the player.
///
/// A screen decodes video only while its block entity is being rendered (within the block entity view distance and
/// on screen), and decodes audio only while the listener is within range of the screen or of one of its linked
/// speakers. Everything else is stopped, so screens out of range cost nothing and show their black block model.
public final class PlayerManager {
    private static final int RENDER_GRACE_TICKS = 20;
    /// Within this distance a large speaker plays louder than a normal source and can shake the view.
    public static final double LARGE_SPEAKER_NEAR_RANGE = 12.0;
    /// Extra gain right next to a large speaker (fading out at [#LARGE_SPEAKER_NEAR_RANGE]).
    public static final float LARGE_SPEAKER_BOOST = 0.8F;
    /// Loudness (RMS, after volume) where the shake starts, and where it reaches full strength.
    private static final float SHAKE_START = 0.08F;
    private static final float SHAKE_FULL = 0.30F;

    private static float shake;

    private static final Set<ScreenBlockEntity> LOADED = ConcurrentHashMap.newKeySet();
    private static final Map<BlockPos, Session> SESSIONS = new HashMap<>();
    private static final Set<BlockPos> RENDERED_WITHOUT_SESSION = new java.util.HashSet<>();
    private static long tickCounter;

    private PlayerManager() {
    }

    private static final class Session {
        final MediaPlayer player;
        long lastRenderedTick = Long.MIN_VALUE / 2;

        Session(MediaPlayer player) {
            this.player = player;
        }
    }

    public static void onLoad(ScreenBlockEntity be) {
        LOADED.add(be);
    }

    public static void onUnload(ScreenBlockEntity be) {
        LOADED.remove(be);
    }

    /// Called by the renderer each frame a screen is drawn. Returns its player (if any) after uploading the due frame.
    public static @Nullable MediaPlayer onRendered(ScreenBlockEntity be) {
        Session session = SESSIONS.get(be.getBlockPos());
        if (session == null) {
            // Make sure the next tick starts decoding for this screen.
            RENDERED_WITHOUT_SESSION.add(be.getBlockPos().immutable());
            return null;
        }
        session.lastRenderedTick = tickCounter;
        session.player.uploadFrame();
        return session.player;
    }

    public static @Nullable MediaPlayer playerAt(BlockPos pos) {
        Session s = SESSIONS.get(pos);
        return s == null ? null : s.player;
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
        long now = ClientClock.serverNowMs();

        Map<BlockPos, ScreenBlockEntity> active = new HashMap<>();
        for (ScreenBlockEntity be : LOADED) {
            if (be.isRemoved() || be.getLevel() != level) {
                continue;
            }
            if (!be.isActiveScreen() || be.playback().source() == null || be.playback().status() == PlaybackState.Status.STOPPED) {
                continue;
            }
            active.put(be.getBlockPos(), be);
        }

        Iterator<Map.Entry<BlockPos, Session>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Session> e = it.next();
            ScreenBlockEntity be = active.get(e.getKey());
            Session s = e.getValue();
            if (be == null || !s.player.source().equals(be.playback().source())) {
                s.player.close();
                it.remove();
            }
        }

        for (ScreenBlockEntity be : active.values()) {
            PlaybackState state = be.playback();
            float gain = gainFor(level, be, listener) * volume * state.volume();
            Session s = SESSIONS.get(be.getBlockPos());
            boolean rendered = RENDERED_WITHOUT_SESSION.contains(be.getBlockPos())
                || (s != null && tickCounter - s.lastRenderedTick <= RENDER_GRACE_TICKS);
            boolean audible = gain > 0.0F;
            if (!rendered && !audible) {
                if (s != null) {
                    s.player.close();
                    SESSIONS.remove(be.getBlockPos());
                }
                continue;
            }
            if (s == null) {
                // Screens without a source were left out of the active ones above.
                MediaSource source = Objects.requireNonNull(state.source());
                s = new Session(new MediaPlayer(source, ClientClock::serverNowMs, ClientClock::isFrozen));
                s.lastRenderedTick = rendered ? tickCounter : Long.MIN_VALUE / 2;
                SESSIONS.put(be.getBlockPos().immutable(), s);
            }
            s.player.update(state, rendered, audible, gain);
        }
        RENDERED_WITHOUT_SESSION.clear();
        updateShake(level, listener, active, volume);
        PhoneSession.tick(volume);
    }

    /// Large speakers make the view shake while the player stands on the ground near them and they play loud sound: the
    /// intensity follows the loudness of the audio actually playing, so quiet passages stay calm and beats are felt.
    private static void updateShake(ClientLevel level, Vec3 listener, Map<BlockPos, ScreenBlockEntity> active, float volume) {
        float target = 0.0F;
        // The sound shakes the ground: only felt while standing on it.
        var player = net.minecraft.client.Minecraft.getInstance().player;
        boolean grounded = player != null && player.onGround();
        for (ScreenBlockEntity be : grounded ? active.values() : java.util.List.<ScreenBlockEntity>of()) {
            Session s = SESSIONS.get(be.getBlockPos());
            if (s == null) {
                continue;
            }
            double proximity = largeSpeakerProximity(level, be, listener);
            if (proximity <= 0.0) {
                continue;
            }
            float loud = s.player.loudness() * be.playback().volume() * volume;
            float strength = Math.clamp((loud - SHAKE_START) / (SHAKE_FULL - SHAKE_START), 0.0F, 1.0F);
            target = Math.max(target, (float) proximity * strength);
        }
        // Rise immediately with a beat, settle down over a few ticks.
        shake = Math.max(target, shake * 0.7F);
        if (shake < 0.01F) {
            shake = 0.0F;
        }
        ScreenEffects.setShake(shake);
    }

    /// 1 right next to a large speaker linked to the screen, falling to 0 at [#LARGE_SPEAKER_NEAR_RANGE].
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

    /// Combined gain of a screen's emitters: the screen itself (16 blocks) and its linked speakers.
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
        SESSIONS.values().forEach(s -> s.player.close());
        SESSIONS.clear();
        RENDERED_WITHOUT_SESSION.clear();
    }

    public static void onDisconnect() {
        clear();
        LOADED.clear();
        PhoneSession.close();
    }
}
