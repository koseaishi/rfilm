package dev.rfilm.client.datagen;

import dev.rfilm.Rfilm;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.client.datagen.v1.provider.FabricModelProvider;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.client.color.item.Dye;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.VariantMutator;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.CommonColors;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.Optional;

public class RfilmModelProvider extends FabricModelProvider {
    private static final TextureSlot LENS = TextureSlot.create("lens");
    private static final TextureSlot STICK = TextureSlot.create("stick");
    private static final TextureSlot FLAME = TextureSlot.create("flame");

    private static final ModelTemplate SLAB_RTV = template(RfilmTemplateModelProvider.SLAB_RTV, TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE);
    private static final ModelTemplate SLAB_PANEL = template(RfilmTemplateModelProvider.SLAB_PANEL, TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE);
    private static final ModelTemplate SLAB_SPEAKER = template(RfilmTemplateModelProvider.SLAB_SPEAKER, TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE);
    private static final ModelTemplate PANEL_EDGE_UP = template(RfilmTemplateModelProvider.PANEL_EDGE_UP, TextureSlot.SIDE);
    private static final ModelTemplate PANEL_EDGE_DOWN = template(RfilmTemplateModelProvider.PANEL_EDGE_DOWN, TextureSlot.SIDE);
    private static final ModelTemplate PANEL_EDGE_LEFT = template(RfilmTemplateModelProvider.PANEL_EDGE_LEFT, TextureSlot.SIDE);
    private static final ModelTemplate PANEL_EDGE_RIGHT = template(RfilmTemplateModelProvider.PANEL_EDGE_RIGHT, TextureSlot.SIDE);
    private static final ModelTemplate PROJECTOR = template(RfilmTemplateModelProvider.PROJECTOR, TextureSlot.FRONT, TextureSlot.SIDE, TextureSlot.TOP, LENS);
    private static final ModelTemplate TORCH = template(RfilmTemplateModelProvider.TECHNICOLOR_TORCH, STICK, FLAME);
    private static final ModelTemplate TORCH_UNLIT = template(RfilmTemplateModelProvider.TECHNICOLOR_TORCH_UNLIT, STICK, FLAME);
    private static final ModelTemplate WALL_TORCH = template(RfilmTemplateModelProvider.TECHNICOLOR_WALL_TORCH, STICK, FLAME);
    private static final ModelTemplate WALL_TORCH_UNLIT = template(RfilmTemplateModelProvider.TECHNICOLOR_WALL_TORCH_UNLIT, STICK, FLAME);

    public RfilmModelProvider(FabricPackOutput output) {
        super(output);
    }

    private static ModelTemplate template(String name, TextureSlot... slots) {
        return new ModelTemplate(Optional.of(Rfilm.id("block/" + name)), Optional.empty(), slots);
    }

    private static Material tex(String name) {
        return new Material(Rfilm.id("block/" + name));
    }

    @Override
    public void generateBlockStateModels(BlockModelGenerators gen) {
        TextureMapping screen = new TextureMapping()
            .put(TextureSlot.FRONT, tex("screen_off"))
            .put(TextureSlot.BACK, tex("screen_back"))
            .put(TextureSlot.SIDE, tex("screen_bezel"));
        horizontal(gen, ModBlocks.RTV_SMALL, SLAB_RTV.create(ModBlocks.RTV_SMALL, screen, gen.modelOutput));
        horizontal(gen, ModBlocks.RTV_LARGE, SLAB_RTV.create(ModBlocks.RTV_LARGE, screen, gen.modelOutput));

        panel(gen);

        TextureMapping speaker = new TextureMapping()
            .put(TextureSlot.FRONT, tex("speaker_grille"))
            .put(TextureSlot.BACK, tex("speaker_side"))
            .put(TextureSlot.SIDE, tex("speaker_side"));
        horizontal(gen, ModBlocks.SPEAKER_SMALL, SLAB_SPEAKER.create(ModBlocks.SPEAKER_SMALL, speaker, gen.modelOutput));
        horizontal(gen, ModBlocks.SPEAKER_MEDIUM, SLAB_SPEAKER.create(ModBlocks.SPEAKER_MEDIUM, speaker, gen.modelOutput));
        horizontal(gen, ModBlocks.SPEAKER_LARGE, SLAB_SPEAKER.create(ModBlocks.SPEAKER_LARGE, speaker, gen.modelOutput));

        horizontal(gen, ModBlocks.PROJECTOR, PROJECTOR.create(ModBlocks.PROJECTOR, new TextureMapping()
            .put(TextureSlot.FRONT, tex("projector_front"))
            .put(TextureSlot.SIDE, tex("projector_side"))
            .put(TextureSlot.TOP, tex("projector_top"))
            .put(LENS, tex("projector_lens")), gen.modelOutput));

        torch(gen);
    }

    private static void torch(BlockModelGenerators gen) {
        TextureMapping textures = new TextureMapping().put(STICK, tex("technicolor_torch_stick")).put(FLAME, tex("technicolor_torch_flame"));
        Block standing = ModBlocks.TECHNICOLOR_TORCH;
        Block wall = ModBlocks.TECHNICOLOR_WALL_TORCH;
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(standing).with(BlockModelGenerators.createBooleanModelDispatch(
            BlockStateProperties.LIT,
            BlockModelGenerators.plainVariant(TORCH.create(standing, textures, gen.modelOutput)),
            BlockModelGenerators.plainVariant(TORCH_UNLIT.createWithSuffix(standing, "_off", textures, gen.modelOutput)))));
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(wall).with(BlockModelGenerators.createBooleanModelDispatch(
            BlockStateProperties.LIT,
            BlockModelGenerators.plainVariant(WALL_TORCH.create(wall, textures, gen.modelOutput)),
            BlockModelGenerators.plainVariant(WALL_TORCH_UNLIT.createWithSuffix(wall, "_off", textures, gen.modelOutput))))
            .with(BlockModelGenerators.ROTATION_TORCH));
    }

    /// Panels are a multipart: the borderless screen face plus a bezel strip on every edge that does not join another
    /// panel of the same screen, so a formed screen gets one continuous frame. The rotations make the model's up and
    /// right match [dev.rfilm.multiblock.ScreenFrame] for every facing, including floor and ceiling panels.
    private static void panel(BlockModelGenerators gen) {
        Block block = ModBlocks.SCREEN_PANEL;
        TextureMapping bezel = new TextureMapping().put(TextureSlot.SIDE, tex("screen_bezel"));
        Identifier item = SLAB_PANEL.create(block, new TextureMapping()
            .put(TextureSlot.FRONT, tex("panel_off"))
            .put(TextureSlot.BACK, tex("screen_back"))
            .put(TextureSlot.SIDE, tex("screen_bezel")), gen.modelOutput);
        Identifier base = SLAB_PANEL.createWithSuffix(block, "_base", new TextureMapping()
            .put(TextureSlot.FRONT, tex("panel_screen"))
            .put(TextureSlot.BACK, tex("screen_back"))
            .put(TextureSlot.SIDE, tex("screen_bezel")), gen.modelOutput);
        Identifier up = PANEL_EDGE_UP.createWithSuffix(block, "_edge_up", bezel, gen.modelOutput);
        Identifier down = PANEL_EDGE_DOWN.createWithSuffix(block, "_edge_down", bezel, gen.modelOutput);
        Identifier left = PANEL_EDGE_LEFT.createWithSuffix(block, "_edge_left", bezel, gen.modelOutput);
        Identifier right = PANEL_EDGE_RIGHT.createWithSuffix(block, "_edge_right", bezel, gen.modelOutput);

        MultiPartGenerator parts = MultiPartGenerator.multiPart(block);
        for (Direction facing : Direction.values()) {
            VariantMutator rotation = switch (facing) {
                case NORTH -> BlockModelGenerators.NOP;
                case SOUTH -> BlockModelGenerators.Y_ROT_180;
                case WEST -> BlockModelGenerators.Y_ROT_270;
                case EAST -> BlockModelGenerators.Y_ROT_90;
                case UP -> BlockModelGenerators.X_ROT_270.then(BlockModelGenerators.Y_ROT_180);
                case DOWN -> BlockModelGenerators.X_ROT_90.then(BlockModelGenerators.Y_ROT_180);
            };
            parts.with(BlockModelGenerators.condition().term(PanelBlock.FACING, facing), BlockModelGenerators.plainVariant(base).with(rotation));
            edge(parts, facing, PanelBlock.JOINED_UP, up, rotation);
            edge(parts, facing, PanelBlock.JOINED_DOWN, down, rotation);
            edge(parts, facing, PanelBlock.JOINED_LEFT, left, rotation);
            edge(parts, facing, PanelBlock.JOINED_RIGHT, right, rotation);
        }
        gen.blockStateOutput.accept(parts);
        gen.registerSimpleItemModel(block, item);
    }

    private static void edge(MultiPartGenerator parts, Direction facing, BooleanProperty joined, Identifier model, VariantMutator rotation) {
        parts.with(BlockModelGenerators.condition().term(PanelBlock.FACING, facing).term(joined, false),
            BlockModelGenerators.plainVariant(model).with(rotation));
    }

    private static void horizontal(BlockModelGenerators gen, Block block, Identifier model) {
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(block, BlockModelGenerators.plainVariant(model))
            .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING));
        gen.registerSimpleItemModel(block, model);
    }

    @Override
    public void generateItemModels(ItemModelGenerators gen) {
        gen.generateFlatItem(ModItems.RHONE, ModelTemplates.FLAT_ITEM);
        gen.generateFlatItem(ModItems.RREMOTE, ModelTemplates.FLAT_ITEM);
        gen.generateFlatItem(ModItems.ZILLION_TECHNICOLOR_TORCHES, ModelTemplates.FLAT_ITEM);
        Identifier torch = ModelTemplates.TWO_LAYERED_ITEM.create(ModItems.TECHNICOLOR_TORCH,
            TextureMapping.layered(tex("technicolor_torch_stick"), tex("technicolor_torch_flame")), gen.modelOutput);
        // Item tints are ARGB, and the RGB-only default would make the flame invisible wherever alpha is honored.
        gen.itemModelOutput.accept(ModItems.TECHNICOLOR_TORCH, ItemModelUtils.tintedModel(torch,
            ItemModelUtils.constantTint(CommonColors.WHITE), new Dye(ARGB.opaque(TechnicolorTorchBlockEntity.DEFAULT_COLOR))));
    }

    @Override
    public String getName() {
        return "rfilm models";
    }
}
