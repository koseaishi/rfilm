package dev.rfilm.client.projection;

/// Output of a projection raycast, per face of the job: `masks[f]` has bit `j * SUBDIVISIONS + i` set when
/// part (i, j) of face f is lit, and `uvs[(f * UV_PER_FACE + j * GRID_POINTS + i) * 2]` (then v) is where corner
/// (i, j) of the face's parts lands on the picture (-1, -1 when it is behind the projector).
public record RaycastResult(int[] masks, float[] uvs) {
}
