package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The shape of the crane camera: a tall tripod with a fulcrum, and a long truss arm that is 80 % in front of the fulcrum and
 * 20 % behind it; the remote head hangs under the tip, the operator's grip and monitor are at the rear. One place for the
 * numbers, so the picture, the model, the collision check and the click on the grip all agree.
 */
public final class CraneGeom {
    /** Height of the fulcrum above the base block's floor, and the arm's length in front of and behind it (blocks). */
    public static final double FULCRUM_H = 2.0, FRONT = 4.8, REAR = 1.2, HANG = 0.4;
    public static final float MIN_PITCH = -25F, MAX_PITCH = 50F;
    /** The operator lets go when further than this (blocks, level) from the fulcrum. */
    public static final double LET_GO = 4.5;
    /** Largest angular speed (degrees per second) and acceleration (degrees per second squared) of the arm, and the follow rate (1/s). */
    public static final float MAX_SPEED = 60F, MAX_ACCEL = 180F, FOLLOW = 5F;

    private CraneGeom() {
    }

    public static Vec3 fulcrum(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + FULCRUM_H, base.getZ() + 0.5);
    }

    /** The direction the tip points: yaw in Minecraft's convention (0 = south), pitch up in degrees. */
    public static Vec3 dir(float yaw, float pitch) {
        double yr = Math.toRadians(yaw), ur = Math.toRadians(pitch);
        return new Vec3(-Math.sin(yr) * Math.cos(ur), Math.sin(ur), Math.cos(yr) * Math.cos(ur));
    }

    /** The arm's up direction (perpendicular to its axis, in its vertical plane). */
    public static Vec3 up(float yaw, float pitch) {
        double yr = Math.toRadians(yaw), ur = Math.toRadians(pitch);
        return new Vec3(Math.sin(yr) * Math.sin(ur), Math.cos(ur), -Math.cos(yr) * Math.sin(ur));
    }

    public static Vec3 tip(BlockPos base, float yaw, float pitch) {
        return fulcrum(base).add(dir(yaw, pitch).scale(FRONT));
    }

    public static Vec3 rear(BlockPos base, float yaw, float pitch) {
        return fulcrum(base).subtract(dir(yaw, pitch).scale(REAR));
    }

    /** Where the remote head turns: under the tip, whatever the arm's pitch (the head keeps its own level). */
    public static Vec3 headPivot(BlockPos base, float yaw, float pitch) {
        return tip(base, yaw, pitch).add(0, -HANG, 0);
    }

    /** The grip bar the operator holds, under the rear end. */
    public static Vec3 grip(BlockPos base, float yaw, float pitch) {
        return rear(base, yaw, pitch).add(up(yaw, pitch).scale(-0.22));
    }

    public static AABB gripBox(BlockPos base, float yaw, float pitch) {
        return new AABB(grip(base, yaw, pitch), grip(base, yaw, pitch)).inflate(0.5);
    }

    public static float wrap(float a) {
        a %= 360F;
        return a >= 180F ? a - 360F : a < -180F ? a + 360F : a;
    }

    /** The yaw that points the arm away from the operator through the fulcrum. */
    public static float yawFrom(BlockPos base, double ox, double oz) {
        Vec3 f = fulcrum(base);
        return (float) Math.toDegrees(Math.atan2(-(f.x - ox), f.z - oz));
    }

    /** Whether the arm at these angles would be inside a solid block: points along it, the head under its tip, not the tripod's own space. */
    public static boolean blocked(BlockGetter level, BlockPos base, float yaw, float pitch) {
        Vec3 f = fulcrum(base), a = dir(yaw, pitch);
        for (double t = -REAR; t <= FRONT + 1e-6; t += 0.4) {
            if (hits(level, base, f.add(a.scale(t)))) {
                return true;
            }
        }
        Vec3 head = headPivot(base, yaw, pitch);
        return hits(level, base, head) || hits(level, base, head.add(0, -0.15, 0));
    }

    private static boolean hits(BlockGetter level, BlockPos base, Vec3 p) {
        BlockPos bp = BlockPos.containing(p);
        if (bp.getX() == base.getX() && bp.getZ() == base.getZ() && bp.getY() >= base.getY() && bp.getY() <= base.getY() + 2) {
            return false;   // the tripod's own space
        }
        var shape = level.getBlockState(bp).getCollisionShape(level, bp);
        if (shape.isEmpty()) {
            return false;
        }
        for (AABB box : shape.toAabbs()) {
            if (box.move(bp).inflate(0.04).contains(p)) {
                return true;
            }
        }
        return false;
    }
}
