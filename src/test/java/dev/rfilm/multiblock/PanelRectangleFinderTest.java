package dev.rfilm.multiblock;

import dev.rfilm.util.Vec2i;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PanelRectangleFinderTest {
    /// Rows are listed top to bottom; '#' is a panel.
    private static Set<Vec2i> grid(String... rows) {
        Set<Vec2i> cells = new HashSet<>();
        for (int r = 0; r < rows.length; r++) {
            int y = rows.length - 1 - r;
            for (int x = 0; x < rows[r].length(); x++) {
                if (rows[r].charAt(x) == '#') {
                    cells.add(new Vec2i(x, y));
                }
            }
        }
        return cells;
    }

    private static PanelRectangleFinder.@Nullable Rect find(Set<Vec2i> cells, int cx, int cy) {
        return PanelRectangleFinder.find((x, y) -> cells.contains(new Vec2i(x, y)), 0, 0, 20, 20, cx, cy);
    }

    @Test
    void fullGrid() {
        Set<Vec2i> cells = grid("####", "####", "####");
        assertEquals(new PanelRectangleFinder.Rect(0, 0, 4, 3), find(cells, 1, 1));
    }

    @Test
    void stragglersIgnored() {
        Set<Vec2i> cells = grid(
            "#.....",
            "####..",
            "####.#",
            "#####.");
        assertEquals(new PanelRectangleFinder.Rect(0, 0, 4, 3), find(cells, 2, 1));
    }

    @Test
    void rectangleMustContainClick() {
        Set<Vec2i> cells = grid(
            "######",
            "######",
            "#.....");
        // The click is on the lone panel at the bottom left: only the 1x3 column contains it.
        assertEquals(new PanelRectangleFinder.Rect(0, 0, 1, 3), find(cells, 0, 0));
        assertEquals(new PanelRectangleFinder.Rect(0, 1, 6, 2), find(cells, 4, 2));
    }

    @Test
    void holeSplitsGrid() {
        Set<Vec2i> cells = grid(
            "#####",
            "##.##",
            "#####");
        PanelRectangleFinder.Rect r = find(cells, 0, 1);
        assertNotNull(r);
        assertEquals(6, r.area());
        assertEquals(new PanelRectangleFinder.Rect(0, 0, 2, 3), r);
    }

    @Test
    void clickOnEmptyCell() {
        assertNull(find(grid("#.#"), 1, 0));
    }
}
