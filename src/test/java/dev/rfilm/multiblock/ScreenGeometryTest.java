package dev.rfilm.multiblock;

import dev.rfilm.util.Uv;
import dev.rfilm.util.Vec2i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScreenGeometryTest {
    @Test
    void coordsOfInvertsCell() {
        BlockPos anchor = new BlockPos(10, 64, -3);
        for (Direction facing : Direction.values()) {
            ScreenFrame frame = ScreenFrame.of(facing);
            assertEquals(new Vec2i(3, 2), frame.coordsOf(anchor, frame.cell(anchor, 3, 2)), facing.toString());
        }
    }

    @Test
    void uvOfAndIntersectAgree() {
        ScreenRect rect = ScreenRect.ofCells(BlockPos.ZERO, ScreenFrame.of(Direction.NORTH), 4, 2, 0.25);
        Vec3 point = rect.at(0.25, 0.75);
        Uv uv = rect.uvOf(point);
        assertEquals(0.25, uv.u(), 1e-9);
        assertEquals(0.75, uv.v(), 1e-9);

        Vec3 eye = point.add(rect.normal().scale(3));
        Uv hit = rect.intersect(eye, rect.normal().reverse());
        assertNotNull(hit);
        assertEquals(uv.u(), hit.u(), 1e-9);
        assertEquals(uv.v(), hit.v(), 1e-9);
        assertNull(rect.intersect(eye, rect.normal()), "facing away");
    }
}
