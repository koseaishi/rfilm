package dev.rfilm.item;

import dev.rfilm.RfilmHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/// Rhone: opens a personal phone screen for watching media.
public class PhoneItem extends Item {
    public PhoneItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            RfilmHooks.client().openPhone();
        }
        return InteractionResult.SUCCESS;
    }
}
