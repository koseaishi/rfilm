package dev.rfilm.client.projection;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ProjectionMathTest {
    private static final float[] TAN = ProjectionMath.tangents(16.0 / 9.0);

    /// A wall filling the grid at depth k (cells k blocks ahead), plus any extra cells.
    private static ProjectionMath.Cells wall(int k, int[]... extra) {
        Set<List<Integer>> cells = new HashSet<>();
        for (int[] c : extra) {
            cells.add(List.of(c[0], c[1], c[2]));
        }
        return (a, b, depth) -> depth == k || cells.contains(List.of(a, b, depth));
    }

    private static boolean contains(int[] faces, int face) {
        return Arrays.stream(faces).anyMatch(f -> f == face);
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
    void onlyWallFacesInTheBeamAreCandidates() {
        int[] faces = ProjectionMath.candidateFaces(wall(5), TAN[0], TAN[1]);
        assertTrue(contains(faces, ProjectionMath.packFace(0, 0, 5, 5)), "the face straight ahead is a candidate");
        // Only faces of the wall turned toward the projector, and only those the 3 x 1.7 picture reaches.
        for (int face : faces) {
            assertEquals(5, ProjectionMath.faceDirection(face));
            assertTrue(Math.abs(ProjectionMath.faceA(face)) <= 2 && Math.abs(ProjectionMath.faceB(face)) <= 1, "face out of the beam");
        }
    }

    @Test
    void facesTurnedAwayOrCoveredAreNotCandidates() {
        int[] faces = ProjectionMath.candidateFaces(wall(5, new int[]{0, 0, 3}, new int[]{0, 0, 4}), TAN[0], TAN[1]);
        assertTrue(contains(faces, ProjectionMath.packFace(0, 0, 3, 5)), "the block in the beam is lit");
        assertFalse(contains(faces, ProjectionMath.packFace(0, 0, 4, 5)), "the face behind it is covered by its neighbor");
        assertFalse(contains(faces, ProjectionMath.packFace(0, 0, 3, 0)), "a side turned edge-on to the apex");
    }

    @Test
    void sideFacesTurnedTowardsTheProjectorAreCandidates() {
        int[] faces = ProjectionMath.candidateFaces(wall(8, new int[]{2, 0, 6}), TAN[0], TAN[1]);
        assertTrue(contains(faces, ProjectionMath.packFace(2, 0, 6, 1)), "the left side of a block right of the beam's axis faces the projector");
        assertFalse(contains(faces, ProjectionMath.packFace(2, 0, 6, 0)), "its right side faces away");
    }

    @Test
    void theProjectorsOwnCellIsNeverACandidate() {
        int[] faces = ProjectionMath.candidateFaces((a, b, k) -> a == 0 && b == 0 && k == 0, TAN[0], TAN[1]);
        assertEquals(0, faces.length);
    }

    @Test
    void facesPackTheirWholeRange() {
        int face = ProjectionMath.packFace(-15, 15, 15, 5);
        assertEquals(-15, ProjectionMath.faceA(face));
        assertEquals(15, ProjectionMath.faceB(face));
        assertEquals(15, ProjectionMath.faceK(face));
        assertEquals(5, ProjectionMath.faceDirection(face));
    }
}
