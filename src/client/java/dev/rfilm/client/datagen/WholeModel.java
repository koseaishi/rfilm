package dev.rfilm.client.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.ToIntFunction;
import javax.imageio.ImageIO;

/// A hand-made model of a whole multiblock (`<block>_whole.json`), cut into one model per cell. Minecraft draws a model
/// in every cell, so the whole model can't be used directly; it is only a source for datagen and isn't shipped.
///
/// The cell that gets clicked when placing the block is at 0-16, and the others continue from there. The Slapdash Pixel
/// Editor previews whole models with the same UV rules, so changes here have to be made there too.
public final class WholeModel {
    public static final String HAND_MADE_PROPERTY = "rfilm.datagen.handMadeAssets";

    private final JsonObject model;
    private final int width;
    private final int height;
    private final ToIntFunction<String> textureSize;

    public WholeModel(JsonObject model, int width, int height, ToIntFunction<String> textureSize) {
        this.model = model;
        this.width = width;
        this.height = height;
        this.textureSize = textureSize;
    }

    public static @Nullable WholeModel find(String block, int width, int height) {
        String assets = System.getProperty(HAND_MADE_PROPERTY);
        return assets == null ? null : read(Path.of(assets), block, width, height);
    }

    public static @Nullable WholeModel read(Path assets, String block, int width, int height) {
        Path file = assets.resolve("models/block/" + block + "_whole.json");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            return new WholeModel(json, width, height, id -> sizeOf(assets, id));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int sizeOf(Path assets, String id) {
        Path file = assets.resolve("textures/" + id.substring(id.indexOf(':') + 1) + ".png");
        if (!Files.isRegularFile(file)) {
            return 16;
        }
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            return image.getWidth();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /// The model of the cell `x` to the viewer's right and `y` up. In portrait the whole thing is turned clockwise.
    public JsonObject cell(boolean portrait, int x, int y) {
        JsonArray elements = portrait ? turned(cellElements(width - 1 - y, x)) : cellElements(x, y);
        JsonObject result = new JsonObject();
        result.addProperty("parent", "minecraft:block/block");
        result.add("textures", model.getAsJsonObject("textures").deepCopy());
        result.add("elements", elements);
        return result;
    }

    /// The whole thing shrunk to the size of one block, for the item.
    public JsonObject item() {
        JsonArray elements = new JsonArray();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                for (JsonElement json : cellElements(x, y)) {
                    JsonObject element = json.getAsJsonObject();
                    // Cells go to the viewer's right, which is -X.
                    double[] middle = {8 + 16 * (x - (width - 1) / 2.0), 8 + 16 * ((height - 1) / 2.0 - y), 14};
                    shrink(element.getAsJsonArray("from"), middle);
                    shrink(element.getAsJsonArray("to"), middle);
                    if (element.has("rotation")) {
                        shrink(element.getAsJsonObject("rotation").getAsJsonArray("origin"), middle);
                    }
                    for (Map.Entry<String, JsonElement> face : element.getAsJsonObject("faces").entrySet()) {
                        face.getValue().getAsJsonObject().remove("cullface");
                    }
                    elements.add(element);
                }
            }
        }
        JsonObject result = new JsonObject();
        result.addProperty("parent", "minecraft:block/block");
        result.add("textures", model.getAsJsonObject("textures").deepCopy());
        result.add("elements", elements);
        return result;
    }

    private void shrink(JsonArray point, double[] middle) {
        for (int i = 0; i < 3; i++) {
            point.set(i, new JsonPrimitive(8 + (point.get(i).getAsDouble() - middle[i]) / Math.max(width, height)));
        }
    }

    private JsonArray cellElements(int cellX, int cellY) {
        // Seen from the front (north) the viewer's left is +X (east).
        double originX = 16.0 * ((width - 1) / 2 - cellX);
        double originY = 16.0 * cellY;
        // Parts sticking out of the multiblock belong to the cells at its edge.
        double[] low = {cellX == width - 1 ? Double.NEGATIVE_INFINITY : originX, cellY == 0 ? Double.NEGATIVE_INFINITY : originY};
        double[] high = {cellX == 0 ? Double.POSITIVE_INFINITY : originX + 16, cellY == height - 1 ? Double.POSITIVE_INFINITY : originY + 16};
        JsonArray result = new JsonArray();
        for (JsonElement json : model.getAsJsonArray("elements")) {
            JsonObject element = json.getAsJsonObject();
            double[] from = vector(element.getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonArray("to"));
            double[] partFrom = from.clone();
            double[] partTo = to.clone();
            // A turned box can't be cut along the cells, so it goes to the cell its middle is in.
            boolean cut = !element.has("rotation");
            boolean inside = true;
            for (int i = 0; i < 2; i++) {
                if (cut && from[i] < to[i]) {
                    partFrom[i] = Math.max(from[i], low[i]);
                    partTo[i] = Math.min(to[i], high[i]);
                    inside &= partFrom[i] < partTo[i];
                } else {
                    double middle = (from[i] + to[i]) / 2;
                    inside &= middle >= low[i] && middle < high[i];
                }
            }
            if (!inside) {
                continue;
            }
            JsonObject faces = new JsonObject();
            for (Direction face : Direction.values()) {
                JsonObject source = element.getAsJsonObject("faces").getAsJsonObject(face.getName());
                int axis = face.getAxis().ordinal();
                boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                if (source == null || (positive ? partTo[axis] != to[axis] : partFrom[axis] != from[axis])) {
                    continue;
                }
                double[] shift = {originX, originY, 0};
                double[][] uv = partUv(source, face, from, to, partFrom, partTo, shift);
                double edge = (positive ? partTo[axis] : partFrom[axis]) - shift[axis];
                boolean outside = switch (face) {
                    case EAST -> cellX == 0;
                    case WEST -> cellX == width - 1;
                    case UP -> cellY == height - 1;
                    case DOWN -> cellY == 0;
                    default -> true;
                };
                JsonObject out = encode(uv, source.get("texture").getAsString());
                if (cut && outside && edge == (positive ? 16 : 0)) {
                    out.addProperty("cullface", face.getName());
                }
                faces.add(face.getName(), out);
            }
            // Minecraft rejects a model that has a box without faces.
            if (faces.isEmpty()) {
                continue;
            }
            JsonObject out = element.deepCopy();
            out.add("from", json(partFrom[0] - originX, partFrom[1] - originY, partFrom[2]));
            out.add("to", json(partTo[0] - originX, partTo[1] - originY, partTo[2]));
            if (!cut) {
                double[] origin = vector(element.getAsJsonObject("rotation").getAsJsonArray("origin"));
                out.getAsJsonObject("rotation").add("origin", json(origin[0] - originX, origin[1] - originY, origin[2]));
            }
            out.add("faces", faces);
            result.add(out);
        }
        return result;
    }

    private double[][] partUv(JsonObject face, Direction side, double[] from, double[] to, double[] partFrom, double[] partTo, double[] shift) {
        double[][] whole = corners(side, from, to);
        double[][] part = corners(side, partFrom, partTo);
        double[][] uv = new double[4][];
        int size = textureSize.applyAsInt(resolve(face.get("texture").getAsString()));
        if (!face.has("uv") && size <= 16) {
            // Too small for the whole thing, so it repeats in every cell like on a normal block.
            for (int i = 0; i < 4; i++) {
                double x = part[i][0] - shift[0];
                double y = part[i][1] - shift[1];
                double z = part[i][2];
                uv[i] = switch (side) {
                    case NORTH -> new double[]{16 - x, 16 - y};
                    case SOUTH -> new double[]{x, 16 - y};
                    case EAST -> new double[]{16 - z, 16 - y};
                    case WEST -> new double[]{z, 16 - y};
                    case UP -> new double[]{x, z};
                    case DOWN -> new double[]{x, 16 - z};
                };
            }
            return rotated(uv, face);
        }
        double[][] ends = new double[4][];
        if (face.has("uv")) {
            JsonArray rect = face.getAsJsonArray("uv");
            double u0 = rect.get(0).getAsDouble();
            double v0 = rect.get(1).getAsDouble();
            double u1 = rect.get(2).getAsDouble();
            double v1 = rect.get(3).getAsDouble();
            ends = new double[][]{{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        } else {
            checkSheet(side, face.get("texture").getAsString(), size);
            for (int i = 0; i < 4; i++) {
                double[] pixel = sheetPixel(side, whole[i]);
                ends[i] = new double[]{Math.clamp(pixel[0] * 16 / size, 0, 16), Math.clamp(pixel[1] * 16 / size, 0, 16)};
            }
        }
        ends = rotated(ends, face);
        for (int i = 0; i < 4; i++) {
            double across = fraction(whole[0], whole[1], part[i]);
            double down = fraction(whole[0], whole[3], part[i]);
            uv[i] = new double[2];
            for (int j = 0; j < 2; j++) {
                uv[i][j] = ends[0][j] + across * (ends[1][j] - ends[0][j]) + down * (ends[3][j] - ends[0][j]);
            }
        }
        return uv;
    }

    /// Where a point of the whole model is painted on a texture big enough to hold all of it. Front and back start at the
    /// top left. The left side, right side, top and bottom each have their own place, so they can share one texture.
    private double[] sheetPixel(Direction side, double[] p) {
        double x = 16.0 * ((width - 1) / 2 + 1) - p[0];
        double y = 16.0 * height - p[1];
        return switch (side) {
            case NORTH -> new double[]{x, y};
            case SOUTH -> new double[]{16.0 * width - x, y};
            case EAST -> new double[]{16 - p[2], y};
            case WEST -> new double[]{16 + p[2], y};
            case UP -> new double[]{x, 16.0 * height + 16 - p[2]};
            case DOWN -> new double[]{x, 16.0 * height + 16 + p[2]};
        };
    }

    private void checkSheet(Direction side, String texture, int size) {
        int needed = switch (side) {
            case NORTH, SOUTH -> 16 * Math.max(width, height);
            case EAST, WEST -> 16 * Math.max(2, height);
            case UP, DOWN -> 16 * Math.max(width, height + 2);
        };
        if (size < needed) {
            throw new IllegalStateException("Error: " + resolve(texture) + " is " + size + " pixels wide, but the " + side.getName()
                + " side needs " + needed + " (or a 16x16 texture that repeats)");
        }
    }

    private String resolve(String ref) {
        JsonObject textures = model.getAsJsonObject("textures");
        for (int i = 0; ref.startsWith("#") && i < 16; i++) {
            JsonElement next = textures.get(ref.substring(1));
            if (next == null) {
                break;
            }
            ref = next.getAsString();
        }
        return ref;
    }

    private static JsonArray turned(JsonArray elements) {
        JsonArray result = new JsonArray();
        for (JsonElement json : elements) {
            JsonObject element = json.getAsJsonObject();
            double[] from = vector(element.getAsJsonArray("from"));
            double[] to = vector(element.getAsJsonArray("to"));
            double[] newFrom = {16 - to[1], from[0], from[2]};
            double[] newTo = {16 - from[1], to[0], to[2]};
            JsonObject out = element.deepCopy();
            out.add("from", json(newFrom));
            out.add("to", json(newTo));
            if (element.has("rotation")) {
                JsonObject rotation = out.getAsJsonObject("rotation");
                double[] origin = vector(rotation.getAsJsonArray("origin"));
                rotation.add("origin", json(16 - origin[1], origin[0], origin[2]));
                String axis = rotation.get("axis").getAsString();
                if (axis.equals("x")) {
                    rotation.addProperty("axis", "y");
                } else if (axis.equals("y")) {
                    rotation.addProperty("axis", "x");
                    rotation.addProperty("angle", -rotation.get("angle").getAsDouble());
                }
            }
            JsonObject faces = new JsonObject();
            for (Direction side : Direction.values()) {
                JsonObject face = element.getAsJsonObject("faces").getAsJsonObject(side.getName());
                if (face == null) {
                    continue;
                }
                Direction newSide = turned(side);
                double[][] oldCorners = corners(side, from, to);
                double[][] newCorners = corners(newSide, newFrom, newTo);
                double[][] oldUv = decode(face);
                double[][] uv = new double[4][];
                for (int i = 0; i < 4; i++) {
                    for (int j = 0; j < 4; j++) {
                        double[] p = oldCorners[j];
                        if (newCorners[i][0] == 16 - p[1] && newCorners[i][1] == p[0] && newCorners[i][2] == p[2]) {
                            uv[i] = oldUv[j];
                        }
                    }
                }
                JsonObject newFace = encode(uv, face.get("texture").getAsString());
                if (face.has("cullface")) {
                    newFace.addProperty("cullface", newSide.getName());
                }
                faces.add(newSide.getName(), newFace);
            }
            out.add("faces", faces);
            result.add(out);
        }
        return result;
    }

    private static Direction turned(Direction side) {
        return switch (side) {
            case UP -> Direction.WEST;
            case WEST -> Direction.DOWN;
            case DOWN -> Direction.EAST;
            case EAST -> Direction.UP;
            default -> side;
        };
    }

    /// Corners in the order Minecraft assigns UVs: top left, top right, bottom right, bottom left, seen from outside.
    private static double[][] corners(Direction side, double[] f, double[] t) {
        return switch (side) {
            case NORTH -> new double[][]{{t[0], t[1], f[2]}, {f[0], t[1], f[2]}, {f[0], f[1], f[2]}, {t[0], f[1], f[2]}};
            case SOUTH -> new double[][]{{f[0], t[1], t[2]}, {t[0], t[1], t[2]}, {t[0], f[1], t[2]}, {f[0], f[1], t[2]}};
            case EAST -> new double[][]{{t[0], t[1], t[2]}, {t[0], t[1], f[2]}, {t[0], f[1], f[2]}, {t[0], f[1], t[2]}};
            case WEST -> new double[][]{{f[0], t[1], f[2]}, {f[0], t[1], t[2]}, {f[0], f[1], t[2]}, {f[0], f[1], f[2]}};
            case UP -> new double[][]{{f[0], t[1], f[2]}, {t[0], t[1], f[2]}, {t[0], t[1], t[2]}, {f[0], t[1], t[2]}};
            case DOWN -> new double[][]{{f[0], f[1], t[2]}, {t[0], f[1], t[2]}, {t[0], f[1], f[2]}, {f[0], f[1], f[2]}};
        };
    }

    private static double fraction(double[] start, double[] end, double[] p) {
        double along = 0;
        double length = 0;
        for (int i = 0; i < 3; i++) {
            along += (p[i] - start[i]) * (end[i] - start[i]);
            length += (end[i] - start[i]) * (end[i] - start[i]);
        }
        return length == 0 ? 0 : along / length;
    }

    private static double[][] rotated(double[][] uv, JsonObject face) {
        int turns = face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0;
        double[][] result = new double[4][];
        for (int i = 0; i < 4; i++) {
            result[i] = uv[Math.floorMod(i - turns, 4)];
        }
        return result;
    }

    private static double[][] decode(JsonObject face) {
        double[] r = new double[4];
        for (int i = 0; i < 4; i++) {
            r[i] = face.getAsJsonArray("uv").get(i).getAsDouble();
        }
        return rotated(new double[][]{{r[0], r[1]}, {r[2], r[1]}, {r[2], r[3]}, {r[0], r[3]}}, face);
    }

    private static JsonObject encode(double[][] uv, String texture) {
        int turns = 0;
        for (int i = 3; i >= 0; i--) {
            double[] start = uv[i];
            double[] next = uv[(i + 1) % 4];
            double[] end = uv[(i + 2) % 4];
            // Two of the four turns describe the same face; the one that isn't mirrored twice reads better.
            if (start[1] == next[1] && next[0] == end[0] && start[0] <= end[0]) {
                turns = i;
            }
        }
        double[] start = uv[turns];
        double[] end = uv[(turns + 2) % 4];
        JsonObject face = new JsonObject();
        face.add("uv", json(start[0], start[1], end[0], end[1]));
        face.addProperty("texture", texture);
        if (turns != 0) {
            face.addProperty("rotation", turns * 90);
        }
        return face;
    }

    private static double[] vector(JsonArray json) {
        return new double[]{json.get(0).getAsDouble(), json.get(1).getAsDouble(), json.get(2).getAsDouble()};
    }

    private static JsonArray json(double... values) {
        JsonArray array = new JsonArray();
        for (double value : values) {
            array.add(value);
        }
        return array;
    }
}
