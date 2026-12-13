package dev.rfilm.multiblock;

import org.jspecify.annotations.Nullable;

import java.util.function.BiPredicate;

/// Finds the largest axis-aligned rectangle of filled cells that contains a given cell.
///
/// Used to combine 1x1 screen panels into one large screen: every panel outside the chosen rectangle is ignored.
public final class PanelRectangleFinder {
    private PanelRectangleFinder() {
    }

    public record Rect(int x, int y, int width, int height) {
        public int area() {
            return width * height;
        }

        public boolean contains(int cx, int cy) {
            return cx >= x && cx < x + width && cy >= y && cy < y + height;
        }
    }

    /// @param filled whether the cell (x, y) is part of the candidate area
    /// @param minX   inclusive bounds of the area to search
    /// @param clickX the cell that must be inside the rectangle
    /// @return the largest rectangle containing (clickX, clickY), or null if that cell is not filled. Ties are broken
    /// in favour of the wider, then the lower-left, rectangle so the result is deterministic.
    public static @Nullable Rect find(BiPredicate<Integer, Integer> filled, int minX, int minY, int maxX, int maxY, int clickX, int clickY) {
        if (!filled.test(clickX, clickY)) {
            return null;
        }
        int w = maxX - minX + 1;
        int h = maxY - minY + 1;
        boolean[][] grid = new boolean[w][h];
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                grid[x][y] = filled.test(x + minX, y + minY);
            }
        }
        int cx = clickX - minX;
        int cy = clickY - minY;

        Rect best = null;
        // colFull[x] = whether column x is filled for every row in [bottom, top]
        boolean[] colFull = new boolean[w];
        for (int bottom = cy; bottom >= 0; bottom--) {
            if (!grid[cx][bottom]) {
                break;
            }
            for (int x = 0; x < w; x++) {
                colFull[x] = true;
            }
            for (int top = bottom; top < h; top++) {
                if (!grid[cx][top]) {
                    break;
                }
                for (int x = 0; x < w; x++) {
                    colFull[x] &= grid[x][top];
                }
                if (top < cy) {
                    continue;
                }
                int left = cx;
                while (left - 1 >= 0 && colFull[left - 1]) {
                    left--;
                }
                int right = cx;
                while (right + 1 < w && colFull[right + 1]) {
                    right++;
                }
                Rect candidate = new Rect(left + minX, bottom + minY, right - left + 1, top - bottom + 1);
                if (best == null || isBetter(candidate, best)) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    private static boolean isBetter(Rect a, Rect b) {
        if (a.area() != b.area()) {
            return a.area() > b.area();
        }
        if (a.width() != b.width()) {
            return a.width() > b.width();
        }
        if (a.y() != b.y()) {
            return a.y() < b.y();
        }
        return a.x() < b.x();
    }
}
