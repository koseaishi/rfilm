package dev.rfilm.registry;

import dev.rfilm.Rfilm;
import dev.rfilm.item.PhoneItem;
import dev.rfilm.item.RemoteData;
import dev.rfilm.item.RemoteItem;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;

import java.util.function.Function;

public final class ModItems {
    public static final Item RTV_SMALL = block(ModBlocks.RTV_SMALL);
    public static final Item RTV_LARGE = block(ModBlocks.RTV_LARGE);
    public static final Item SCREEN_PANEL = block(ModBlocks.SCREEN_PANEL);
    public static final Item PROJECTOR = block(ModBlocks.PROJECTOR);
    public static final Item SPEAKER_SMALL = block(ModBlocks.SPEAKER_SMALL);
    public static final Item SPEAKER_MEDIUM = block(ModBlocks.SPEAKER_MEDIUM);
    public static final Item SPEAKER_LARGE = block(ModBlocks.SPEAKER_LARGE);
    public static final Item TECHNICOLOR_TORCH = torch(ModBlocks.TECHNICOLOR_TORCH, ModBlocks.TECHNICOLOR_WALL_TORCH);
    public static final Item ZILLION_TECHNICOLOR_TORCHES = register("zillion_technicolor_torches", Item::new, new Item.Properties().stacksTo(1));
    public static final Item RHONE = register("rhone", PhoneItem::new, new Item.Properties().stacksTo(1));
    public static final Item RREMOTE = register("rremote", RemoteItem::new,
        new Item.Properties().stacksTo(1).component(ModDataComponents.REMOTE, RemoteData.EMPTY));

    private ModItems() {
    }

    private static Item block(Block block) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
        Item item = new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix());
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    private static Item torch(Block standing, Block wall) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(standing));
        Item item = new StandingAndWallBlockItem(standing, wall, Direction.DOWN, new Item.Properties().setId(key).useBlockDescriptionPrefix());
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    private static Item register(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Rfilm.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
    }

    public static void init() {
    }
}
