package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Remembers which desk (and which of its eight inputs) this camera's transmitter is paired to. */
public class CameraBlockEntity extends BlockEntity {
    public BlockPos desk;
    public int slot;
    // ---- crane only: the arm (yaw in Minecraft's convention, pitch up, degrees) and who holds it ----
    /** Server: the truth. Client: the newest state received; the one before it is kept for smooth drawing. */
    public float armYaw, armPitch, armYawV, armPitchV, armYawO, armPitchO;
    public UUID operator;
    private boolean armInit;
    /** Client: the game time the newest state arrived; it is blended in over one tick, then rests. */
    private long armStamp;

    public CameraBlockEntity(BlockPos pos, BlockState state) {
        super(DirectorSystem.CAMERA_BE, pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        if (desk != null) {
            tag.putLong("desk", desk.asLong());
            tag.putInt("slot", slot);
        }
        if (armInit) {
            // the arm stays where it was left; who held it is not kept (nobody is online after a restart)
            tag.putFloat("armYaw", armYaw);
            tag.putFloat("armPitch", armPitch);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        desk = tag.contains("desk") ? BlockPos.of(tag.getLong("desk")) : null;
        slot = tag.getInt("slot");
        if (tag.contains("armYaw")) {
            armInit = true;
            armYaw = armYawO = tag.getFloat("armYaw");
            armPitch = armPitchO = tag.getFloat("armPitch");
        }
        operator = tag.hasUUID("operator") ? tag.getUUID("operator") : null;
    }

    public boolean isCrane() {
        return getBlockState().getBlock() instanceof CameraBlock cb && cb.kind == CameraKind.CRANE;
    }

    /** A crane that has not been touched yet points where its block faces. */
    public void ensureArm() {
        if (!armInit && isCrane()) {
            armInit = true;
            armYaw = armYawO = getBlockState().getValue(CameraBlock.FACING).toYRot();
            armPitch = armPitchO = 0;
        }
    }

    /** The arm as drawn, between the last two states received (client). */
    public float armYaw(float partial) {
        return armYawO + CraneGeom.wrap(armYaw - armYawO) * blend(partial);
    }

    public float armPitch(float partial) {
        return armPitchO + (armPitch - armPitchO) * blend(partial);
    }

    private float blend(float partial) {
        return level == null ? 1F : Math.max(0F, Math.min(1F, level.getGameTime() + partial - armStamp));
    }

    /** The newest state from the server (client). */
    public void applyState(float yaw, float pitch, UUID op) {
        ensureArm();
        float drawnYaw = armYaw(0F), drawnPitch = armPitch(0F);   // where it is drawn now: blend on from there
        armYawO = drawnYaw;
        armPitchO = drawnPitch;
        armStamp = level == null ? 0 : level.getGameTime();
        armYaw = yaw;
        armPitch = pitch;
        operator = op;
    }

    /** One tick on the server: follow whoever holds the arm. */
    public void serverTick() {
        if (operator == null || !(level instanceof net.minecraft.server.level.ServerLevel sl)) {
            return;
        }
        ensureArm();
        var p = sl.getServer().getPlayerList().getPlayer(operator);
        String reason = CraneNet.releaseReason(this, p);
        if (reason != null) {
            CraneNet.release(this, p, reason);
            return;
        }
        follow(p.getX(), p.getZ(), p.getXRot());
    }

    /**
     * The arm follows an operator standing at (ox, oz) and looking at this pitch (down is positive): yaw points away from the
     * operator through the fulcrum, pitch is the look pitch (rear down, tip up). Critically damped, limited in speed and
     * acceleration, and it stops at the last free angle in front of a solid block.
     */
    public void follow(double ox, double oz, float lookPitch) {
        ensureArm();
        Vec3 f = CraneGeom.fulcrum(worldPosition);
        float tYaw = Math.hypot(f.x - ox, f.z - oz) > 0.3 ? CraneGeom.yawFrom(worldPosition, ox, oz) : armYaw;
        float tPitch = Math.max(CraneGeom.MIN_PITCH, Math.min(CraneGeom.MAX_PITCH, lookPitch));
        float[] y = damp(armYaw, armYawV, CraneGeom.wrap(tYaw - armYaw));
        float[] pt = damp(armPitch, armPitchV, tPitch - armPitch);
        float ny = y[0], np = Math.max(CraneGeom.MIN_PITCH, Math.min(CraneGeom.MAX_PITCH, pt[0]));
        float oy = armYaw, op = armPitch;
        if (!CraneGeom.blocked(level, worldPosition, ny, np)) {
            armYaw = CraneGeom.wrap(ny);
            armPitch = np;
            armYawV = y[1];
            armPitchV = pt[1];
        } else if (!CraneGeom.blocked(level, worldPosition, ny, armPitch)) {
            armYaw = CraneGeom.wrap(ny);
            armYawV = y[1];
            armPitchV = 0;
        } else if (!CraneGeom.blocked(level, worldPosition, armYaw, np)) {
            armPitch = np;
            armPitchV = pt[1];
            armYawV = 0;
        } else {
            armYawV = armPitchV = 0;
        }
        if (armYaw != oy || armPitch != op) {
            setChanged();
            CraneNet.broadcast(this);
        }
    }

    private static float[] damp(float cur, float v, float err) {
        float dt = 0.05F, w = CraneGeom.FOLLOW;
        float a = Math.max(-CraneGeom.MAX_ACCEL, Math.min(CraneGeom.MAX_ACCEL, w * w * err - 2 * w * v));
        v = Math.max(-CraneGeom.MAX_SPEED, Math.min(CraneGeom.MAX_SPEED, v + a * dt));
        return new float[] {cur + v * dt, v};
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        CraneNet.forget(this);
    }

    /** Tells the clients which desk and input this camera is on (they need it to draw the camera at its rig position). */
    public void sync() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag);
        if (operator != null) {
            tag.putUUID("operator", operator);
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
