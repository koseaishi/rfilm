package dev.rfilm.projection;

/// Input of a projection raycast: the occupied cells around the projector, the candidate faces (see
/// [ProjectionMath#candidateFaces]) and the beam's half-angle tangents.
public record RaycastJob(int[] occupancy, int[] faces, float tanX, float tanY) {
}
