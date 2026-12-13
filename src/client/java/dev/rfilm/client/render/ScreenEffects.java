package dev.rfilm.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.rfilm.block.ScreenResolver;
import dev.rfilm.block.entity.ScreenBlockEntity;
import dev.rfilm.client.media.MediaPlayer;
import dev.rfilm.client.media.PlayerManager;
import dev.rfilm.multiblock.ScreenRect;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/// Small view effects of screens and speakers.
public final class ScreenEffects {
    /// Strongest shake, in degrees of roll.
    private static final float MAX_SHAKE_DEGREES = 1.4F;
    /// Strongest vertical bounce, in blocks.
    private static final float MAX_SHAKE_BOUNCE = 0.04F;

    private static volatile float shake;

    private ScreenEffects() {
    }

    /// Sets the current shake intensity (0..1), computed each tick from loud large speakers nearby.
    public static void setShake(float intensity) {
        shake = Math.clamp(intensity, 0.0F, 1.0F);
    }

    public static float shake() {
        return shake;
    }

    public static void applyShake(PoseStack poseStack) {
        float intensity = shake;
        if (intensity <= 0.0F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // Follow the accessibility setting that also scales nausea and portal distortion.
        float scale = mc.options.screenEffectScale().get().floatValue();
        float amplitude = intensity * scale * MAX_SHAKE_DEGREES;
        if (amplitude <= 0.0F) {
            return;
        }
        double t = System.nanoTime() / 1.0E9;
        float roll = (float) ((Math.sin(t * 41.0) + 0.5 * Math.sin(t * 67.3 + 1.3)) / 1.5) * amplitude;
        float pitch = (float) ((Math.sin(t * 53.1 + 0.7) + 0.5 * Math.sin(t * 29.7 + 2.1)) / 1.5) * amplitude * 0.5F;
        // The ground vibrating under the player: a small fast bounce along with the tilt.
        float bounce = (float) (Math.abs(Math.sin(t * 47.0)) - 0.5) * intensity * scale * MAX_SHAKE_BOUNCE;
        poseStack.translate(0.0F, bounce, 0.0F);
        poseStack.rotateDegrees(Axis.ZP, roll);
        poseStack.rotateDegrees(Axis.XP, pitch);
    }

    /// Whether the crosshair is on the front of a screen, inside the picture currently shown there.
    public static boolean isHoveringPicture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        ScreenBlockEntity screen = ScreenResolver.findScreen(mc.level, hit.getBlockPos());
        if (screen == null || screen.playback().source() == null) {
            return false;
        }
        MediaPlayer player = PlayerManager.playerAt(screen.getBlockPos());
        if (player == null || player.texture() == null) {
            return false;
        }
        ScreenRect rect = screen.screenRect();
        if (rect == null) {
            return false;
        }
        Vec3 face = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
        if (face.dot(rect.normal()) < 0.99) {
            return false;
        }
        double[] uv = rect.uvOf(hit.getLocation());
        double[] p = ScreenRenderer.pictureBounds(rect, ScreenRenderer.insetOf(screen), player.aspect());
        return uv[0] >= p[0] && uv[0] <= p[2] && uv[1] >= p[1] && uv[1] <= p[3];
    }
}
