package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The crane camera's wiring: taking hold and letting go, the head by the operator's scroll wheel, and the arm's state sent
 * to the players who can see it (only when it changes, at most once a tick).
 */
public final class CraneNet {
    public static final ResourceLocation STATE = DirectorSystem.id("crane_state");
    public static final ResourceLocation GRAB = DirectorSystem.id("crane_grab");
    public static final ResourceLocation HEAD = DirectorSystem.id("crane_head");
    /** Who holds which crane (one crane per person). */
    private static final Map<UUID, CameraBlockEntity> HELD = new ConcurrentHashMap<>();
    /** State packets sent (for the self-test). */
    public static volatile int sent;

    private CraneNet() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(GRAB, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            server.execute(() -> {
                if (player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof CameraBlockEntity c && c.isCrane()) {
                    grab(c, player);
                }
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(HEAD, (server, player, handler, buf, sender) -> {
            BlockPos pos = buf.readBlockPos();
            boolean tilt = buf.readBoolean();
            int dir = buf.readByte();
            server.execute(() -> {
                if (player.level().isLoaded(pos) && player.level().getBlockEntity(pos) instanceof CameraBlockEntity c && c.isCrane() && player.getUUID().equals(c.operator)) {
                    head(c, tilt, dir);
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var c = HELD.get(handler.getPlayer().getUUID());
            if (c != null) {
                release(c, null, "logged out");
            }
        });
    }

    /** Right-click on the grip: take hold, or let go if this player already holds it. Returns whether the player holds it now. */
    public static boolean grab(CameraBlockEntity c, ServerPlayer p) {
        c.ensureArm();
        if (p.getUUID().equals(c.operator)) {
            release(c, p, "let go");
            return false;
        }
        if (c.operator != null) {
            p.displayClientMessage(Component.translatable("message.minecraft_live_director_system.crane.busy"), true);
            return false;
        }
        if (p.isSpectator() || c.getLevel() != p.level() || CraneGeom.gripBox(c.getBlockPos(), c.armYaw, c.armPitch).distanceToSqr(p.getEyePosition()) > 5.0 * 5.0) {
            return false;
        }
        var other = HELD.get(p.getUUID());
        if (other != null) {
            release(other, p, "another crane");
        }
        c.operator = p.getUUID();
        HELD.put(p.getUUID(), c);
        c.armYawV = c.armPitchV = 0;
        p.displayClientMessage(Component.translatable("message.minecraft_live_director_system.crane.hold"), true);
        broadcast(c);
        return true;
    }

    /** Why the operator must let go now, or null. {@code p} is null when the operator is not online. */
    public static String releaseReason(CameraBlockEntity c, ServerPlayer p) {
        if (p == null) {
            return "logged out";
        }
        if (!p.isAlive()) {
            return "died";
        }
        if (p.level() != c.getLevel()) {
            return "changed dimension";
        }
        if (p.isShiftKeyDown()) {
            return "sneaking";
        }
        if (p.isSpectator()) {
            return "spectator";
        }
        var f = CraneGeom.fulcrum(c.getBlockPos());
        if (Math.hypot(p.getX() - f.x, p.getZ() - f.z) > CraneGeom.LET_GO) {
            return "walked away";
        }
        return null;
    }

    /** The brake goes on: the arm stays where it is. */
    public static void release(CameraBlockEntity c, ServerPlayer p, String reason) {
        if (c.operator != null) {
            HELD.remove(c.operator, c);
        }
        c.operator = null;
        c.armYawV = c.armPitchV = 0;
        c.setChanged();
        broadcast(c);
        if (p != null && !reason.equals("logged out") && !reason.equals("died")) {
            p.displayClientMessage(Component.translatable("message.minecraft_live_director_system.crane.let_go"), true);
        }
    }

    static void forget(CameraBlockEntity c) {
        if (c.operator != null) {
            HELD.remove(c.operator, c);
        }
    }

    /** The operator's scroll wheel: zoom, or tilt with the modifier. The desk's own camera control can still move it afterwards (the last input wins). */
    public static void head(CameraBlockEntity c, boolean tilt, int dir) {
        if (c.desk == null || !(c.getLevel().getBlockEntity(c.desk) instanceof DeskBlockEntity d) || !c.getBlockPos().equals(d.camPos(c.slot))) {
            return;
        }
        if (tilt) {
            d.rig(c.slot, Float.NaN, d.tilt[c.slot] + dir * 2.5F, Float.NaN, Float.NaN);
        } else {
            d.rig(c.slot, Float.NaN, Float.NaN, d.zoom[c.slot] + dir * 0.04F, Float.NaN);
        }
    }

    /** The arm's state to everyone who can see it. */
    public static void broadcast(CameraBlockEntity c) {
        if (!(c.getLevel() instanceof ServerLevel sl)) {
            return;
        }
        for (ServerPlayer p : PlayerLookup.tracking(sl, c.getBlockPos())) {
            var buf = PacketByteBufs.create();
            buf.writeBlockPos(c.getBlockPos());
            buf.writeFloat(c.armYaw);
            buf.writeFloat(c.armPitch);
            buf.writeBoolean(c.operator != null);
            if (c.operator != null) {
                buf.writeUUID(c.operator);
            }
            ServerPlayNetworking.send(p, STATE, buf);
            sent++;
        }
    }
}
