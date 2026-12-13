package dev.rfilm.client;

import dev.rfilm.RfilmHooks;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.gui.MediaControlScreen;
import dev.rfilm.client.gui.MediaTarget;
import dev.rfilm.client.gui.PhoneScreen;
import dev.rfilm.client.interact.ScreenInteraction;
import dev.rfilm.client.media.BinaryLocator;
import dev.rfilm.client.media.ClientClock;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.client.render.ScreenRenderer;
import dev.rfilm.item.RemoteData;
import dev.rfilm.network.RfilmPayloads;
import dev.rfilm.registry.ModBlockEntities;
import dev.rfilm.registry.ModDataComponents;
import dev.rfilm.util.ServerClock;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.WritableRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

public class RfilmClient implements ClientModInitializer {
    @Override
    @SuppressWarnings("unchecked")
    public void onInitializeClient() {
        RfilmHooks.setClient(new ClientHooks());

        var registry = (WritableRegistry<BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER;
        BlockEntityRenderers.register(registry, ModBlockEntities.RTV, ScreenRenderer::new);
        BlockEntityRenderers.register(registry, ModBlockEntities.PANEL, ScreenRenderer::new);
        BlockEntityRenderers.register(registry, ModBlockEntities.PROJECTOR, ScreenRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(RfilmPayloads.ClockPong.TYPE, (payload, context) -> ClientClock.onPong(payload));
        ClientPlayConnectionEvents.JOIN.register((listener, sender, mc) -> ClientClock.onJoin());
        ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> {
            ClientClock.onDisconnect();
            ServerClock.setPaused(false);
            mc.execute(PlayerManager::onDisconnect);
            mc.execute(dev.rfilm.client.projection.ProjectionManager::clear);
        });
        // Stop decoders, audio threads and the projection device before the game tears down OpenAL and the renderer.
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            PlayerManager.onDisconnect();
            dev.rfilm.client.projection.ProjectionManager.clear();
            dev.rfilm.client.projection.ProjectionCompute.shutdown();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // A paused singleplayer game also pauses every screen (the shared clock stops).
            ServerClock.setPaused(mc.hasSingleplayerServer() && mc.isPaused());
            ClientClock.tick();
            ScreenInteraction.tick(mc);
            PlayerManager.tick(mc);
            if (mc.level != null) {
                dev.rfilm.client.projection.ProjectionManager.tick(mc.level);
            }
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be, level) -> {
            if (be instanceof ScreenBlockEntity screen) {
                PlayerManager.onLoad(screen);
            }
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be, level) -> {
            if (be instanceof ScreenBlockEntity screen) {
                PlayerManager.onUnload(screen);
            }
        });

        BinaryLocator.setWarningSink(message -> Minecraft.getInstance().execute(
            () -> Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(message)));
    }

    private static final class ClientHooks implements RfilmHooks.Client {
        @Override
        public void useScreen(BlockPos controllerPos, BlockHitResult hit, Player player) {
            if (player == Minecraft.getInstance().player) {
                ScreenInteraction.use(controllerPos, hit, player);
            }
        }

        @Override
        public void openPhone() {
            Minecraft.getInstance().gui.setScreen(new PhoneScreen());
        }

        @Override
        public void openRemote(ItemStack remote) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                return;
            }
            RemoteData data = remote.getOrDefault(ModDataComponents.REMOTE, RemoteData.EMPTY);
            if (data.boundScreen().isEmpty()) {
                mc.player.sendOverlayMessage(Component.translatable("message.rfilm.remote.unbound"));
                return;
            }
            GlobalPos bound = data.boundScreen().get();
            if (!bound.dimension().equals(mc.level.dimension())) {
                mc.player.sendOverlayMessage(Component.translatable("message.rfilm.remote.other_dimension"));
                return;
            }
            MediaTarget.Block target = new MediaTarget.Block(bound.pos());
            if (!target.isValid()) {
                mc.player.sendOverlayMessage(Component.translatable("message.rfilm.remote.out_of_range"));
                return;
            }
            mc.gui.setScreen(new MediaControlScreen(target));
        }
    }
}
