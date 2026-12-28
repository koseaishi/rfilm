package dev.rfilm.network;

import dev.rfilm.Rfilm;
import dev.rfilm.media.MediaSource;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/// Playback state itself travels in the block entity update packet.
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

    /// Tells the server that the sender is ready for a waiting screen to start, or that it won't play it at all.
    ///
    /// @param waitStartMs the waiting state's anchor wall time, so a report for an earlier wait is not mistaken for one
    ///                    for the current wait
    public record ReadyToPlay(BlockPos pos, long waitStartMs) implements CustomPacketPayload {
        public static final Type<ReadyToPlay> TYPE = new Type<>(Rfilm.id("ready_to_play"));
        public static final StreamCodec<ByteBuf, ReadyToPlay> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ReadyToPlay::pos,
            ByteBufCodecs.VAR_LONG, ReadyToPlay::waitStartMs,
            ReadyToPlay::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /// @param color RGB, without alpha
    public record SetTorchColor(BlockPos pos, int color) implements CustomPacketPayload {
        public static final Type<SetTorchColor> TYPE = new Type<>(Rfilm.id("set_torch_color"));
        public static final StreamCodec<ByteBuf, SetTorchColor> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SetTorchColor::pos,
            ByteBufCodecs.INT, SetTorchColor::color,
            SetTorchColor::new
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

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
