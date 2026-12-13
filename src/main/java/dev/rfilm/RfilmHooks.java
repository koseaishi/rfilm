package dev.rfilm;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

/// Bridge from common code (blocks and items) to client-only behaviour. The client entrypoint installs the real
/// implementation; on a dedicated server the no-op default is used.
public final class RfilmHooks {
    public interface Client {
        /// A player right clicked a screen (on the logical client).
        void useScreen(BlockPos controllerPos, BlockHitResult hit, Player player);

        void openPhone();

        void openRemote(ItemStack remote);
    }

    private static Client client = new Client() {
        @Override
        public void useScreen(BlockPos controllerPos, BlockHitResult hit, Player player) {
        }

        @Override
        public void openPhone() {
        }

        @Override
        public void openRemote(ItemStack remote) {
        }
    };

    private RfilmHooks() {
    }

    public static Client client() {
        return client;
    }

    public static void setClient(Client hooks) {
        client = hooks;
    }
}
