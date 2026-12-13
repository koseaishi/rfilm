package dev.rfilm.multiblock;

import dev.rfilm.RfilmConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

public final class ProjectorGeometry {
    private ProjectorGeometry() {
    }

    public record Projection(double distance, ScreenRect rect) {
    }

    public static @Nullable Projection compute(BlockGetter level, BlockPos pos, Direction facing) {
        Vec3 dir = facing.getUnitVec3();
        Vec3 center = Vec3.atCenterOf(pos);
        Vec3 from = center.add(dir.scale(0.5));
        Vec3 to = center.add(dir.scale(RfilmConstants.PROJECTOR_MAX_DISTANCE + 0.01));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != facing.getOpposite()) {
            return null;
        }
        // A full block k blocks away has its near face at k - 0.5 from the projector's center.
        double distance = hit.getLocation().subtract(center).dot(dir) + 0.5;
        if (distance < RfilmConstants.PROJECTOR_MIN_DISTANCE - 1.0E-4 || distance > RfilmConstants.PROJECTOR_MAX_DISTANCE + 1.0E-4) {
            return null;
        }
        double width = distance * RfilmConstants.PROJECTOR_WIDTH_PER_BLOCK;
        double height = width * 9.0 / 16.0;
        ScreenFrame frame = ScreenFrame.of(facing.getOpposite());
        Vec3 right = frame.right().getUnitVec3();
        Vec3 up = frame.up().getUnitVec3();
        Vec3 normal = frame.normal().getUnitVec3();
        Vec3 imageCenter = facing.getAxis() == Direction.Axis.X
            ? new Vec3(hit.getLocation().x, center.y, center.z)
            : new Vec3(center.x, center.y, hit.getLocation().z);
        Vec3 origin = imageCenter.add(normal.scale(0.01)).subtract(right.scale(width / 2)).subtract(up.scale(height / 2));
        return new Projection(distance, new ScreenRect(origin, right, up, normal, width, height));
    }
}
