package dev.rfilm.client.projection;

public record RaycastJob(int[] occupancy, int[] faces, float tanX, float tanY) {
}
