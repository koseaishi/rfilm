package dev.rfilm.projection;

import dev.rfilm.RfilmConstants;

import java.util.Arrays;

/// Geometry of a projector's beam, in the projector's own block grid: cell `(a, b, k)` is `a` blocks to the
/// right of the projector (as seen looking along the beam), `b` blocks up and `k` blocks forward. The
/// projector is cell (0, 0, 0), centred on the origin.
///
/// The beam is a pyramid with its apex at the projector's back face (`z =`[#APEX_Z]), so a wall
/// `k` blocks away gets a picture `0.6 k` blocks wide. With `w = z - APEX_Z`, a point
/// `(x, y, z)` lands on the picture at `u = 0.5 + x / (2 w tanX)`, `v = 0.5 - y / (2 w tanY)`
/// (v grows downwards, like texture coordinates). Shadows are cast from the apex too.
///
/// The grid covers every cell within [#RANGE] blocks (Chebyshev distance) in front of the projector.
public final class ProjectionMath {
    public static final int RANGE = RfilmConstants.PROJECTOR_MAX_DISTANCE;
    public static final int SIZE_A = 2 * RANGE + 1;
    public static final int SIZE_B = 2 * RANGE + 1;
    public static final int SIZE_K = RANGE + 1;
    public static final int CELLS = SIZE_A * SIZE_B * SIZE_K;
    public static final int OCCUPANCY_WORDS = (CELLS + 31) / 32;
    /// Each visible face is split into SUBDIVISIONS x SUBDIVISIONS parts, each of which is lit or shadowed.
    public static final int SUBDIVISIONS = 4;
    /// Corners of the parts along one side of a face.
    public static final int GRID_POINTS = SUBDIVISIONS + 1;
    public static final int UV_PER_FACE = GRID_POINTS * GRID_POINTS;
    /// Half the picture width per block of depth (the picture is 0.6 blocks wide per block of distance).
    public static final float HALF_WIDTH_PER_BLOCK = (float) (RfilmConstants.PROJECTOR_WIDTH_PER_BLOCK / 2.0);
    /// Where the beam starts: the middle of the projector's back face.
    public static final float APEX_Z = -0.5F;
    /// Points closer than this (the projector's front face) are not lit.
    public static final float MIN_DEPTH = 0.5F;

    /// Face directions: +a, -a, +b, -b, +k, -k.
    public static final int[][] NORMALS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    /// Two unit vectors spanning each face (the parts are laid out along them).
    public static final int[][] TANGENT_1 = {{0, 0, 1}, {0, 0, 1}, {1, 0, 0}, {1, 0, 0}, {1, 0, 0}, {1, 0, 0}};
    public static final int[][] TANGENT_2 = {{0, 1, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, 1}, {0, 1, 0}, {0, 1, 0}};

    private ProjectionMath() {
    }

    /// Picture half-angle tangents {tanX, tanY}: a 16:9 frame, with the picture letterboxed inside it.
    public static float[] tangents(double aspect) {
        float tanX = HALF_WIDTH_PER_BLOCK;
        float tanY = HALF_WIDTH_PER_BLOCK * 9.0F / 16.0F;
        if (aspect > 0 && aspect < 16.0 / 9.0) {
            tanX = (float) (tanY * aspect);
        } else if (aspect > 16.0 / 9.0) {
            tanY = (float) (tanX / aspect);
        }
        return new float[]{tanX, tanY};
    }

    public static boolean inGrid(int a, int b, int k) {
        return a >= -RANGE && a <= RANGE && b >= -RANGE && b <= RANGE && k >= 0 && k < SIZE_K;
    }

    public static int cellIndex(int a, int b, int k) {
        return (k * SIZE_B + (b + RANGE)) * SIZE_A + (a + RANGE);
    }

    public static boolean occupied(int[] occupancy, int a, int b, int k) {
        if (!inGrid(a, b, k)) {
            return false;
        }
        int i = cellIndex(a, b, k);
        return (occupancy[i >>> 5] & (1 << (i & 31))) != 0;
    }

    public static void setOccupied(int[] occupancy, int a, int b, int k) {
        int i = cellIndex(a, b, k);
        occupancy[i >>> 5] |= 1 << (i & 31);
    }

    public static int[] emptyOccupancy() {
        return new int[OCCUPANCY_WORDS];
    }

    public static int packFace(int a, int b, int k, int direction) {
        return (a + RANGE) | (b + RANGE) << 5 | k << 10 | direction << 14;
    }

    public static int faceA(int face) {
        return (face & 31) - RANGE;
    }

    public static int faceB(int face) {
        return (face >>> 5 & 31) - RANGE;
    }

    public static int faceK(int face) {
        return face >>> 10 & 15;
    }

    public static int faceDirection(int face) {
        return face >>> 14 & 7;
    }

    /// The corner of a face from which its tangents span it, in projector space.
    public static float[] faceCorner(int face) {
        int d = faceDirection(face);
        int[] n = NORMALS[d];
        int[] t1 = TANGENT_1[d];
        int[] t2 = TANGENT_2[d];
        return new float[]{
            faceA(face) + n[0] * 0.5F - t1[0] * 0.5F - t2[0] * 0.5F,
            faceB(face) + n[1] * 0.5F - t1[1] * 0.5F - t2[1] * 0.5F,
            faceK(face) + n[2] * 0.5F - t1[2] * 0.5F - t2[2] * 0.5F};
    }

    /// Point at fractions (s, t) along a face's tangents.
    public static float[] facePoint(int face, float s, float t) {
        int d = faceDirection(face);
        float[] c = faceCorner(face);
        int[] t1 = TANGENT_1[d];
        int[] t2 = TANGENT_2[d];
        return new float[]{c[0] + t1[0] * s + t2[0] * t, c[1] + t1[1] * s + t2[1] * t, c[2] + t1[2] * s + t2[2] * t};
    }

    public static float projectU(float x, float z, float tanX) {
        return 0.5F + x / (2.0F * (z - APEX_Z) * tanX);
    }

    public static float projectV(float y, float z, float tanY) {
        return 0.5F - y / (2.0F * (z - APEX_Z) * tanY);
    }

    /// Half the picture's width at depth z.
    public static float halfWidth(float z, float tanX) {
        return (z - APEX_Z) * tanX;
    }

    /// The faces the projector could light: faces of occupied cells that are open (no occupied neighbour) and turned
    /// towards the projector, and that are at least partly inside the beam.
    public static int[] candidateFaces(int[] occupancy, float tanX, float tanY) {
        int[] faces = new int[64];
        int count = 0;
        for (int k = 0; k < SIZE_K; k++) {
            for (int b = -RANGE; b <= RANGE; b++) {
                for (int a = -RANGE; a <= RANGE; a++) {
                    if (!occupied(occupancy, a, b, k)) {
                        continue;
                    }
                    for (int d = 0; d < 6; d++) {
                        int[] n = NORMALS[d];
                        // Turned towards the apex: (face centre - apex) . n < 0, with the face centre at c + n/2.
                        float towards = (a + n[0] * 0.5F) * n[0] + (b + n[1] * 0.5F) * n[1] + (k + n[2] * 0.5F - APEX_Z) * n[2];
                        if (towards >= 0) {
                            continue;
                        }
                        if (occupied(occupancy, a + n[0], b + n[1], k + n[2])) {
                            continue;
                        }
                        int face = packFace(a, b, k, d);
                        if (!touchesBeam(face, tanX, tanY)) {
                            continue;
                        }
                        if (count == faces.length) {
                            faces = Arrays.copyOf(faces, count * 2);
                        }
                        faces[count++] = face;
                    }
                }
            }
        }
        return Arrays.copyOf(faces, count);
    }

    /// Whether any part of the face can be inside the beam (a conservative test on its corners).
    static boolean touchesBeam(int face, float tanX, float tanY) {
        float minU = Float.MAX_VALUE;
        float maxU = -Float.MAX_VALUE;
        float minV = Float.MAX_VALUE;
        float maxV = -Float.MAX_VALUE;
        boolean anyInFront = false;
        for (int i = 0; i < 4; i++) {
            float[] p = facePoint(face, i & 1, i >> 1);
            if (p[2] <= MIN_DEPTH) {
                continue;
            }
            anyInFront = true;
            float u = projectU(p[0], p[2], tanX);
            float v = projectV(p[1], p[2], tanY);
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
        }
        if (!anyInFront) {
            return false;
        }
        // Faces crossing the projector's front plane are kept: some of their parts may be lit.
        for (int i = 0; i < 4; i++) {
            if (facePoint(face, i & 1, i >> 1)[2] <= MIN_DEPTH) {
                return true;
            }
        }
        return maxU >= 0 && minU <= 1 && maxV >= 0 && minV <= 1;
    }
}
