package dev.rfilm.client.projection;

import dev.rfilm.multiblock.ScreenFrame;
import dev.rfilm.projection.ProjectionMath;
import dev.rfilm.projection.RaycastJob;
import dev.rfilm.projection.RaycastResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.rfilm.projection.ProjectionMath.*;

/// The lit part of a projection: polygons on block faces in the projector's space (see [ProjectionMath]), each
/// vertex carrying its picture coordinates. [#bake] turns them into world geometry whose transparency follows the
/// light on the face.
public final class ProjectionMesh {
    /// Per vertex: x, y, z (projector space), u, v (picture), s, t (position on the face, 0..1, for lighting).
    static final int STRIDE = 7;
    /// Per baked vertex: x, y, z (relative to the projector block's corner), u, v, alpha.
    public static final int BAKED_STRIDE = 6;
    /// Opacity in complete darkness and in full light: the projection stands out more the darker it is.
    static final float DARK_ALPHA = 0.9F;
    static final float BRIGHT_ALPHA = 0.1F;
    /// Lift off the face, so the picture does not flicker against it.
    private static final float SURFACE_LIFT = 0.004F;

    record Polygon(int face, float[] vertices) {
    }

    private final List<Polygon> polygons;

    private ProjectionMesh(List<Polygon> polygons) {
        this.polygons = polygons;
    }

    public int polygonCount() {
        return polygons.size();
    }

    /// Fancy projections: every lit part of every face from a raycast, clipped to the picture's edges. The UVs come
    /// from the raycast (computed for the parts' corners).
    public static ProjectionMesh fancy(RaycastJob job, RaycastResult result) {
        List<Polygon> polygons = new ArrayList<>();
        for (int f = 0; f < job.faces().length; f++) {
            int mask = result.masks()[f];
            if (mask == 0) {
                continue;
            }
            int face = job.faces()[f];
            for (int j = 0; j < SUBDIVISIONS; j++) {
                for (int i = 0; i < SUBDIVISIONS; i++) {
                    if ((mask & 1 << (j * SUBDIVISIONS + i)) == 0) {
                        continue;
                    }
                    float[] quad = new float[4 * STRIDE];
                    int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                    for (int c = 0; c < 4; c++) {
                        int gi = corners[c][0];
                        int gj = corners[c][1];
                        float s = gi / (float) SUBDIVISIONS;
                        float t = gj / (float) SUBDIVISIONS;
                        float[] p = ProjectionMath.facePoint(face, s, t);
                        int uv = (f * UV_PER_FACE + gj * GRID_POINTS + gi) * 2;
                        put(quad, c, p[0], p[1], p[2], result.uvs()[uv], result.uvs()[uv + 1], s, t);
                    }
                    float[] clipped = clipToPicture(quad);
                    if (clipped.length >= 3 * STRIDE) {
                        polygons.add(new Polygon(face, clipped));
                    }
                }
            }
        }
        return new ProjectionMesh(polygons);
    }

    /// Fast projections: the picture on the faces turned straight towards the projector. Each line of cells along the
    /// beam shows it on its first block; the blocks behind count as hidden. The faces are perpendicular to the beam, so
    /// their picture coordinates are exact.
    public static ProjectionMesh fast(int[] occupancy, float tanX, float tanY) {
        List<Polygon> polygons = new ArrayList<>();
        for (int b = -RANGE; b <= RANGE; b++) {
            for (int a = -RANGE; a <= RANGE; a++) {
                for (int k = 1; k <= RANGE; k++) {
                    if (!ProjectionMath.occupied(occupancy, a, b, k)) {
                        continue;
                    }
                    float z = k - 0.5F;
                    float hw = ProjectionMath.halfWidth(z, tanX);
                    float hh = ProjectionMath.halfWidth(z, tanY);
                    float x0 = Math.max(a - 0.5F, -hw);
                    float x1 = Math.min(a + 0.5F, hw);
                    float y0 = Math.max(b - 0.5F, -hh);
                    float y1 = Math.min(b + 0.5F, hh);
                    if (z > ProjectionMath.MIN_DEPTH && x0 < x1 && y0 < y1) {
                        int face = ProjectionMath.packFace(a, b, k, 5);
                        float[] quad = new float[4 * STRIDE];
                        float[][] xy = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
                        for (int c = 0; c < 4; c++) {
                            float x = xy[c][0];
                            float y = xy[c][1];
                            put(quad, c, x, y, z, ProjectionMath.projectU(x, z, tanX), ProjectionMath.projectV(y, z, tanY),
                                x - (a - 0.5F), y - (b - 0.5F));
                        }
                        polygons.add(new Polygon(face, quad));
                    }
                    break;
                }
            }
        }
        return new ProjectionMesh(polygons);
    }

    private static void put(float[] array, int vertex, float x, float y, float z, float u, float v, float s, float t) {
        int o = vertex * STRIDE;
        array[o] = x;
        array[o + 1] = y;
        array[o + 2] = z;
        array[o + 3] = u;
        array[o + 4] = v;
        array[o + 5] = s;
        array[o + 6] = t;
    }

    /// Clips a convex polygon to 0 <= u <= 1, 0 <= v <= 1 (Sutherland-Hodgman), interpolating every attribute.
    static float[] clipToPicture(float[] polygon) {
        float[] result = polygon;
        result = clip(result, 3, 0.0F, true);
        result = clip(result, 3, 1.0F, false);
        result = clip(result, 4, 0.0F, true);
        result = clip(result, 4, 1.0F, false);
        return result;
    }

    private static float[] clip(float[] polygon, int attribute, float limit, boolean keepAbove) {
        int n = polygon.length / STRIDE;
        if (n == 0) {
            return polygon;
        }
        float[] out = new float[(n * 2) * STRIDE];
        int count = 0;
        for (int i = 0; i < n; i++) {
            int a = i * STRIDE;
            int b = ((i + 1) % n) * STRIDE;
            float da = keepAbove ? polygon[a + attribute] - limit : limit - polygon[a + attribute];
            float db = keepAbove ? polygon[b + attribute] - limit : limit - polygon[b + attribute];
            if (da >= 0) {
                System.arraycopy(polygon, a, out, count * STRIDE, STRIDE);
                count++;
            }
            if ((da >= 0) != (db >= 0)) {
                float t = da / (da - db);
                for (int k = 0; k < STRIDE; k++) {
                    out[count * STRIDE + k] = polygon[a + k] + (polygon[b + k] - polygon[a + k]) * t;
                }
                count++;
            }
        }
        return java.util.Arrays.copyOf(out, count * STRIDE);
    }

    /// World geometry for the projector at `origin` facing `facing`: quads (convex polygons split into
    /// fans) of [#BAKED_STRIDE] floats per vertex. The opacity follows the light in front of each face, sampled at
    /// its corners like smooth lighting (or once per face without it).
    public float[] bake(LevelReader level, BlockPos origin, Direction facing, boolean smoothLighting) {
        ScreenFrame frame = ScreenFrame.of(facing.getOpposite());
        Direction right = frame.right();
        Direction up = frame.up();
        Map<Integer, float[]> faceAlphas = new HashMap<>();
        int quads = 0;
        for (Polygon p : polygons) {
            quads += (p.vertices().length / STRIDE - 1) / 2;
        }
        float[] out = new float[quads * 4 * BAKED_STRIDE];
        int o = 0;
        for (Polygon polygon : polygons) {
            float[] alphas = faceAlphas.computeIfAbsent(polygon.face(),
                face -> cornerAlphas(level, origin, facing, right, up, face, smoothLighting));
            int[] normal = ProjectionMath.NORMALS[ProjectionMath.faceDirection(polygon.face())];
            float[] v = polygon.vertices();
            int n = v.length / STRIDE;
            for (int i = 1; i + 1 < n; i += 2) {
                int[] fan = {0, i, i + 1, Math.min(i + 2, n - 1)};
                for (int index : fan) {
                    int s = index * STRIDE;
                    float x = v[s] + normal[0] * SURFACE_LIFT;
                    float y = v[s + 1] + normal[1] * SURFACE_LIFT;
                    float z = v[s + 2] + normal[2] * SURFACE_LIFT;
                    out[o++] = 0.5F + right.getStepX() * x + up.getStepX() * y + facing.getStepX() * z;
                    out[o++] = 0.5F + right.getStepY() * x + up.getStepY() * y + facing.getStepY() * z;
                    out[o++] = 0.5F + right.getStepZ() * x + up.getStepZ() * y + facing.getStepZ() * z;
                    out[o++] = v[s + 3];
                    out[o++] = v[s + 4];
                    float fs = Math.clamp(v[s + 5], 0.0F, 1.0F);
                    float ft = Math.clamp(v[s + 6], 0.0F, 1.0F);
                    out[o++] = (alphas[0] * (1 - fs) + alphas[1] * fs) * (1 - ft) + (alphas[2] * (1 - fs) + alphas[3] * fs) * ft;
                }
            }
        }
        return out;
    }

    /// Opacity at the face's corners (s, t) = (0, 0), (1, 0), (0, 1), (1, 1).
    private static float[] cornerAlphas(LevelReader level, BlockPos origin, Direction facing, Direction right, Direction up, int face,
        boolean smoothLighting) {
        int d = ProjectionMath.faceDirection(face);
        BlockPos cell = toWorld(origin, facing, right, up, ProjectionMath.faceA(face), ProjectionMath.faceB(face), ProjectionMath.faceK(face));
        BlockPos front = cell.offset(toWorldStep(facing, right, up, ProjectionMath.NORMALS[d]));
        float own = level.getMaxLocalRawBrightness(front);
        float[] alphas = new float[4];
        if (!smoothLighting) {
            java.util.Arrays.fill(alphas, alphaFor(own));
            return alphas;
        }
        BlockPos t1 = toWorldStep(facing, right, up, ProjectionMath.TANGENT_1[d]);
        BlockPos t2 = toWorldStep(facing, right, up, ProjectionMath.TANGENT_2[d]);
        for (int c = 0; c < 4; c++) {
            BlockPos e1 = (c & 1) == 0 ? new BlockPos(-t1.getX(), -t1.getY(), -t1.getZ()) : t1;
            BlockPos e2 = (c & 2) == 0 ? new BlockPos(-t2.getX(), -t2.getY(), -t2.getZ()) : t2;
            float sum = own;
            int samples = 1;
            for (BlockPos sample : new BlockPos[]{front.offset(e1), front.offset(e2), front.offset(e1).offset(e2)}) {
                // Like smooth lighting: blocks that light cannot enter do not darken the corner.
                if (level.getBlockState(sample).isSolidRender()) {
                    continue;
                }
                sum += level.getMaxLocalRawBrightness(sample);
                samples++;
            }
            alphas[c] = alphaFor(sum / samples);
        }
        return alphas;
    }

    /// Opacity for a light level (0..15): [#DARK_ALPHA] in the dark, [#BRIGHT_ALPHA] in full light.
    public static float alphaFor(float light) {
        return DARK_ALPHA + (BRIGHT_ALPHA - DARK_ALPHA) * Math.clamp(light / 15.0F, 0.0F, 1.0F);
    }

    static BlockPos toWorld(BlockPos origin, Direction facing, Direction right, Direction up, int a, int b, int k) {
        return origin.relative(right, a).relative(up, b).relative(facing, k);
    }

    private static BlockPos toWorldStep(Direction facing, Direction right, Direction up, int[] local) {
        return BlockPos.ZERO.relative(right, local[0]).relative(up, local[1]).relative(facing, local[2]);
    }
}
