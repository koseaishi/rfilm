package dev.rfilm.network;

import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.util.ServerClock;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class RfilmNetworking {
    private RfilmNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(RfilmPayloads.Control.TYPE, RfilmPayloads.Control.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RfilmPayloads.SetMedia.TYPE, RfilmPayloads.SetMedia.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RfilmPayloads.ReadyToPlay.TYPE, RfilmPayloads.ReadyToPlay.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RfilmPayloads.SetTorchColor.TYPE, RfilmPayloads.SetTorchColor.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RfilmPayloads.ClockPing.TYPE, RfilmPayloads.ClockPing.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RfilmPayloads.ClockPong.TYPE, RfilmPayloads.ClockPong.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(RfilmPayloads.Control.TYPE,
            (payload, context) -> ScreenControl.apply(context.player(), payload.pos(), payload.action(), payload.value()));
        ServerPlayNetworking.registerGlobalReceiver(RfilmPayloads.SetMedia.TYPE,
            (payload, context) -> ScreenControl.setMedia(context.player(), payload.pos(), payload.source()));
        ServerPlayNetworking.registerGlobalReceiver(RfilmPayloads.ReadyToPlay.TYPE,
            (payload, context) -> ScreenControl.readyToPlay(context.player(), payload.pos(), payload.waitStartMs()));
        ServerPlayNetworking.registerGlobalReceiver(RfilmPayloads.SetTorchColor.TYPE,
            (payload, context) -> TechnicolorTorchBlockEntity.setColorAsPlayer(context.player(), payload.pos(), payload.color()));
        ServerPlayNetworking.registerGlobalReceiver(RfilmPayloads.ClockPing.TYPE,
            (payload, context) -> context.responseSender().sendPacket(new RfilmPayloads.ClockPong(payload.clientSendNanos(), ServerClock.nowMs())));
    }
}
