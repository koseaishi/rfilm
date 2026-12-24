package dev.rfilm.client.projection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectionMeshTest {
    @Test
    void eachFaceIsALiftedLoopWithItsCornerLight() {
        int face = ProjectionMath.packFace(0, 0, 5, 5);
        ProjectionMesh mesh = ProjectionMesh.build(new int[]{face}, _ -> new int[]{10, 11, 12, 13});
        assertEquals(1, mesh.quadCount());
        // The -k face of cell (0, 0, 5) is at z = 4.5, lifted toward the projector; corners go around the face.
        float[][] expected = {{-0.5F, -0.5F}, {0.5F, -0.5F}, {0.5F, 0.5F}, {-0.5F, 0.5F}};
        int[] expectedLight = {10, 11, 13, 12};
        for (int v = 0; v < 4; v++) {
            assertEquals(expected[v][0], mesh.positions()[v * 3], 1e-6);
            assertEquals(expected[v][1], mesh.positions()[v * 3 + 1], 1e-6);
            assertEquals(4.5F - ProjectionMesh.SURFACE_LIFT, mesh.positions()[v * 3 + 2], 1e-6);
            assertEquals(expectedLight[v], mesh.lights()[v]);
        }
    }
}
