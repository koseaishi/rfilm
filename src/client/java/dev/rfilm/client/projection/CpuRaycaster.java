package dev.rfilm.client.projection;

/// The projection raycast on the CPU: the reference the compute shader ([ProjectionShader]) mirrors line by
/// line, and the fallback when no GPU compute is available. Uses float arithmetic like the shader.
public final class CpuRaycaster {
    /// Offset of the sampled points off the face, so they lie in the open cell in front of it.
    static final float SURFACE_OFFSET = 0.001F;
    private static final int MAX_STEPS = 96;

    private CpuRaycaster() {
    }

    public static RaycastResult run(RaycastJob job) {
        int[] masks = new int[job.faces().length];
        float[] uvs = new float[job.faces().length * ProjectionMath.UV_PER_FACE * 2];
        for (int f = 0; f < job.faces().length; f++) {
            masks[f] = face(job, f, uvs);
        }
        return new RaycastResult(masks, uvs);
    }

    private static int face(RaycastJob job, int f, float[] uvs) {
        int face = job.faces()[f];
        int d = ProjectionMath.faceDirection(face);
        int[] n = ProjectionMath.NORMALS[d];
        int[] t1 = ProjectionMath.TANGENT_1[d];
        int[] t2 = ProjectionMath.TANGENT_2[d];
        float cx = ProjectionMath.faceA(face) + n[0] * 0.5F - t1[0] * 0.5F - t2[0] * 0.5F;
        float cy = ProjectionMath.faceB(face) + n[1] * 0.5F - t1[1] * 0.5F - t2[1] * 0.5F;
        float cz = ProjectionMath.faceK(face) + n[2] * 0.5F - t1[2] * 0.5F - t2[2] * 0.5F;
        float tanX = job.tanX();
        float tanY = job.tanY();

        float minU = Float.MAX_VALUE;
        float maxU = -Float.MAX_VALUE;
        float minV = Float.MAX_VALUE;
        float maxV = -Float.MAX_VALUE;
        float[] gridU = new float[ProjectionMath.UV_PER_FACE];
        float[] gridV = new float[ProjectionMath.UV_PER_FACE];
        boolean[] gridFront = new boolean[ProjectionMath.UV_PER_FACE];
        for (int j = 0; j < ProjectionMath.GRID_POINTS; j++) {
            for (int i = 0; i < ProjectionMath.GRID_POINTS; i++) {
                float s = i / (float) ProjectionMath.SUBDIVISIONS;
                float t = j / (float) ProjectionMath.SUBDIVISIONS;
                float qx = cx + t1[0] * s + t2[0] * t;
                float qy = cy + t1[1] * s + t2[1] * t;
                float qz = cz + t1[2] * s + t2[2] * t;
                int g = j * ProjectionMath.GRID_POINTS + i;
                int o = (f * ProjectionMath.UV_PER_FACE + g) * 2;
                gridFront[g] = qz > 0.0F;
                if (gridFront[g]) {
                    gridU[g] = ProjectionMath.projectU(qx, qz, tanX);
                    gridV[g] = ProjectionMath.projectV(qy, qz, tanY);
                } else {
                    gridU[g] = -1.0F;
                    gridV[g] = -1.0F;
                }
                uvs[o] = gridU[g];
                uvs[o + 1] = gridV[g];
            }
        }

        int mask = 0;
        for (int j = 0; j < ProjectionMath.SUBDIVISIONS; j++) {
            for (int i = 0; i < ProjectionMath.SUBDIVISIONS; i++) {
                // In the picture: the part's center is in front of the projector and its corners overlap the frame.
                float s = (i + 0.5F) / ProjectionMath.SUBDIVISIONS;
                float t = (j + 0.5F) / ProjectionMath.SUBDIVISIONS;
                float px = cx + t1[0] * s + t2[0] * t + n[0] * SURFACE_OFFSET;
                float py = cy + t1[1] * s + t2[1] * t + n[1] * SURFACE_OFFSET;
                float pz = cz + t1[2] * s + t2[2] * t + n[2] * SURFACE_OFFSET;
                if (pz <= ProjectionMath.MIN_DEPTH) {
                    continue;
                }
                minU = Float.MAX_VALUE;
                maxU = -Float.MAX_VALUE;
                minV = Float.MAX_VALUE;
                maxV = -Float.MAX_VALUE;
                boolean front = true;
                for (int c = 0; c < 4; c++) {
                    int g = (j + (c >> 1)) * ProjectionMath.GRID_POINTS + (i + (c & 1));
                    front &= gridFront[g];
                    minU = Math.min(minU, gridU[g]);
                    maxU = Math.max(maxU, gridU[g]);
                    minV = Math.min(minV, gridV[g]);
                    maxV = Math.max(maxV, gridV[g]);
                }
                if (!front || maxU < 0.0F || minU > 1.0F || maxV < 0.0F || minV > 1.0F) {
                    continue;
                }
                if (visible(job.occupancy(), px, py, pz)) {
                    mask |= 1 << (j * ProjectionMath.SUBDIVISIONS + i);
                }
            }
        }
        return mask;
    }

    /// Walks the cells on the straight line from the apex to the target (Amanatides and Woo) and reports whether it
    /// reaches the target's cell without crossing an occupied cell. The apex is on the projector's back face, so the
    /// walk starts in the projector's cell with the next z boundary a whole block ahead (targets are always ahead).
    static boolean visible(int[] occupancy, float tx, float ty, float tz) {
        int cx = 0;
        int cy = 0;
        int cz = 0;
        int lx = (int) Math.floor(tx + 0.5F);
        int ly = (int) Math.floor(ty + 0.5F);
        int lz = (int) Math.floor(tz + 0.5F);
        float dx = tx;
        float dy = ty;
        float dz = tz - ProjectionMath.APEX_Z;
        int sx = (int) Math.signum(dx);
        int sy = (int) Math.signum(dy);
        int sz = (int) Math.signum(dz);
        float ix = dx != 0.0F ? 1.0F / Math.abs(dx) : 1.0E30F;
        float iy = dy != 0.0F ? 1.0F / Math.abs(dy) : 1.0E30F;
        float iz = dz != 0.0F ? 1.0F / Math.abs(dz) : 1.0E30F;
        float mx = 0.5F * ix;
        float my = 0.5F * iy;
        float mz = 1.0F * iz;
        for (int step = 0; step < MAX_STEPS; step++) {
            if (cx == lx && cy == ly && cz == lz) {
                return true;
            }
            float entered;
            if (mx < my && mx < mz) {
                entered = mx;
                cx += sx;
                mx += ix;
            } else if (my < mz) {
                entered = my;
                cy += sy;
                my += iy;
            } else {
                entered = mz;
                cz += sz;
                mz += iz;
            }
            if (entered > 1.0F) {
                return true;
            }
            if ((cx != lx || cy != ly || cz != lz) && ProjectionMath.occupied(occupancy, cx, cy, cz)) {
                return false;
            }
        }
        return true;
    }
}
