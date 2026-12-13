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

/// Generates the parent "template" block models that carry rfilm's custom geometry (thin slabs and the projector
/// body). The concrete block models created by [RfilmModelProvider] only fill in their textures.
///
/// All templates face north: the front face is the north face and slabs sit against the south side of the cell.
public class RfilmTemplateModelProvider implements DataProvider {
    public static final String SLAB_RTV = "template_slab_4";
    public static final String SLAB_PANEL = "template_slab_2";
    public static final String SLAB_SPEAKER = "template_slab_8";
    public static final String PROJECTOR = "template_projector";
    /// Bezel strips drawn over a panel's front edge where it does not join another panel of the same screen.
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
        futures.add(save(cache, SLAB_RTV, slab(4)));
        futures.add(save(cache, SLAB_PANEL, slab(2)));
        futures.add(save(cache, SLAB_SPEAKER, slab(8)));
        futures.add(save(cache, PROJECTOR, projector()));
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

    /// A 1 pixel bezel strip lying just in front of the panel's front face (x/y in model pixels).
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

    private static JsonObject projector() {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#side");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();

        JsonObject body = new JsonObject();
        body.add("north", face("#front", 2, 9, 14, 16, "north"));
        body.add("south", face("#side", 2, 9, 14, 16, "south"));
        body.add("east", face("#side", 2, 9, 14, 16, "east"));
        body.add("west", face("#side", 2, 9, 14, 16, "west"));
        body.add("up", face("#top", 2, 2, 14, 14, null));
        body.add("down", face("#side", 2, 2, 14, 14, "down"));
        elements.add(element(2, 0, 2, 14, 7, 14, body));

        JsonObject lens = new JsonObject();
        lens.add("north", face("#lens", 0, 0, 16, 16, null));
        lens.add("east", face("#side", 0, 0, 1, 4, null));
        lens.add("west", face("#side", 0, 0, 1, 4, null));
        lens.add("up", face("#side", 0, 0, 4, 1, null));
        lens.add("down", face("#side", 0, 0, 4, 1, null));
        elements.add(element(6, 1.5, 1, 10, 5.5, 2, lens));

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
