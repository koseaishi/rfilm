package dev.rfilm.client.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.rfilm.Rfilm;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/// All templates face north: the front face is the north face and slabs sit against the south side of the cell.
public class RfilmTemplateModelProvider implements DataProvider {
    public static final String RTV_LARGE_ITEM = "template_rtv_large_item";
    public static final String PANEL_ITEM = "template_panel_item";
    public static final String SPEAKER_SMALL = "template_speaker_small";
    public static final String PANEL_BASE = "template_panel_base";
    public static final String PANEL_BACK = "template_panel_back";
    public static final String PANEL_EDGE_UP = "template_panel_edge_up";
    public static final String PANEL_EDGE_DOWN = "template_panel_edge_down";
    public static final String PANEL_EDGE_LEFT = "template_panel_edge_left";
    public static final String PANEL_EDGE_RIGHT = "template_panel_edge_right";
    public static final String TECHNICOLOR_TORCH = "template_technicolor_torch";
    public static final String TECHNICOLOR_TORCH_UNLIT = "template_technicolor_torch_unlit";
    public static final String TECHNICOLOR_WALL_TORCH = "template_technicolor_torch_wall";
    public static final String TECHNICOLOR_WALL_TORCH_UNLIT = "template_technicolor_torch_wall_unlit";
    /// Only the flame is tinted, so the stick and the flame are separate textures (and elements).
    private static final String STICK = "#stick";
    private static final String FLAME = "#flame";
    private static final int FLAME_TINT = 0;
    /// The halo pixels of the flame texture, at the same place as on a vanilla redstone torch.
    private static final double[][] HALO_UVS = {{8, 5, 9, 6}, {7, 5, 8, 6}, {9, 6, 10, 7}, {6, 7, 7, 8}, {6, 6, 7, 7}, {9, 7, 10, 8}};

    /// Clockwise quarter turns, in degrees.
    public static final List<Integer> TURNS = List.of(0, 90, 180, 270);

    private final PackOutput.PathProvider models;

    public RfilmTemplateModelProvider(FabricPackOutput output) {
        this.models = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "models");
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        List<CompletableFuture<?>> futures = new ArrayList<>();
        futures.add(save(cache, PANEL_ITEM, panelItem()));
        futures.add(save(cache, RTV_LARGE_ITEM, LargeTvTemplates.item()));
        for (LargeTvTemplates.Edges edges : LargeTvTemplates.Edges.used()) {
            for (int strip = 1; strip <= (edges.equals(LargeTvTemplates.Edges.NONE) ? 1 : LargeTvTemplates.VARIANTS); strip++) {
                futures.add(save(cache, LargeTvTemplates.templateName(edges, strip), LargeTvTemplates.cell(edges, strip)));
            }
        }
        futures.add(save(cache, SPEAKER_SMALL, speakerSmall()));
        for (SpeakerCell cell : SpeakerCell.USED) {
            futures.add(save(cache, cell.templateName(), speakerCell(cell)));
        }
        // Seen from the front (north) the viewer's right is -X (west).
        for (int turn : TURNS) {
            futures.add(save(cache, turnedName(PANEL_BASE, turn), panelBase(turn)));
            futures.add(save(cache, turnedName(PANEL_BACK, turn), panelBack(turn)));
            futures.add(save(cache, turnedName(PANEL_EDGE_UP, turn), panelEdge(0, 15, 16, 16, turn)));
            futures.add(save(cache, turnedName(PANEL_EDGE_DOWN, turn), panelEdge(0, 0, 16, 1, turn)));
            futures.add(save(cache, turnedName(PANEL_EDGE_LEFT, turn), panelEdge(15, 0, 16, 16, turn)));
            futures.add(save(cache, turnedName(PANEL_EDGE_RIGHT, turn), panelEdge(0, 0, 1, 16, turn)));
        }
        futures.add(save(cache, TECHNICOLOR_TORCH, standingTorch(true)));
        futures.add(save(cache, TECHNICOLOR_TORCH_UNLIT, standingTorch(false)));
        futures.add(save(cache, TECHNICOLOR_WALL_TORCH, wallTorch(true)));
        futures.add(save(cache, TECHNICOLOR_WALL_TORCH_UNLIT, wallTorch(false)));
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<?> save(CachedOutput cache, String name, JsonObject model) {
        return DataProvider.saveStable(cache, model, models.json(Rfilm.id("block/" + name)));
    }

    /// Which outer faces a speaker cell shows: faces against another cell of the same speaker are left out, since
    /// speakers don't occlude and would otherwise render them. Left and right are as seen from the front.
    public record SpeakerCell(boolean left, boolean right, boolean top, boolean bottom) {
        public static final List<SpeakerCell> USED = List.of(
            new SpeakerCell(true, false, false, true),
            new SpeakerCell(true, false, false, false),
            new SpeakerCell(true, false, true, false),
            new SpeakerCell(false, true, false, true),
            new SpeakerCell(false, true, false, false),
            new SpeakerCell(false, true, true, false),
            new SpeakerCell(true, true, false, true),
            new SpeakerCell(true, true, true, false));

        public String templateName() {
            return "template_speaker_cell" + (left ? "_left" : "") + (right ? "_right" : "") + (top ? "_top" : "") + (bottom ? "_bottom" : "");
        }
    }

    // Up and down faces are turned 180 degrees so a texture's left edge is on the left as seen from the front, which is
    // how the art for two-wide speakers is split.
    private static JsonObject speakerSmall() {
        JsonObject faces = new JsonObject();
        faces.add("north", face("#front", 2, 0, 14, 16, "north"));
        faces.add("south", face("#back", 2, 0, 14, 16, "south"));
        faces.add("east", face("#side", 0, 0, 16, 16, "east"));
        faces.add("west", face("#side", 0, 0, 16, 16, "west"));
        faces.add("up", rotated(face("#top", 2, 0, 14, 16, "up")));
        faces.add("down", rotated(face("#bottom", 2, 0, 14, 16, "down")));
        return speakerModel(element(2, 0, 0, 14, 16, 16, faces));
    }

    private static JsonObject speakerCell(SpeakerCell cell) {
        JsonObject faces = new JsonObject();
        faces.add("north", face("#front", 0, 0, 16, 16, "north"));
        faces.add("south", face("#back", 0, 0, 16, 16, "south"));
        // Seen from the front (north) the viewer's left is +X (east).
        if (cell.left()) {
            faces.add("east", face("#left", 0, 0, 16, 16, "east"));
        }
        if (cell.right()) {
            faces.add("west", face("#right", 0, 0, 16, 16, "west"));
        }
        if (cell.top()) {
            faces.add("up", rotated(face("#top", 0, 0, 16, 16, "up")));
        }
        if (cell.bottom()) {
            faces.add("down", rotated(face("#bottom", 0, 0, 16, 16, "down")));
        }
        return speakerModel(element(0, 0, 0, 16, 16, 16, faces));
    }

    private static JsonObject speakerModel(JsonObject element) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#front");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        elements.add(element);
        model.add("elements", elements);
        return model;
    }

    private static JsonObject rotated(JsonObject face) {
        face.addProperty("rotation", 180);
        return face;
    }

    /// The name of the template that shows its art turned clockwise by `turn` degrees. Blockstates can only turn whole
    /// models, which would turn the shape too.
    public static String turnedName(String template, int turn) {
        return template + "_r" + turn;
    }

    private static JsonObject panelBase(int turn) {
        JsonObject faces = new JsonObject();
        faces.add("north", face("#front", 0, 0, 16, 16, null));
        faces.add("east", turnedFace("#side", 14, 0, 16, 16, turn, "east"));
        faces.add("west", turnedFace("#side", 0, 0, 2, 16, turn, "west"));
        faces.add("up", turnedFace("#side", 0, 14, 16, 16, turn, "up"));
        faces.add("down", turnedFace("#side", 0, 0, 16, 2, turn, "down"));
        return panelPart("#side", faces);
    }

    private static JsonObject panelBack(int turn) {
        JsonObject faces = new JsonObject();
        faces.add("south", turnedFace("#back", 0, 0, 16, 16, turn, "south"));
        return panelPart("#back", faces);
    }

    /// A single panel with its whole frame, which is a multipart when placed.
    private static JsonObject panelItem() {
        JsonObject model = panelBase(0);
        JsonArray elements = model.getAsJsonArray("elements");
        for (JsonObject part : List.of(panelBack(0), panelEdge(0, 15, 16, 16, 0), panelEdge(0, 0, 16, 1, 0),
            panelEdge(15, 0, 16, 16, 0), panelEdge(0, 0, 1, 16, 0))) {
            elements.addAll(part.getAsJsonArray("elements"));
        }
        return model;
    }

    private static JsonObject panelPart(String particle, JsonObject faces) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", particle);
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        elements.add(element(0, 0, 14, 16, 16, 16, faces));
        model.add("elements", elements);
        return model;
    }

    /// Edges that meet in a corner overlap there, which only goes unnoticed while they use the same texture and turn.
    private static JsonObject panelEdge(double x0, double y0, double x1, double y1, int turn) {
        JsonObject model = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#side");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        JsonObject faces = new JsonObject();
        // Front face UVs are mirrored horizontally (u = 16 - x) as on any north face.
        faces.add("north", turnedFace("#side", 16 - x1, 16 - y1, 16 - x0, 16 - y0, turn, null));
        double front = 16 - 2;
        elements.add(element(x0, y0, front - 0.02, x1, y1, front, faces));
        model.add("elements", elements);
        return model;
    }

    /// The vanilla redstone torch shape, with its stick element split where the flame starts. The flame's bottom row sits
    /// level with the halo's floor, so the stick must stop below it or it shows through the halo. Lit torches have the
    /// vanilla halo around the flame and are shaded as if lit from above, as vanilla lit torches are.
    private static JsonObject standingTorch(boolean lit) {
        JsonObject model = torchModel();
        JsonArray elements = new JsonArray();
        JsonObject stick = new JsonObject();
        stick.add("down", face(STICK, 7, 13, 9, 15, "down"));
        addSides(stick, STICK, new double[]{7, 9, 9, 16}, -1);
        elements.add(torchElement(element(7, 0, 7, 9, 7, 9, stick), lit, null));
        JsonObject flame = new JsonObject();
        flame.add("up", tinted(face(FLAME, 7, 6, 9, 8, null)));
        addSides(flame, FLAME, new double[]{7, 6, 9, 9}, FLAME_TINT);
        elements.add(torchElement(element(7, 7, 7, 9, 10, 9, flame), lit, null));
        if (lit) {
            elements.add(halo(element(6.5, 7.5, 6.5, 9.5, 7.5, 9.5, single("up", HALO_UVS[0])), null));
            elements.add(halo(element(6.5, 10.5, 6.5, 9.5, 10.5, 9.5, single("down", HALO_UVS[1])), null));
            elements.add(halo(element(6.5, 7.5, 6.5, 9.5, 10.5, 6.5, single("south", HALO_UVS[2])), null));
            elements.add(halo(element(9.5, 7.5, 6.5, 9.5, 10.5, 9.5, single("west", HALO_UVS[3])), null));
            elements.add(halo(element(6.5, 7.5, 9.5, 9.5, 10.5, 9.5, single("north", HALO_UVS[4])), null));
            elements.add(halo(element(6.5, 7.5, 6.5, 6.5, 10.5, 9.5, single("east", HALO_UVS[5])), null));
        }
        model.add("elements", elements);
        return model;
    }

    /// Leaning against a wall to the west; the blockstate rotates it.
    private static JsonObject wallTorch(boolean lit) {
        JsonObject model = torchModel();
        JsonObject rotation = new JsonObject();
        rotation.add("origin", vec(0, 3.5, 8));
        rotation.addProperty("axis", "z");
        rotation.addProperty("angle", -22.5);
        JsonArray elements = new JsonArray();
        JsonObject stick = new JsonObject();
        stick.add("down", face(STICK, 7, 13, 9, 15, null));
        addSides(stick, STICK, new double[]{7, 9, 9, 16}, -1);
        elements.add(torchElement(element(-1, 3.5, 7, 1, 10.5, 9, stick), lit, rotation));
        JsonObject flame = new JsonObject();
        flame.add("up", tinted(face(FLAME, 7, 6, 9, 8, null)));
        addSides(flame, FLAME, new double[]{7, 6, 9, 9}, FLAME_TINT);
        elements.add(torchElement(element(-1, 10.5, 7, 1, 13.5, 9, flame), lit, rotation));
        if (lit) {
            elements.add(halo(element(-1.5, 8, 6.5, 1.5, 11, 9.5, single("up", HALO_UVS[0])), rotation));
            elements.add(halo(element(-1.5, 14, 6.5, 1.5, 17, 9.5, single("down", HALO_UVS[1])), rotation));
            elements.add(halo(element(-1.5, 11, 3.5, 1.5, 14, 6.5, single("south", HALO_UVS[2])), rotation));
            elements.add(halo(element(1.5, 11, 6.5, 4.5, 14, 9.5, single("west", HALO_UVS[3])), rotation));
            elements.add(halo(element(-1.5, 11, 9.5, 1.5, 14, 12.5, single("north", HALO_UVS[4])), rotation));
            elements.add(halo(element(-4.5, 11, 6.5, -1.5, 14, 9.5, single("east", HALO_UVS[5])), rotation));
        }
        model.add("elements", elements);
        return model;
    }

    private static JsonObject torchModel() {
        JsonObject model = new JsonObject();
        model.addProperty("ambientocclusion", false);
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", STICK);
        model.add("textures", textures);
        return model;
    }

    private static void addSides(JsonObject faces, String texture, double[] uv, int tint) {
        for (String side : new String[]{"north", "east", "south", "west"}) {
            JsonObject f = face(texture, uv[0], uv[1], uv[2], uv[3], null);
            faces.add(side, tint >= 0 ? tinted(f) : f);
        }
    }

    private static JsonObject single(String side, double[] uv) {
        JsonObject faces = new JsonObject();
        faces.add(side, tinted(face(FLAME, uv[0], uv[1], uv[2], uv[3], null)));
        return faces;
    }

    private static JsonObject tinted(JsonObject face) {
        face.addProperty("tintindex", FLAME_TINT);
        return face;
    }

    private static JsonObject halo(JsonObject element, @Nullable JsonObject rotation) {
        return torchElement(element, true, rotation);
    }

    private static JsonObject torchElement(JsonObject element, boolean lit, @Nullable JsonObject rotation) {
        if (rotation != null) {
            element.add("rotation", rotation.deepCopy());
        }
        if (lit) {
            element.addProperty("shade_direction_override", "up");
        }
        return element;
    }

    static JsonObject element(double x0, double y0, double z0, double x1, double y1, double z1, JsonObject faces) {
        JsonObject e = new JsonObject();
        e.add("from", vec(x0, y0, z0));
        e.add("to", vec(x1, y1, z1));
        e.add("faces", faces);
        return e;
    }

    private static JsonArray vec(double x, double y, double z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    /// Shows the part of the texture that ends up at the given place when the whole texture is turned clockwise.
    static JsonObject turnedFace(String texture, double x0, double y0, double x1, double y1, int turn, @Nullable String cullface) {
        JsonObject face = switch (turn) {
            case 0 -> face(texture, x0, y0, x1, y1, cullface);
            case 90 -> face(texture, y0, 16 - x1, y1, 16 - x0, cullface);
            case 180 -> face(texture, 16 - x1, 16 - y1, 16 - x0, 16 - y0, cullface);
            case 270 -> face(texture, 16 - y1, x0, 16 - y0, x1, cullface);
            default -> throw new IllegalArgumentException("Not a quarter turn: " + turn);
        };
        if (turn != 0) {
            face.addProperty("rotation", turn);
        }
        return face;
    }

    static JsonObject face(String texture, double u0, double v0, double u1, double v1, @Nullable String cullface) {
        JsonObject f = new JsonObject();
        JsonArray uv = new JsonArray();
        uv.add(u0);
        uv.add(v0);
        uv.add(u1);
        uv.add(v1);
        f.add("uv", uv);
        f.addProperty("texture", texture);
        if (cullface != null) {
            f.addProperty("cullface", cullface);
        }
        return f;
    }

    @Override
    public String getName() {
        return "rfilm template models";
    }
}
