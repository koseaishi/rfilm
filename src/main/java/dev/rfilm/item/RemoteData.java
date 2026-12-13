package dev.rfilm.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;

/// State stored on a remote.
///
/// @param boundScreen    the screen the remote controls
/// @param pendingSpeaker a speaker selected for linking; the next screen clicked gets linked to it
public record RemoteData(Optional<GlobalPos> boundScreen, Optional<GlobalPos> pendingSpeaker) {
    public static final RemoteData EMPTY = new RemoteData(Optional.empty(), Optional.empty());

    public static final Codec<RemoteData> CODEC = RecordCodecBuilder.create(i -> i.group(
        GlobalPos.CODEC.optionalFieldOf("bound_screen").forGetter(RemoteData::boundScreen),
        GlobalPos.CODEC.optionalFieldOf("pending_speaker").forGetter(RemoteData::pendingSpeaker)
    ).apply(i, RemoteData::new));

    public static final StreamCodec<ByteBuf, RemoteData> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), RemoteData::boundScreen,
        ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), RemoteData::pendingSpeaker,
        RemoteData::new
    );

    public RemoteData withBound(GlobalPos pos) {
        return new RemoteData(Optional.of(pos), pendingSpeaker);
    }

    public RemoteData withPendingSpeaker(Optional<GlobalPos> pos) {
        return new RemoteData(boundScreen, pos);
    }
}
