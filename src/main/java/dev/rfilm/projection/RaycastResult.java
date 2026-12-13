package dev.rfilm.projection;

/**
 * Output of a projection raycast, per face of the job: {@code masks[f]} has bit {@code j * SUBDIVISIONS + i} set when
 * part (i, j) of face f is lit, and {@code uvs[(f * UV_PER_FACE + j * GRID_POINTS + i) * 2]} (then v) is where corner
 * (i, j) of the face's parts lands on the picture (-1, -1 when it is behind the projector).
 */
public record RaycastResult(int[] masks, float[] uvs) {
}
