package dev.rfilm.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rfilm.client.datagen.WholeModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WholeModelTest {
    private static WholeModel box(int width, int height, int textureSize, String extra) {
        int right = 16 * ((width - 1) / 2 + 1) - 16 * width;
        String json = """
            {"textures": {"t": "rfilm:block/t"}, "elements": [{"from": [%d, 0, 12], "to": [%d, %d, 14]%s, "faces": {
            "north": {"texture": "#t"}, "south": {"texture": "#t"}, "east": {"texture": "#t"},
            "west": {"texture": "#t"}, "up": {"texture": "#t"}, "down": {"texture": "#t"}}}]}
            """.formatted(right, right + 16 * width, 16 * height, extra);
        return new WholeModel(JsonParser.parseString(json).getAsJsonObject(), width, height, _ -> textureSize);
    }

    @ParameterizedTest
    @CsvSource({"3, 2, 64, false", "3, 2, 64, true", "6, 4, 128, false", "6, 4, 128, true", "2, 3, 128, false"})
    void everyFrontPixelIsShownOnceInPlace(int width, int height, int size, boolean portrait) {
        WholeModel whole = box(width, height, size, "");
        Map<String, Integer> shown = new HashMap<>();
        for (int x = 0; x < (portrait ? height : width); x++) {
            for (int y = 0; y < (portrait ? width : height); y++) {
                for (JsonElement json : whole.cell(portrait, x, y).getAsJsonArray("elements")) {
                    JsonObject element = json.getAsJsonObject();
                    for (String corner : new String[]{"from", "to"}) {
                        for (JsonElement value : element.getAsJsonArray(corner)) {
                            assertTrue(value.getAsDouble() >= 0 && value.getAsDouble() <= 16, "outside its cell");
                        }
                    }
                    JsonObject front = element.getAsJsonObject("faces").getAsJsonObject("north");
                    double scale = size / 16.0;
                    int u = (int) (front.getAsJsonArray("uv").get(0).getAsDouble() * scale);
                    int v = (int) (front.getAsJsonArray("uv").get(1).getAsDouble() * scale);
                    // Turned clockwise, the left end is on top.
                    assertEquals(portrait ? (width - 1 - y) * 16 : x * 16, u);
                    assertEquals(portrait ? (height - 1 - x) * 16 : (height - 1 - y) * 16, v);
                    assertEquals(portrait, front.has("rotation"));
                    shown.merge(u + "," + v, 1, Integer::sum);
                }
            }
        }
        assertEquals(width * height, shown.size());
    }

    @Test
    void innerFacesAreLeftOut() {
        JsonObject middle = box(3, 2, 64, "").cell(false, 1, 0).getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
        assertEquals(Set.of("down", "north", "south"), middle.keySet());
        assertEquals("down", middle.getAsJsonObject("down").get("cullface").getAsString());
    }

    @Test
    void piecesWithoutFacesAreDropped() {
        JsonObject json = JsonParser.parseString("""
            {"textures": {"t": "rfilm:block/t"}, "elements": [
            {"from": [-16, 0, 12], "to": [32, 32, 14], "faces": {"east": {"texture": "#t"}}}]}
            """).getAsJsonObject();
        WholeModel whole = new WholeModel(json, 3, 2, _ -> 64);
        assertEquals(1, whole.cell(false, 0, 0).getAsJsonArray("elements").size());
        assertEquals(0, whole.cell(false, 1, 0).getAsJsonArray("elements").size());
    }

    @Test
    void smallTexturesRepeatInEveryCell() {
        WholeModel whole = box(3, 2, 16, "");
        for (int x = 0; x < 3; x++) {
            assertEquals("[0.0,0.0,16.0,16.0]", whole.cell(false, x, 1).getAsJsonArray("elements").get(0).getAsJsonObject()
                .getAsJsonObject("faces").getAsJsonObject("north").getAsJsonArray("uv").toString());
        }
    }

    @Test
    void turnedBoxesStayInOneCell() {
        WholeModel whole = box(3, 2, 64, ", \"rotation\": {\"axis\": \"x\", \"angle\": 22.5, \"origin\": [8, 16, 13]}");
        int found = 0;
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 2; y++) {
                found += whole.cell(false, x, y).getAsJsonArray("elements").size();
            }
        }
        assertEquals(1, found);
    }

    @ParameterizedTest
    @CsvSource({"3, 2, 64", "6, 4, 128", "2, 3, 128"})
    void theItemIsTheWholeThingInOneBlock(int width, int height, int size) {
        double[] low = {16, 16};
        double[] high = {0, 0};
        double area = 0;
        for (JsonElement json : box(width, height, size, "").item().getAsJsonArray("elements")) {
            JsonObject element = json.getAsJsonObject();
            double[] length = new double[2];
            for (int i = 0; i < 2; i++) {
                double from = element.getAsJsonArray("from").get(i).getAsDouble();
                double to = element.getAsJsonArray("to").get(i).getAsDouble();
                low[i] = Math.min(low[i], from);
                high[i] = Math.max(high[i], to);
                length[i] = to - from;
            }
            area += length[0] * length[1];
        }
        double scale = 16.0 / Math.max(width, height);
        assertArrayEquals(new double[]{8 - width * scale / 2, 8 - height * scale / 2}, low, 1e-6);
        assertArrayEquals(new double[]{8 + width * scale / 2, 8 + height * scale / 2}, high, 1e-6);
        assertEquals(width * height * scale * scale, area, 1e-6, "cells overlap or leave gaps");
    }

    @Test
    void tooSmallTextureIsReported() {
        assertThrows(IllegalStateException.class, () -> box(6, 4, 64, "").cell(false, 0, 0));
    }
}
