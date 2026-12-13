package dev.rfilm;

import dev.rfilm.network.RfilmNetworking;
import dev.rfilm.registry.ModBlockEntities;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModCreativeTab;
import dev.rfilm.registry.ModDataComponents;
import dev.rfilm.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Rfilm implements ModInitializer {
    public static final String MOD_ID = "rfilm";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ModDataComponents.init();
        ModBlocks.init();
        ModItems.init();
        ModBlockEntities.init();
        ModCreativeTab.init();
        RfilmNetworking.init();
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
