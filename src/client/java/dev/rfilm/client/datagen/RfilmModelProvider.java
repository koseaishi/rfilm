package dev.rfilm.client.datagen;

import com.google.gson.JsonObject;
import dev.rfilm.Rfilm;
import dev.rfilm.block.PanelBlock;
import dev.rfilm.block.RtvBlock;
import dev.rfilm.block.SpeakerBlock;
import dev.rfilm.block.entity.TechnicolorTorchBlockEntity;
import dev.rfilm.client.datagen.RfilmTemplateModelProvider.SpeakerCell;
import dev.rfilm.registry.ModBlocks;
import dev.rfilm.registry.ModItems;
import net.fabricmc.fabric.api.client.datagen.v1.provider.FabricModelProvider;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.client.color.item.Dye;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelLocationUtils;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.block.dispatch.VariantMutator;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.CommonColors;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

public class RfilmModelProvider extends FabricModelProvider {
    private static final TextureSlot LEFT = TextureSlot.create("left");
    private static final TextureSlot RIGHT = TextureSlot.create("right");
    private static final TextureSlot BACK_LEFT = TextureSlot.create("back_left");
    private static final TextureSlot BACK_RIGHT = TextureSlot.create("back_right");
    private static final TextureSlot STICK = TextureSlot.create("stick");
    private static final TextureSlot FLAME = TextureSlot.create("flame");

    private static final ModelTemplate RTV_LARGE_ITEM = template(RfilmTemplateModelProvider.RTV_LARGE_ITEM, TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE);
    private static final int PANEL_BACKS = 3;
    private static final int PANEL_BEZELS = 2;
    private static final ModelTemplate PANEL_ITEM = template(RfilmTemplateModelProvider.PANEL_ITEM, TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE);
    private static final ModelTemplate SPEAKER_SMALL = template(RfilmTemplateModelProvider.SPEAKER_SMALL,
        TextureSlot.FRONT, TextureSlot.BACK, TextureSlot.SIDE, TextureSlot.TOP, TextureSlot.BOTTOM);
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

    /// Uses the hand-made replacement for this block model if [ModelOverrides] names one, instead of generating it.
    private static Identifier model(Block block, String suffix, Supplier<Identifier> generate) {
        Identifier replacement = ModelOverrides.get().get(ModelLocationUtils.getModelLocation(block, suffix).getPath());
        return replacement != null ? replacement : generate.get();
    }

    private static Material tex(String name) {
        return new Material(Rfilm.id("block/" + name));
    }

    @Override
    public void generateBlockStateModels(BlockModelGenerators gen) {
        rtv(gen, ModBlocks.RTV_SMALL);
        rtv(gen, ModBlocks.RTV_LARGE);

        panel(gen);

        speakers(gen);

        // The projector's model is hand-made under src/main/resources, so only its blockstate and item model are generated.
        horizontal(gen, ModBlocks.PROJECTOR, Rfilm.id("block/projector"));

        torch(gen);
    }

    /// Uses the hand-made model of the whole TV if there is one. Otherwise the large TV is put together from its tiles.
    private static void rtv(BlockModelGenerators gen, Block block) {
        RtvBlock.Size size = ((RtvBlock) block).size();
        WholeModel whole = WholeModel.find(BuiltInRegistries.BLOCK.getKey(block).getPath(), size.longSide, size.shortSide);
        if (whole == null && block == ModBlocks.RTV_LARGE) {
            tiledRtv(gen, block, size);
            return;
        }
        if (whole == null) {
            throw new IllegalStateException("There is no hand-made model for " + block + ", expected a *_whole.json");
        }
        for (boolean portrait : new boolean[]{false, true}) {
            for (int x = 0; x < (portrait ? size.shortSide : size.longSide); x++) {
                for (int y = 0; y < (portrait ? size.longSide : size.shortSide); y++) {
                    JsonObject cell = whole.cell(portrait, x, y);
                    gen.modelOutput.accept(rtvCell(block, portrait, x, y), () -> cell);
                }
            }
        }
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
            .with(PropertyDispatch.initial(RtvBlock.ORIENTATION, size.offsetLong, size.offsetShort).generate((orientation, offsetLong, offsetShort) -> {
                boolean portrait = orientation == RtvBlock.Orientation.PORTRAIT;
                return BlockModelGenerators.plainVariant(rtvCell(block, portrait, portrait ? offsetShort : offsetLong, portrait ? offsetLong : offsetShort));
            }))
            .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING));
        gen.registerSimpleItemModel(block, model(block, "", () -> {
            Identifier item = ModelLocationUtils.getModelLocation(block);
            gen.modelOutput.accept(item, whole::item);
            return item;
        }));
    }

    /// The game picks one of the listed variants from the block's position, so this needs no block state property.
    private static void tiledRtv(BlockModelGenerators gen, Block block, RtvBlock.Size size) {
        Map<LargeTvTemplates.Edges, MultiVariant> cells = new HashMap<>();
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
            .with(PropertyDispatch.initial(RtvBlock.ORIENTATION, size.offsetLong, size.offsetShort).generate((orientation, offsetLong, offsetShort) -> {
                boolean portrait = orientation == RtvBlock.Orientation.PORTRAIT;
                LargeTvTemplates.Edges edges = portrait
                    ? LargeTvTemplates.Edges.of(offsetShort, offsetLong, size.shortSide, size.longSide)
                    : LargeTvTemplates.Edges.of(offsetLong, offsetShort, size.longSide, size.shortSide);
                return cells.computeIfAbsent(edges, e -> tiledRtvCell(gen, block, e));
            }))
            .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING));
        gen.registerSimpleItemModel(block, model(block, "", () -> RTV_LARGE_ITEM.create(block, tiledRtvTextures(1), gen.modelOutput)));
    }

    private static MultiVariant tiledRtvCell(BlockModelGenerators gen, Block block, LargeTvTemplates.Edges edges) {
        Variant[] variants = new Variant[LargeTvTemplates.VARIANTS];
        for (int v = 1; v <= variants.length; v++) {
            String suffix = edges.suffix() + "_v" + v;
            TextureMapping textures = tiledRtvTextures(v);
            ModelTemplate template = tiledRtvTemplate(edges, v);
            variants[v - 1] = BlockModelGenerators.plainModel(model(block, suffix, () -> template.createWithSuffix(block, suffix, textures, gen.modelOutput)));
        }
        return BlockModelGenerators.variants(variants);
    }

    private static TextureMapping tiledRtvTextures(int variant) {
        return new TextureMapping()
            .put(TextureSlot.FRONT, tex("rtv_large_front"))
            .put(TextureSlot.SIDE, tex("rtv_large_side"))
            .put(TextureSlot.BACK, tex("rtv_large_back_" + variant))
            .put(BACK_LEFT, tex("rtv_large_back_left_" + variant))
            .put(BACK_RIGHT, tex("rtv_large_back_right_" + variant));
    }

    private static ModelTemplate tiledRtvTemplate(LargeTvTemplates.Edges edges, int variant) {
        List<TextureSlot> slots = new ArrayList<>(List.of(TextureSlot.FRONT, TextureSlot.BACK));
        if (!edges.equals(LargeTvTemplates.Edges.NONE)) {
            slots.add(TextureSlot.SIDE);
        }
        if (edges.right() || edges.bottom()) {
            slots.add(BACK_LEFT);
        }
        if (edges.left() || edges.top()) {
            slots.add(BACK_RIGHT);
        }
        return template(LargeTvTemplates.templateName(edges, variant), slots.toArray(TextureSlot[]::new));
    }

    private static Identifier rtvCell(Block block, boolean portrait, int x, int y) {
        return ModelLocationUtils.getModelLocation(block, (portrait ? "_portrait" : "") + "_x" + x + "_y" + y);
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
        Identifier item = model(block, "", () -> PANEL_ITEM.create(block, new TextureMapping()
            .put(TextureSlot.FRONT, tex("screen_front"))
            .put(TextureSlot.BACK, tex("screen_back_1"))
            .put(TextureSlot.SIDE, tex("screen_bezel_1")), gen.modelOutput));
        MultiVariant base = panelPart(gen, "_base", RfilmTemplateModelProvider.PANEL_BASE, TextureSlot.SIDE, "screen_bezel_", PANEL_BEZELS);
        MultiVariant back = panelPart(gen, "_back", RfilmTemplateModelProvider.PANEL_BACK, TextureSlot.BACK, "screen_back_", PANEL_BACKS);
        MultiVariant up = panelPart(gen, "_edge_up", RfilmTemplateModelProvider.PANEL_EDGE_UP, TextureSlot.SIDE, "screen_bezel_", PANEL_BEZELS);
        MultiVariant down = panelPart(gen, "_edge_down", RfilmTemplateModelProvider.PANEL_EDGE_DOWN, TextureSlot.SIDE, "screen_bezel_", PANEL_BEZELS);
        MultiVariant left = panelPart(gen, "_edge_left", RfilmTemplateModelProvider.PANEL_EDGE_LEFT, TextureSlot.SIDE, "screen_bezel_", PANEL_BEZELS);
        MultiVariant right = panelPart(gen, "_edge_right", RfilmTemplateModelProvider.PANEL_EDGE_RIGHT, TextureSlot.SIDE, "screen_bezel_", PANEL_BEZELS);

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
            parts.with(BlockModelGenerators.condition().term(PanelBlock.FACING, facing), base.with(rotation));
            parts.with(BlockModelGenerators.condition().term(PanelBlock.FACING, facing), back.with(rotation));
            edge(parts, facing, PanelBlock.JOINED_UP, up, rotation);
            edge(parts, facing, PanelBlock.JOINED_DOWN, down, rotation);
            edge(parts, facing, PanelBlock.JOINED_LEFT, left, rotation);
            edge(parts, facing, PanelBlock.JOINED_RIGHT, right, rotation);
        }
        gen.blockStateOutput.accept(parts);
        gen.registerSimpleItemModel(block, item);
    }

    /// One model per cell and variant.
    private static void speakers(BlockModelGenerators gen) {
        for (Block block : List.of(ModBlocks.SPEAKER_SMALL, ModBlocks.SPEAKER_MEDIUM, ModBlocks.SPEAKER_LARGE)) {
            SpeakerBlock.Size size = ((SpeakerBlock) block).size();
            // Indexed [x][y][variant - 1].
            Identifier[][][] models = new Identifier[size.width][size.height][SpeakerBlock.VARIANTS];
            for (int x = 0; x < size.width; x++) {
                for (int y = 0; y < size.height; y++) {
                    for (int v = 1; v <= SpeakerBlock.VARIANTS; v++) {
                        int cx = x;
                        int cy = y;
                        int cv = v;
                        models[x][y][v - 1] = model(block, speakerSuffix(size, x, y, v), () -> speakerModel(gen, block, size, cx, cy, cv));
                    }
                }
            }
            gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(block)
                .with(PropertyDispatch.initial(SpeakerBlock.PX, SpeakerBlock.PY, SpeakerBlock.VARIANT).generate((px, py, v) ->
                    // Cell indices past the speaker's size never occur, but every state needs a model.
                    BlockModelGenerators.plainVariant(models[Math.min(px, size.width - 1)][Math.min(py, size.height - 1)][v - 1])))
                .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING));
            gen.registerSimpleItemModel(block, models[0][0][0]);
        }
    }

    private static Identifier speakerModel(BlockModelGenerators gen, Block block, SpeakerBlock.Size size, int x, int y, int v) {
        String prefix = switch (size) {
            case SMALL -> "speaker_small_";
            case MEDIUM -> "speaker_medium_";
            case LARGE -> "speaker_large_";
        };
        if (size == SpeakerBlock.Size.SMALL) {
            return SPEAKER_SMALL.createWithSuffix(block, speakerSuffix(size, x, y, v), new TextureMapping()
                .put(TextureSlot.FRONT, tex(prefix + "front_" + v))
                .put(TextureSlot.BACK, tex(prefix + "back_" + v))
                .put(TextureSlot.SIDE, tex(prefix + "side_" + v))
                .put(TextureSlot.TOP, tex(prefix + "top_" + v))
                .put(TextureSlot.BOTTOM, tex(prefix + "bottom_" + v)), gen.modelOutput);
        }
        boolean medium = size == SpeakerBlock.Size.MEDIUM;
        SpeakerCell cell = new SpeakerCell(x == 0, x == size.width - 1, y == size.height - 1, y == 0);
        // Medium art is split into upper and lower halves, large art into left and right cells of a repeated tier.
        String part = medium ? (y == 0 ? "_lower_" : "_upper_") : (x == 0 ? "_left_" : "_right_");
        TextureMapping textures = new TextureMapping()
            .put(TextureSlot.FRONT, tex(prefix + "front" + part + v))
            .put(TextureSlot.BACK, tex(prefix + "back" + part + v));
        String sidePart = medium ? part : "_";
        if (cell.left()) {
            textures.put(LEFT, tex(prefix + "side_left" + sidePart + v));
        }
        if (cell.right()) {
            textures.put(RIGHT, tex(prefix + "side_right" + sidePart + v));
        }
        String endPart = medium ? "_" : part;
        if (cell.top()) {
            textures.put(TextureSlot.TOP, tex(prefix + "top" + endPart + v));
        }
        if (cell.bottom()) {
            textures.put(TextureSlot.BOTTOM, tex(prefix + "bottom" + endPart + v));
        }
        return speakerCellTemplate(cell).createWithSuffix(block, speakerSuffix(size, x, y, v), textures, gen.modelOutput);
    }

    private static String speakerSuffix(SpeakerBlock.Size size, int x, int y, int v) {
        return size == SpeakerBlock.Size.SMALL ? "_v" + v : "_x" + x + "_y" + y + "_v" + v;
    }

    private static ModelTemplate speakerCellTemplate(SpeakerCell cell) {
        List<TextureSlot> slots = new ArrayList<>(List.of(TextureSlot.FRONT, TextureSlot.BACK));
        if (cell.left()) {
            slots.add(LEFT);
        }
        if (cell.right()) {
            slots.add(RIGHT);
        }
        if (cell.top()) {
            slots.add(TextureSlot.TOP);
        }
        if (cell.bottom()) {
            slots.add(TextureSlot.BOTTOM);
        }
        return template(cell.templateName(), slots.toArray(TextureSlot[]::new));
    }

    /// Every texture in every turn, for the game to pick from by position. All parts of a panel are picked with the same
    /// seed, so parts with equally many choices match, which the overlapping corners of the edges rely on.
    private static MultiVariant panelPart(BlockModelGenerators gen, String part, String templateName, TextureSlot slot, String texture, int textures) {
        Block block = ModBlocks.SCREEN_PANEL;
        boolean front = templateName.equals(RfilmTemplateModelProvider.PANEL_BASE);
        List<Variant> variants = new ArrayList<>();
        for (int i = 1; i <= textures; i++) {
            TextureMapping mapping = new TextureMapping().put(slot, tex(texture + i));
            if (front) {
                mapping.put(TextureSlot.FRONT, tex("screen_front"));
            }
            for (int turn : RfilmTemplateModelProvider.TURNS) {
                String suffix = RfilmTemplateModelProvider.turnedName(part + "_v" + i, turn);
                String name = RfilmTemplateModelProvider.turnedName(templateName, turn);
                ModelTemplate template = front ? template(name, slot, TextureSlot.FRONT) : template(name, slot);
                variants.add(BlockModelGenerators.plainModel(model(block, suffix, () -> template.createWithSuffix(block, suffix, mapping, gen.modelOutput))));
            }
        }
        return BlockModelGenerators.variants(variants.toArray(Variant[]::new));
    }

    private static void edge(MultiPartGenerator parts, Direction facing, BooleanProperty joined, MultiVariant models, VariantMutator rotation) {
        parts.with(BlockModelGenerators.condition().term(PanelBlock.FACING, facing).term(joined, false),
            models.with(rotation));
    }

    private static void horizontal(BlockModelGenerators gen, Block block, Identifier model) {
        gen.blockStateOutput.accept(MultiVariantGenerator.dispatch(block, BlockModelGenerators.plainVariant(model))
            .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING));
        gen.registerSimpleItemModel(block, model);
    }

    @Override
    public void generateItemModels(ItemModelGenerators gen) {
        flatItem(gen, ModItems.RHONE);
        flatItem(gen, ModItems.RREMOTE);
        flatItem(gen, ModItems.ZILLION_TECHNICOLOR_TORCHES);
        Identifier torch = ModelTemplates.TWO_LAYERED_ITEM.create(ModItems.TECHNICOLOR_TORCH,
            TextureMapping.layered(tex("technicolor_torch_stick"), tex("technicolor_torch_flame")), gen.modelOutput);
        // Item tints are ARGB, and the RGB-only default would make the flame invisible wherever alpha is honored.
        gen.itemModelOutput.accept(ModItems.TECHNICOLOR_TORCH, ItemModelUtils.tintedModel(torch,
            ItemModelUtils.constantTint(CommonColors.WHITE), new Dye(ARGB.opaque(TechnicolorTorchBlockEntity.DEFAULT_COLOR))));
    }

    private static void flatItem(ItemModelGenerators gen, Item item) {
        Identifier replacement = ModelOverrides.get().get(ModelLocationUtils.getModelLocation(item).getPath());
        if (replacement != null) {
            gen.itemModelOutput.accept(item, ItemModelUtils.plainModel(replacement));
        } else {
            gen.generateFlatItem(item, ModelTemplates.FLAT_ITEM);
        }
    }

    @Override
    public String getName() {
        return "rfilm models";
    }
}
