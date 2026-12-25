package dev.rfilm.client.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashSet;
import java.util.Set;

/// Templates for one cell of the large TV. Which edges of the TV the cell is on decides where its back gets darker. The
/// models using them pick the art, so the blockstate can choose a random variant per cell.
///
/// The back art comes in threes: `back_N`, and the same art with a dark left or right edge. The top and bottom edges are
/// the right and left art turned by a quarter, so no separate art is needed for them or for the corners.
public final class LargeTvTemplates {
    public static final int VARIANTS = 4;

    /// How far the dark edges reach into the art, in pixels.
    private static final int EDGE = 4;
    private static final int DEPTH = 4;
    /// Just enough to not flicker with the tile below.
    private static final double OVERLAY = 0.02;

    /// The edges of the TV a cell is on. Left and right are as seen from the front.
    public record Edges(boolean left, boolean right, boolean top, boolean bottom) {
        public static final Edges NONE = new Edges(false, false, false, false);

        public static Edges of(int x, int y, int width, int height) {
            return new Edges(x == 0, x == width - 1, y == height - 1, y == 0);
        }

        /// Every kind of cell in a TV that is at least two cells wide and high.
        public static Set<Edges> used() {
            Set<Edges> result = new LinkedHashSet<>();
            for (int x = 0; x < 3; x++) {
                for (int y = 0; y < 3; y++) {
                    result.add(of(x, y, 3, 3));
                }
            }
            return result;
        }

        public String suffix() {
            String name = (left ? "_left" : "") + (right ? "_right" : "") + (top ? "_top" : "") + (bottom ? "_bottom" : "");
            return name.isEmpty() ? "_middle" : name;
        }
    }

    private LargeTvTemplates() {
    }

    /// The side art holds [#VARIANTS] strips. A texture slot can't pick one of them, so each strip needs its own template.
    /// Cells inside the TV show no sides.
    public static String templateName(Edges edges, int strip) {
        return "template_rtv_large" + edges.suffix() + (edges.equals(Edges.NONE) ? "" : "_strip" + strip);
    }

    public static JsonObject cell(Edges edges, int strip) {
        JsonArray elements = new JsonArray();
        elements.add(body(edges, strip));
        back(elements, edges);
        return model(elements);
    }

    /// A single block with all four sides, for the item.
    public static JsonObject item() {
        JsonArray elements = new JsonArray();
        elements.add(body(new Edges(true, true, true, true), 1));
        elements.add(backPiece("#back", 0, 0, 16, 16, 0));
        return model(elements);
    }

    private static JsonObject model(JsonArray elements) {
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#back");
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/block");
        model.add("textures", textures);
        model.add("elements", elements);
        return model;
    }

    /// The front and the TV's outer sides. Faces against other cells of the TV are left out.
    private static JsonObject body(Edges edges, int strip) {
        JsonObject faces = new JsonObject();
        faces.add("north", RfilmTemplateModelProvider.face("#front", 0, 0, 16, 16, null));
        // The side art holds four upright strips, each as wide as the TV is deep. Corners use two different ones.
        int upright = DEPTH * (strip - 1);
        int lying = DEPTH * (strip % VARIANTS);
        // Seen from the front (north) the viewer's left is +X (east).
        if (edges.left()) {
            faces.add("east", RfilmTemplateModelProvider.face("#side", upright, 0, upright + DEPTH, 16, "east"));
        }
        if (edges.right()) {
            faces.add("west", RfilmTemplateModelProvider.face("#side", upright, 0, upright + DEPTH, 16, "west"));
        }
        if (edges.top()) {
            faces.add("up", turned(RfilmTemplateModelProvider.face("#side", lying, 0, lying + DEPTH, 16, "up"), 90));
        }
        if (edges.bottom()) {
            faces.add("down", turned(RfilmTemplateModelProvider.face("#side", lying, 0, lying + DEPTH, 16, "down"), 90));
        }
        return RfilmTemplateModelProvider.element(0, 0, 16 - DEPTH, 16, 16, 16, faces);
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
            ? RfilmTemplateModelProvider.face(texture, x0, y0, x1, y1, "south")
            : turned(RfilmTemplateModelProvider.face(texture, 16 - y1, x0, 16 - y0, x1, "south"), rotation));
        return RfilmTemplateModelProvider.element(x0, 16 - y1, 16 - DEPTH, x1, 16 - y0, 16, faces);
    }

    private static JsonObject turned(JsonObject face, int rotation) {
        face.addProperty("rotation", rotation);
        return face;
    }
}
