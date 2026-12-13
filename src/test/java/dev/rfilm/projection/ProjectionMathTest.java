package dev.rfilm.projection;

import dev.rfilm.client.projection.ProjectionMesh;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ProjectionMathTest {
    private static final float[] TAN = ProjectionMath.tangents(16.0 / 9.0);
    private static final int FULL = (1 << ProjectionMath.SUBDIVISIONS * ProjectionMath.SUBDIVISIONS) - 1;

    /// A wall filling the beam at depth k (cells k blocks ahead), plus any extra cells.
    private static int[] wall(int k, int[]... extra) {
        int[] occupancy = ProjectionMath.emptyOccupancy();
        for (int a = -ProjectionMath.RANGE; a <= ProjectionMath.RANGE; a++) {
            for (int b = -ProjectionMath.RANGE; b <= ProjectionMath.RANGE; b++) {
                ProjectionMath.setOccupied(occupancy, a, b, k);
            }
        }
        for (int[] c : extra) {
            ProjectionMath.setOccupied(occupancy, c[0], c[1], c[2]);
        }
        return occupancy;
    }

    private static RaycastResult raycast(int[] occupancy, int[] faces) {
        return CpuRaycaster.run(new RaycastJob(occupancy, faces, TAN[0], TAN[1]));
    }

    private static int indexOf(int[] faces, int face) {
        for (int i = 0; i < faces.length; i++) {
            if (faces[i] == face) {
                return i;
            }
        }
        return -1;
    }

    @Test
    void pictureIsSixTenthsOfTheDistanceWide() {
        // Wall 5 blocks away: its near face is at z = 4.5, 5 blocks from the apex: 3 blocks wide.
        assertEquals(0.0F, ProjectionMath.projectU(-1.5F, 4.5F, TAN[0]), 1e-6);
        assertEquals(1.0F, ProjectionMath.projectU(1.5F, 4.5F, TAN[0]), 1e-6);
        assertEquals(0.5F, ProjectionMath.projectU(0.0F, 4.5F, TAN[0]), 1e-6);
        assertEquals(0.0F, ProjectionMath.projectV(1.5F * 9 / 16, 4.5F, TAN[1]), 1e-6);
    }

    @Test
    void tangentsLetterboxTallAndWidePictures() {
        float[] square = ProjectionMath.tangents(1.0);
        assertEquals(square[0], square[1], 1e-6);
        assertEquals(ProjectionMath.HALF_WIDTH_PER_BLOCK * 9 / 16, square[1], 1e-6);
        float[] wide = ProjectionMath.tangents(3.0);
        assertEquals(ProjectionMath.HALF_WIDTH_PER_BLOCK, wide[0], 1e-6);
        assertEquals(ProjectionMath.HALF_WIDTH_PER_BLOCK / 3.0, wide[1], 1e-6);
    }

    @Test
    void wallFacesInTheBeamAreFullyLit() {
        int[] occupancy = wall(5);
        int[] faces = ProjectionMath.candidateFaces(occupancy, TAN[0], TAN[1]);
        RaycastResult result = raycast(occupancy, faces);
        int centre = indexOf(faces, ProjectionMath.packFace(0, 0, 5, 5));
        assertTrue(centre >= 0, "the face straight ahead is a candidate");
        assertEquals(FULL, result.masks()[centre]);
        // Only faces of the wall turned towards the projector, and only those the 3 x 1.7 picture reaches.
        for (int face : faces) {
            assertEquals(5, ProjectionMath.faceDirection(face));
            assertTrue(Math.abs(ProjectionMath.faceA(face)) <= 2 && Math.abs(ProjectionMath.faceB(face)) <= 1, "face out of the beam");
        }
        // Corner (0, 0) of the centre face is (-0.5, -0.5) at z = 4.5.
        int uv = centre * ProjectionMath.UV_PER_FACE * 2;
        assertEquals(ProjectionMath.projectU(-0.5F, 4.5F, TAN[0]), result.uvs()[uv], 1e-6);
        assertEquals(ProjectionMath.projectV(-0.5F, 4.5F, TAN[1]), result.uvs()[uv + 1], 1e-6);
    }

    @Test
    void blocksInTheBeamCastShadows() {
        // A block 3 blocks ahead hides the middle of the wall at 5: its shadow is 1 * 5/3 blocks wide there.
        int[] occupancy = wall(5, new int[]{0, 0, 3});
        int[] faces = ProjectionMath.candidateFaces(occupancy, TAN[0], TAN[1]);
        RaycastResult result = raycast(occupancy, faces);
        assertEquals(0, result.masks()[indexOf(faces, ProjectionMath.packFace(0, 0, 5, 5))], "centre of the wall in shadow");
        int beside = result.masks()[indexOf(faces, ProjectionMath.packFace(1, 0, 5, 5))];
        assertNotEquals(0, beside, "next face partly lit");
        assertNotEquals(FULL, beside, "next face partly shadowed");
        assertEquals(FULL, result.masks()[indexOf(faces, ProjectionMath.packFace(0, 0, 3, 5))], "the block itself is lit");
        // Its side faces are turned away from the beam's apex or edge-on: they are not candidates.
        assertEquals(-1, indexOf(faces, ProjectionMath.packFace(0, 0, 3, 0)));
    }

    @Test
    void sideFacesTurnedTowardsTheProjectorAreLit() {
        int[] occupancy = wall(8, new int[]{2, 0, 6});
        int[] faces = ProjectionMath.candidateFaces(occupancy, TAN[0], TAN[1]);
        RaycastResult result = raycast(occupancy, faces);
        int side = indexOf(faces, ProjectionMath.packFace(2, 0, 6, 1));
        assertTrue(side >= 0, "the left side of a block right of the beam's axis faces the projector");
        assertNotEquals(0, result.masks()[side]);
        assertEquals(-1, indexOf(faces, ProjectionMath.packFace(2, 0, 6, 0)), "its right side faces away");
    }

    @Test
    void fastModeLightsTheFirstBlockOfEachLine() {
        int[] occupancy = wall(5, new int[]{0, 0, 3});
        ProjectionMesh fast = ProjectionMesh.fast(occupancy, TAN[0], TAN[1]);
        // The 3 x 1.7 picture covers 3 x 3 faces of the wall; the middle one is hidden by the block in front, which is lit.
        assertEquals(3 * 3 - 1 + 1, fast.polygonCount());
    }

    @Test
    void cpuAndShaderLayoutsAgree() {
        int face = ProjectionMath.packFace(-15, 15, 15, 5);
        assertEquals(-15, ProjectionMath.faceA(face));
        assertEquals(15, ProjectionMath.faceB(face));
        assertEquals(15, ProjectionMath.faceK(face));
        assertEquals(5, ProjectionMath.faceDirection(face));
        int[] occupancy = ProjectionMath.emptyOccupancy();
        ProjectionMath.setOccupied(occupancy, 15, -15, 15);
        assertTrue(ProjectionMath.occupied(occupancy, 15, -15, 15));
        assertEquals(1, Arrays.stream(occupancy).map(Integer::bitCount).sum());
    }
}
