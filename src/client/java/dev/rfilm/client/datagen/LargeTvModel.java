package dev.rfilm.client.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.rfilm.Rfilm;
import org.jspecify.annotations.Nullable;

/// Models for one cell of the large TV. Which edges of the TV the cell is on decides where its back gets darker, and
/// the variant picks the art, so the blockstate can choose a random variant per cell.
///
/// The back art comes in threes: `back_N`, and the same art with a dark left or right edge. The top and bottom edges are
/// the right and left art turned by a quarter, so no separate art is needed for them or for the corners.
public final class LargeTvModel {
    public static final int VARIANTS = 4;

    /// How far the dark edges reach into the art, in pixels.
    private static final int EDGE = 4;
    private static final int DEPTH = 4;
    /// Just enough to not flicker with the tile below.
    private static final double OVERLAY = 0.02;

    /// The edges of the TV a cell is on. Left and right are as seen from the front.
    public record Edges(boolean left, boolean right, boolean top, boolean bottom) {
        public static Edges of(int x, int y, int width, int height) {
            return new Edges(x == 0, x == width - 1, y == height - 1, y == 0);
        }

        public String suffix() {
            String name = (left ? "_left" : "") + (right ? "_right" : "") + (top ? "_top" : "") + (bottom ? "_bottom" : "");
            return name.isEmpty() ? "_middle" : name;
        }
    }

    private LargeTvModel() {
    }

    public static JsonObject cell(Edges edges, int variant) {
        JsonArray elements = new JsonArray();
        elements.add(body(edges, variant));
        back(elements, edges);
        return model(elements, variant);
    }

    /// A single block with all four sides, for the item.
    public static JsonObject item() {
        JsonArray elements = new JsonArray();
        elements.add(body(new Edges(true, true, true, true), 1));
        elements.add(backPiece("#back", 0, 0, 16, 16, 0));
        return model(elements, 1);
    }

    private static JsonObject model(JsonArray elements, int variant) {
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#back");
        textures.addProperty("front", texture("rtv_large_front"));
        textures.addProperty("side", texture("rtv_large_side"));
        textures.addProperty("back", texture("rtv_large_back_" + variant));
        textures.addProperty("back_left", texture("rtv_large_back_left_" + variant));
        textures.addProperty("back_right", texture("rtv_large_back_right_" + variant));
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        model.add("textures", textures);
        model.add("elements", elements);
        return model;
    }

    private static String texture(String name) {
        return Rfilm.id("block/" + name).toString();
    }

    /// The front and the TV's outer sides. Faces against other cells of the TV are left out.
    private static JsonObject body(Edges edges, int variant) {
        JsonObject faces = new JsonObject();
        faces.add("north", face("#front", 0, 0, 16, 16, 0, null));
        // The side art holds four upright strips, each as wide as the TV is deep. Corners use two different ones.
        int upright = DEPTH * (variant - 1);
        int lying = DEPTH * (variant % VARIANTS);
        // Seen from the front (north) the viewer's left is +X (east).
        if (edges.left()) {
            faces.add("east", face("#side", upright, 0, upright + DEPTH, 16, 0, "east"));
        }
        if (edges.right()) {
            faces.add("west", face("#side", upright, 0, upright + DEPTH, 16, 0, "west"));
        }
        if (edges.top()) {
            faces.add("up", face("#side", lying, 0, lying + DEPTH, 16, 90, "up"));
        }
        if (edges.bottom()) {
            faces.add("down", face("#side", lying, 0, lying + DEPTH, 16, 90, "down"));
        }
        return element(0, 0, 16 - DEPTH, 16, 16, 16, faces);
    }

    private static void back(JsonArray elements, Edges edges) {
        // From behind, left and right are swapped.
        String upright = edges.right() ? "#back_left" : edges.left() ? "#back_right" : "#back";
        if (!edges.top() && !edges.bottom()) {
            elements.add(backPiece(upright, 0, 0, 16, 16, 0));
            return;
        }
        String lying = edges.top() ? "#back_right" : "#back_left";
        if (!edges.left() && !edges.right()) {
            elements.add(backPiece(lying, 0, 0, 16, 16, 270));
            return;
        }
        // In a corner the two dark edges meet in a diagonal, one row of pixels at a time. The rows lie on top of a whole
        // tile instead of being cut out of it, since the background would shine through between such small pieces.
        elements.add(backPiece(upright, 0, 0, 16, 16, 0));
        for (int i = 0; i < EDGE; i++) {
            int row = edges.top() ? i : 15 - i;
            boolean darkLeft = edges.right();
            JsonObject piece = backPiece(lying, darkLeft ? i : 0, row, darkLeft ? 16 : 16 - i, row + 1, 270);
            piece.getAsJsonArray("to").set(2, new JsonPrimitive(16 + OVERLAY));
            elements.add(piece);
        }
    }

    /// Part of the back, in pixels from the top left as seen from behind. A `rotation` of 270 turns the art
    /// counterclockwise, which puts its right edge on top.
    private static JsonObject backPiece(String texture, int x0, int y0, int x1, int y1, int rotation) {
        JsonObject faces = new JsonObject();
        faces.add("south", rotation == 0
            ? face(texture, x0, y0, x1, y1, 0, "south")
            : face(texture, 16 - y1, x0, 16 - y0, x1, rotation, "south"));
        return element(x0, 16 - y1, 16 - DEPTH, x1, 16 - y0, 16, faces);
    }

    private static JsonObject element(int x0, int y0, int z0, int x1, int y1, int z1, JsonObject faces) {
        JsonObject element = new JsonObject();
        element.add("from", array(x0, y0, z0));
        element.add("to", array(x1, y1, z1));
        element.add("faces", faces);
        return element;
    }

    private static JsonObject face(String texture, int u0, int v0, int u1, int v1, int rotation, @Nullable String cullface) {
        JsonObject face = new JsonObject();
        face.add("uv", array(u0, v0, u1, v1));
        face.addProperty("texture", texture);
        if (rotation != 0) {
            face.addProperty("rotation", rotation);
        }
        if (cullface != null) {
            face.addProperty("cullface", cullface);
        }
        return face;
    }

    private static JsonArray array(int... values) {
        JsonArray array = new JsonArray();
        for (int value : values) {
            array.add(value);
        }
        return array;
    }
}
