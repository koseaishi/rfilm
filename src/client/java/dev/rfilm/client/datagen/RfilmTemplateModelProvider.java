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
    public static final String SLAB_PANEL = "template_slab_2";
    public static final String SPEAKER_SMALL = "template_speaker_small";
    public static final String PANEL_EDGE_UP = "template_panel_edge_up";
    public static final String PANEL_EDGE_DOWN = "template_panel_edge_down";
    public static final String PANEL_EDGE_LEFT = "template_panel_edge_left";
    public static final String PANEL_EDGE_RIGHT = "template_panel_edge_right";

    private final PackOutput.PathProvider models;

    public RfilmTemplateModelProvider(FabricPackOutput output) {
        this.models = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "models");
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        List<CompletableFuture<?>> futures = new ArrayList<>();
        futures.add(save(cache, SLAB_PANEL, slab(2)));
        futures.add(save(cache, SPEAKER_SMALL, speakerSmall()));
        for (SpeakerCell cell : SpeakerCell.USED) {
            futures.add(save(cache, cell.templateName(), speakerCell(cell)));
        }
        // Seen from the front (north) the viewer's right is -X (west).
        futures.add(save(cache, PANEL_EDGE_UP, panelEdge(0, 15, 16, 16)));
        futures.add(save(cache, PANEL_EDGE_DOWN, panelEdge(0, 0, 16, 1)));
        futures.add(save(cache, PANEL_EDGE_LEFT, panelEdge(15, 0, 16, 16)));
        futures.add(save(cache, PANEL_EDGE_RIGHT, panelEdge(0, 0, 1, 16)));
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<?> save(CachedOutput cache, String name, JsonObject model) {
        return DataProvider.saveStable(cache, model, models.json(Rfilm.id("block/" + name)));
    }

    private static JsonObject slab(int depth) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#side");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        JsonObject faces = new JsonObject();
        faces.add("north", face("#front", 0, 0, 16, 16, null));
        faces.add("south", face("#back", 0, 0, 16, 16, "south"));
        faces.add("east", face("#side", 16 - depth, 0, 16, 16, "east"));
        faces.add("west", face("#side", 0, 0, depth, 16, "west"));
        faces.add("up", face("#side", 0, 16 - depth, 16, 16, "up"));
        faces.add("down", face("#side", 0, 0, 16, depth, "down"));
        elements.add(element(0, 0, 16 - depth, 16, 16, 16, faces));
        model.add("elements", elements);
        return model;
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

    private static JsonObject panelEdge(double x0, double y0, double x1, double y1) {
        JsonObject model = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#side");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        JsonObject faces = new JsonObject();
        // Front face UVs are mirrored horizontally (u = 16 - x) as on any north face.
        faces.add("north", face("#side", 16 - x1, 16 - y1, 16 - x0, 16 - y0, null));
        double front = 16 - 2;
        elements.add(element(x0, y0, front - 0.02, x1, y1, front, faces));
        model.add("elements", elements);
        return model;
    }

    private static JsonObject element(double x0, double y0, double z0, double x1, double y1, double z1, JsonObject faces) {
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

    private static JsonObject face(String texture, double u0, double v0, double u1, double v1, @Nullable String cullface) {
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
