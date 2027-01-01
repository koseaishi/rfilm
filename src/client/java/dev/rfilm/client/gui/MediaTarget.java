package dev.rfilm.client.gui;

import dev.rfilm.block.ScreenResolver;
import dev.rfilm.block.entity.RtvBlockEntity;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.PhoneSession;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.media.MediaSource;
import dev.rfilm.media.PlaybackState;
import dev.rfilm.network.RfilmPayloads;
import dev.rfilm.network.ScreenControl;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

public interface MediaTarget {
    PlaybackState state();

    long now();

    @Nullable MediaPlayer player();

    void control(RfilmPayloads.Action action, long value);

    void setMedia(MediaSource source);

    boolean isValid();

    /// Whether a screen about this target is open.
    default void setWatched(boolean watched) {
    }

    /// Prepares the newest video frame for drawing, for targets that nothing in the world does this for.
    default void uploadFrame() {
    }

    default boolean isBlock() {
        return false;
    }

    default boolean supportsOrientation() {
        return false;
    }

    default long position() {
        return state().positionAt(now());
    }

    record Block(BlockPos pos) implements MediaTarget {
        private @Nullable ScreenBlockEntity screen() {
            var level = Minecraft.getInstance().level;
            return level == null ? null : ScreenResolver.findScreen(level, pos);
        }

        @Override
        public PlaybackState state() {
            ScreenBlockEntity s = screen();
            return s == null ? PlaybackState.EMPTY : s.playback();
        }

        @Override
        public long now() {
            return ClientClock.serverNowMs();
        }

        @Override
        public @Nullable MediaPlayer player() {
            ScreenBlockEntity s = screen();
            return s == null ? null : PlayerManager.playerOf(s);
        }

        @Override
        public void control(RfilmPayloads.Action action, long value) {
            ScreenBlockEntity s = screen();
            if (s != null) {
                // Show the result immediately instead of waiting a round trip for the server's update.
                s.predictPlayback(ScreenControl.transform(s.playback(), action, value, now()));
            }
            ClientPlayNetworking.send(new RfilmPayloads.Control(pos, action, value));
        }

        @Override
        public void setMedia(MediaSource source) {
            ScreenBlockEntity s = screen();
            if (s != null) {
                s.predictPlayback(s.playback().withSource(source, now()));
            }
            ClientPlayNetworking.send(new RfilmPayloads.SetMedia(pos, source));
        }

        @Override
        public boolean isValid() {
            return screen() != null;
        }

        @Override
        public boolean isBlock() {
            return true;
        }

        @Override
        public boolean supportsOrientation() {
            return screen() instanceof RtvBlockEntity;
        }
    }

    final class Phone implements MediaTarget {
        public static final Phone INSTANCE = new Phone();

        private Phone() {
        }

        @Override
        public PlaybackState state() {
            return PhoneSession.state();
        }

        @Override
        public long now() {
            return PhoneSession.clock();
        }

        @Override
        public @Nullable MediaPlayer player() {
            return PhoneSession.player();
        }

        @Override
        public void control(RfilmPayloads.Action action, long value) {
            PhoneSession.setState(ScreenControl.transform(PhoneSession.state(), action, value, now()));
        }

        @Override
        public void setMedia(MediaSource source) {
            PhoneSession.setState(PhoneSession.state().withSource(source, now()));
        }

        @Override
        public void setWatched(boolean watched) {
            PhoneSession.setOpen(watched);
        }

        @Override
        public void uploadFrame() {
            PhoneSession.render();
        }

        @Override
        public boolean isValid() {
            return true;
        }
    }
}
