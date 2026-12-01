package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.CameraKind;
import dev.tonyd365.directorsystem.CraneGeom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where a camera's head is and where its lens looks, from its block, kind and rig values (pan, tilt in degrees, track 0..1).
 * The renderer draws the head from this, and the feed is drawn from the lens, so the picture is what the model points at.
 */
public final class CameraRig {
    /** Head pivot (the point the head turns about) and boom pivot, in world coordinates. */
    public final Vec3 pivot, boomPivot;
    /** Head direction in Minecraft's convention (yaw 0 = south, pitch positive = down). */
    public final float yaw, pitch;
    /** Jib boom: yaw and pitch up in degrees. */
    public final float boomYaw, boomUp;
    public final Vec3 lens;

    private CameraRig(Vec3 pivot, Vec3 boomPivot, float yaw, float pitch, float boomYaw, float boomUp) {
        this(pivot, boomPivot, yaw, pitch, boomYaw, boomUp, 1F);
    }

    private CameraRig(Vec3 pivot, Vec3 boomPivot, float yaw, float pitch, float boomYaw, float boomUp, float scale) {
        this.pivot = pivot;
        this.boomPivot = boomPivot;
        this.yaw = yaw;
        this.pitch = pitch;
        this.boomYaw = boomYaw;
        this.boomUp = boomUp;
        Vector3f v = new Quaternionf().rotationY((float) Math.toRadians(180 - yaw)).rotateX((float) Math.toRadians(-pitch)).transform(new Vector3f(0, 0.19F * scale, -0.95F * scale));
        this.lens = pivot.add(v.x, v.y, v.z);
    }

    public static final double SLIDE = 2.4, BOOM = 2.2;

    /** The crane's head: under the arm's tip, turned with the arm (pan is on top of the arm's yaw) but level whatever the arm's pitch. */
    public static CameraRig crane(BlockPos p, float armYaw, float armPitch, float pan, float tilt) {
        return new CameraRig(CraneGeom.headPivot(p, armYaw, armPitch), CraneGeom.fulcrum(p), armYaw + pan, -tilt, armYaw, armPitch, CRANE_HEAD);
    }

    /** The remote head on the crane is a smaller one than on a tripod. */
    public static final float CRANE_HEAD = 0.7F;

    public static CameraRig of(CameraKind kind, BlockPos p, Direction f, float pan, float tilt, float track) {
        Vec3 c = new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        float base = f.toYRot();
        switch (kind) {
            case SLIDER -> {
                Direction right = f.getClockWise();
                double off = (track - 0.5) * SLIDE;
                return new CameraRig(c.add(right.getStepX() * off, 6.5 / 16, right.getStepZ() * off), null, base + pan, -tilt, 0, 0);
            }
            case JIB -> {
                Vec3 bp = c.add(0, 13.0 / 16, 0);
                float yaw = base + pan, up = (track - 0.4F) * 60F;
                double yr = Math.toRadians(yaw), ur = Math.toRadians(up);
                Vec3 tip = bp.add(-Math.sin(yr) * Math.cos(ur) * BOOM, Math.sin(ur) * BOOM, Math.cos(yr) * Math.cos(ur) * BOOM);
                return new CameraRig(tip.add(0, -0.15, 0), bp, yaw, -tilt, yaw, up);
            }
            case CRANE -> {
                return crane(p, base, 0, pan, tilt);
            }
            default -> {
                return new CameraRig(c.add(0, 12.0 / 16, 0), null, base + pan, -tilt, 0, 0);
            }
        }
    }
}
