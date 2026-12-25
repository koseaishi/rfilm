package dev.rfilm.client.projection;

/// The faces a projector's picture can land on, as one quad per face in the projector's space (see [ProjectionMath]).
/// The shader works out per pixel which part of each quad the picture covers and what is in shadow, so the quads only
/// need to cover the candidates.
///
/// @param positions x, y, z per vertex, four vertices per quad
/// @param lights the packed light coordinates (as [net.minecraft.util.LightCoordsUtil#smoothPack]) per vertex
public record ProjectionMesh(float[] positions, int[] lights) {
    /// Lift off the face, so the picture does not flicker against it. It also puts each point the shader traces toward
    /// inside the open cell in front of its face.
    static final float SURFACE_LIFT = 0.004F;

    /// The light of each corner of a face, indexed like [ProjectionMath#facePoint]: bit 0 of the index is the
    /// position along the face's first tangent, bit 1 along its second.
    @FunctionalInterface
    public interface FaceLight {
        int[] corners(int face);
    }

    public static ProjectionMesh build(int[] faces, FaceLight light) {
        float[] positions = new float[faces.length * 4 * 3];
        int[] lights = new int[faces.length * 4];
        // Around the face, so each quad is a proper (non self-intersecting) loop.
        int[] loop = {0, 1, 3, 2};
        for (int f = 0; f < faces.length; f++) {
            int face = faces[f];
            int[] normal = ProjectionMath.NORMALS[ProjectionMath.faceDirection(face)];
            int[] corners = light.corners(face);
            for (int v = 0; v < 4; v++) {
                int corner = loop[v];
                float[] p = ProjectionMath.facePoint(face, corner & 1, corner >> 1);
                int o = (f * 4 + v) * 3;
                positions[o] = p[0] + normal[0] * SURFACE_LIFT;
                positions[o + 1] = p[1] + normal[1] * SURFACE_LIFT;
                positions[o + 2] = p[2] + normal[2] * SURFACE_LIFT;
                lights[f * 4 + v] = corners[corner];
            }
        }
        return new ProjectionMesh(positions, lights);
    }

    public int quadCount() {
        return lights.length / 4;
    }
}
