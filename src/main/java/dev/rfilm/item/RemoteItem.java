package dev.rfilm.item;

import dev.rfilm.RfilmConstants;
import dev.rfilm.RfilmHooks;
import dev.rfilm.block.ScreenResolver;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.block.entity.SpeakerBlockEntity;
import dev.rfilm.multiblock.ScreenRect;
import dev.rfilm.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/// RRemote. Right click a screen to bind the remote to it, right click in the air to open its controls. To link a
/// speaker, right click the speaker and then the screen (at most 16 blocks apart).
public class RemoteItem extends Item {
    public RemoteItem(Properties properties) {
        super(properties);
    }

    public static RemoteData data(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.REMOTE, RemoteData.EMPTY);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (level.isClientSide() || player == null) {
            return InteractionResult.SUCCESS;
        }
        return interact(level, context.getClickedPos(), player, context.getItemInHand());
    }

    /// Server-side handling of the remote clicking a block.
    public static InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack stack) {
        RemoteData data = data(stack);
        SpeakerBlockEntity speaker = ScreenResolver.findSpeaker(level, pos);
        if (speaker != null) {
            stack.set(ModDataComponents.REMOTE, data.withPendingSpeaker(Optional.of(GlobalPos.of(level.dimension(), speaker.getBlockPos()))));
            player.sendOverlayMessage(Component.translatable("message.rfilm.remote.speaker_selected"));
            return InteractionResult.SUCCESS;
        }
        ScreenBlockEntity screen = ScreenResolver.findScreen(level, pos);
        if (screen == null) {
            return InteractionResult.PASS;
        }

        if (data.pendingSpeaker().isPresent()) {
            GlobalPos pending = data.pendingSpeaker().get();
            stack.set(ModDataComponents.REMOTE, data.withPendingSpeaker(Optional.empty()));
            if (!pending.dimension().equals(level.dimension())
                || !(level.getBlockEntity(pending.pos()) instanceof SpeakerBlockEntity pendingSpeaker)) {
                player.sendOverlayMessage(Component.translatable("message.rfilm.remote.speaker_missing"));
                return InteractionResult.FAIL;
            }
            if (!linkSpeaker(level, pendingSpeaker, screen)) {
                player.sendOverlayMessage(Component.translatable("message.rfilm.remote.speaker_too_far", (int) RfilmConstants.SPEAKER_LINK_RANGE));
                return InteractionResult.FAIL;
            }
            player.sendOverlayMessage(Component.translatable("message.rfilm.remote.speaker_linked"));
            return InteractionResult.SUCCESS;
        }

        stack.set(ModDataComponents.REMOTE, data.withBound(GlobalPos.of(level.dimension(), screen.getBlockPos())));
        player.sendOverlayMessage(Component.translatable("message.rfilm.remote.bound"));
        return InteractionResult.SUCCESS;
    }

    /// Links a speaker to a screen if they are close enough. Returns false if too far apart.
    public static boolean linkSpeaker(Level level, SpeakerBlockEntity speaker, ScreenBlockEntity screen) {
        if (distance(speaker, screen) > RfilmConstants.SPEAKER_LINK_RANGE) {
            return false;
        }
        BlockPos previous = speaker.linkedScreen();
        if (previous != null && !previous.equals(screen.getBlockPos())
            && level.getBlockEntity(previous) instanceof ScreenBlockEntity old) {
            old.removeSpeaker(speaker.getBlockPos());
        }
        speaker.setLinkedScreen(screen.getBlockPos());
        screen.addSpeaker(speaker.getBlockPos());
        return true;
    }

    public static double distance(SpeakerBlockEntity speaker, ScreenBlockEntity screen) {
        Vec3 speakerCenter = speaker.center();
        ScreenRect rect = screen.screenRect();
        return rect != null ? rect.distanceTo(speakerCenter) : Vec3.atCenterOf(screen.getBlockPos()).distanceTo(speakerCenter);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            RfilmHooks.client().openRemote(player.getItemInHand(hand));
        }
        return InteractionResult.SUCCESS;
    }
}
