package dev.rfilm.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The visible rectangle of a screen in world coordinates.
///
/// @param origin bottom-left corner of the visible surface
/// @param right  unit vector to the viewer's right
/// @param up     unit vector upwards on the screen
/// @param normal unit vector towards the viewer
/// @param width  width in blocks
/// @param height height in blocks
public record ScreenRect(Vec3 origin, Vec3 right, Vec3 up, Vec3 normal, double width, double height) {
    /// Builds the rectangle of a screen made of block cells.
    ///
    /// @param depth distance from the back of the cells to the visible surface, in blocks
    public static ScreenRect ofCells(BlockPos anchor, ScreenFrame frame, int widthCells, int heightCells, double depth) {
        Vec3 right = Vec3.atLowerCornerOf(frame.right().getUnitVec3i());
        Vec3 up = Vec3.atLowerCornerOf(frame.up().getUnitVec3i());
        Vec3 normal = Vec3.atLowerCornerOf(frame.normal().getUnitVec3i());
        Vec3 origin = Vec3.atCenterOf(anchor)
            .subtract(right.scale(0.5))
            .subtract(up.scale(0.5))
            .add(normal.scale(depth - 0.5));
        return new ScreenRect(origin, right, up, normal, widthCells, heightCells);
    }

    public Vec3 center() {
        return origin.add(right.scale(width / 2)).add(up.scale(height / 2));
    }

    /// World position of normalized coordinates (u right, v up, both 0..1).
    public Vec3 at(double u, double v) {
        return origin.add(right.scale(u * width)).add(up.scale(v * height));
    }

    /// Normalized (u, v) of a point projected onto the screen plane; v = 0 is the bottom edge.
    public double[] uvOf(Vec3 point) {
        Vec3 d = point.subtract(origin);
        return new double[]{d.dot(right) / width, d.dot(up) / height};
    }

    /// Intersects a ray with the (infinite) screen plane and returns (u, v), or null if it points away from it.
    public double @Nullable [] intersect(Vec3 from, Vec3 direction) {
        double denom = direction.dot(normal);
        if (Math.abs(denom) < 1.0E-6) {
            return null;
        }
        double t = origin.subtract(from).dot(normal) / denom;
        if (t < 0) {
            return null;
        }
        return uvOf(from.add(direction.scale(t)));
    }

    public ScreenRect translate(Vec3 offset) {
        return new ScreenRect(origin.add(offset), right, up, normal, width, height);
    }

    /// Closest distance from a point to the rectangle.
    public double distanceTo(Vec3 point) {
        double[] uv = uvOf(point);
        double u = Math.max(0, Math.min(1, uv[0]));
        double v = Math.max(0, Math.min(1, uv[1]));
        return at(u, v).distanceTo(point);
    }
}
