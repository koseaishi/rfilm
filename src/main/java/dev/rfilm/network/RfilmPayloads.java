package dev.rfilm.network;

import dev.rfilm.Rfilm;
import dev.rfilm.media.MediaSource;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/// All rfilm packets. Playback state itself travels in the block entity update packet.
public final class RfilmPayloads {
    private RfilmPayloads() {
    }

    public enum Action {
        PLAY,
        PAUSE,
        SEEK,
        STOP,
        VOLUME,
        LOOP,
        TOGGLE_ORIENTATION,
        UNLINK_SPEAKERS;

        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC = ByteBufCodecs.idMapper(i -> values()[i], Action::ordinal);
    }

    /// Client asks the server to change the playback of the screen controlled at `pos`.
    public record Control(BlockPos pos, Action action, long value) implements CustomPacketPayload {
        public static final Type<Control> TYPE = new Type<>(Rfilm.id("control"));
        public static final StreamCodec<ByteBuf, Control> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Control::pos,
            Action.STREAM_CODEC, Control::action,
            ByteBufCodecs.VAR_LONG, Control::value,
            Control::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /// Client sets the media of a screen.
    public record SetMedia(BlockPos pos, MediaSource source) implements CustomPacketPayload {
        public static final Type<SetMedia> TYPE = new Type<>(Rfilm.id("set_media"));
        public static final StreamCodec<ByteBuf, SetMedia> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetMedia::pos,
            MediaSource.STREAM_CODEC, SetMedia::source,
            SetMedia::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /// Clock synchronisation request; the client echoes its own send time.
    public record ClockPing(long clientSendNanos) implements CustomPacketPayload {
        public static final Type<ClockPing> TYPE = new Type<>(Rfilm.id("clock_ping"));
        public static final StreamCodec<ByteBuf, ClockPing> STREAM_CODEC =
            ByteBufCodecs.VAR_LONG.map(ClockPing::new, ClockPing::clientSendNanos);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ClockPong(long clientSendNanos, long serverWallMs) implements CustomPacketPayload {
        public static final Type<ClockPong> TYPE = new Type<>(Rfilm.id("clock_pong"));
        public static final StreamCodec<ByteBuf, ClockPong> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, ClockPong::clientSendNanos,
            ByteBufCodecs.VAR_LONG, ClockPong::serverWallMs,
            ClockPong::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
