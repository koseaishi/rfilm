package dev.rfilm.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.rfilm.client.datagen.LargeTvModel;
import dev.rfilm.client.datagen.LargeTvModel.Edges;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LargeTvModelTest {
    private static final int WIDTH = 6;
    private static final int HEIGHT = 4;

    /// Which texture and texture pixel each pixel of a cell's back shows, indexed [column][row] as seen from behind.
    private static String[][] back(Edges edges, int variant) {
        String[][] pixels = new String[16][16];
        double[][] depths = new double[16][16];
        for (JsonElement json : LargeTvModel.cell(edges, variant).getAsJsonArray("elements")) {
            JsonObject element = json.getAsJsonObject();
            JsonObject face = element.getAsJsonObject("faces").getAsJsonObject("south");
            if (face == null) {
                continue;
            }
            JsonArray from = element.getAsJsonArray("from");
            JsonArray to = element.getAsJsonArray("to");
            JsonArray uv = face.getAsJsonArray("uv");
            int left = from.get(0).getAsInt();
            int top = 16 - to.get(1).getAsInt();
            boolean turned = face.has("rotation");
            for (int x = left; x < to.get(0).getAsInt(); x++) {
                for (int y = top; y < 16 - from.get(1).getAsInt(); y++) {
                    double depth = to.get(2).getAsDouble();
                    assertNotEquals(depths[x][y], depth, "two faces at the same depth at " + x + "," + y);
                    if (depth < depths[x][y]) {
                        continue;
                    }
                    depths[x][y] = depth;
                    int u = turned ? uv.get(2).getAsInt() - 1 - (y - top) : uv.get(0).getAsInt() + x - left;
                    int v = uv.get(1).getAsInt() + (turned ? x - left : y - top);
                    pixels[x][y] = face.get("texture").getAsString() + " " + u + "," + v;
                }
            }
        }
        return pixels;
    }

    @Test
    void theBackIsCompleteAndDarkAlongEveryOuterEdge() {
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                Edges edges = Edges.of(x, y, WIDTH, HEIGHT);
                String[][] pixels = back(edges, 1);
                for (int i = 0; i < 16; i++) {
                    for (int j = 0; j < 16; j++) {
                        assertNotNull(pixels[i][j], "hole at " + i + "," + j + " in " + edges);
                    }
                    // The outermost column of the edge art is the dark one. From behind, left and right are swapped.
                    if (edges.right()) {
                        assertTrue(isDark(pixels[0][i]), "left column of " + edges);
                    }
                    if (edges.left()) {
                        assertTrue(isDark(pixels[15][i]), "right column of " + edges);
                    }
                    if (edges.top()) {
                        assertTrue(isDark(pixels[i][0]), "top row of " + edges);
                    }
                    if (edges.bottom()) {
                        assertTrue(isDark(pixels[i][15]), "bottom row of " + edges);
                    }
                }
            }
        }
        String[][] middle = back(new Edges(false, false, false, false), 1);
        assertEquals("#back 0,0", middle[0][0]);
        assertEquals("#back 15,15", middle[15][15]);
    }

    private static boolean isDark(String pixel) {
        return pixel.startsWith("#back_left 0,") || pixel.startsWith("#back_right 15,");
    }

    @Test
    void variantsUseTheirOwnArtAndStrip() {
        Set<String> backs = new HashSet<>();
        Set<String> strips = new HashSet<>();
        for (int variant = 1; variant <= LargeTvModel.VARIANTS; variant++) {
            JsonObject cell = LargeTvModel.cell(new Edges(true, false, true, false), variant);
            backs.add(cell.getAsJsonObject("textures").get("back").getAsString());
            JsonObject faces = cell.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
            assertEquals(Set.of("north", "east", "up"), faces.keySet());
            strips.add(faces.getAsJsonObject("east").get("uv").toString());
            assertNotEquals(faces.getAsJsonObject("east").get("uv"), faces.getAsJsonObject("up").get("uv"));
        }
        assertEquals(LargeTvModel.VARIANTS, backs.size());
        assertEquals(LargeTvModel.VARIANTS, strips.size());
    }
}
