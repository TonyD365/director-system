package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Control mode: a player takes a camera from the control unit and steers its head with the mouse (their own view and body stay put).
 * One player per camera; it ends when the player lets go, sneaks, walks more than 8 blocks from the unit, dies, changes dimension or
 * leaves, or when the unit, the desk or the camera goes away.
 */
public final class CamControl {
    public static final ResourceLocation STATE = DirectorSystem.id("cam_control"), MOVE = DirectorSystem.id("cam_move"), END = DirectorSystem.id("cam_end");
    public static final double RANGE = 8;

    public record Session(BlockPos unit, BlockPos desk, int slot, ResourceKey<Level> dim) {
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private CamControl() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(MOVE, (server, player, handler, buf, sender) -> {
            float pan = buf.readFloat(), tilt = buf.readFloat(), zoom = buf.readFloat(), track = buf.readFloat();
            server.execute(() -> move(player, pan, tilt, zoom, track));
        });
        ServerPlayNetworking.registerGlobalReceiver(END, (server, player, handler, buf, sender) -> server.execute(() -> end(player)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.getPlayer().getUUID()));
        net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> end(player));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> end(now));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(CamControl::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> SESSIONS.clear());
    }

    public static Session session(UUID player) {
        return SESSIONS.get(player);
    }

    /** The CONTROL key: takes the unit's selected camera, or lets go if this player is controlling. Returns whether they control it now. */
    public static boolean toggle(ServerPlayer p, CcuBlockEntity unit) {
        if (SESSIONS.containsKey(p.getUUID())) {
            end(p);
            return false;
        }
        DeskBlockEntity d = unit.desk();
        if (d == null) {
            return false;
        }
        int slot = d.ctrlSel;
        if (d.camPos(slot) == null || d.status[slot] != DeskBlockEntity.OK) {
            p.displayClientMessage(Component.translatable("message.minecraft_live_director_system.control.nocamera", slot + 1), true);
            return false;
        }
        for (Session s : SESSIONS.values()) {
            if (s.slot == slot && s.desk.equals(d.getBlockPos()) && s.dim.equals(p.level().dimension())) {
                p.displayClientMessage(Component.translatable("message.minecraft_live_director_system.control.busy", slot + 1), true);
                return false;
            }
        }
        Session s = new Session(unit.getBlockPos().immutable(), d.getBlockPos().immutable(), slot, p.level().dimension());
        SESSIONS.put(p.getUUID(), s);
        send(p, s);
        return true;
    }

    /** Why this player must let go now, or null. */
    public static String endReason(ServerPlayer p, Session s) {
        if (!p.isAlive()) {
            return "died";
        }
        if (!p.level().dimension().equals(s.dim)) {
            return "changed dimension";
        }
        if (p.isShiftKeyDown()) {
            return "sneaking";
        }
        if (p.distanceToSqr(Vec3.atCenterOf(s.unit)) > RANGE * RANGE) {
            return "walked away";
        }
        if (!(p.level().getBlockEntity(s.unit) instanceof CcuBlockEntity u) || !s.desk.equals(u.desk)) {
            return "unit gone";
        }
        if (!(p.level().getBlockEntity(s.desk) instanceof DeskBlockEntity d) || d.camPos(s.slot) == null || d.status[s.slot] != DeskBlockEntity.OK) {
            return "camera gone";
        }
        return null;
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : new ArrayList<>(SESSIONS.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Session s = SESSIONS.get(id);
            if (p == null) {
                SESSIONS.remove(id);
            } else if (s != null && endReason(p, s) != null) {
                end(p);
            }
        }
    }

    public static void end(ServerPlayer p) {
        if (SESSIONS.remove(p.getUUID()) != null) {
            send(p, null);
        }
    }

    public static void move(ServerPlayer p, float pan, float tilt, float zoom, float track) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || !Float.isFinite(pan + tilt + zoom + track) || !(p.level().getBlockEntity(s.desk) instanceof DeskBlockEntity d)) {
            return;
        }
        d.steer(s.slot, limit(pan, 90), limit(tilt, 60), limit(zoom, 1), limit(track, 1));
    }

    private static float limit(float v, float max) {
        return Math.max(-max, Math.min(max, v));
    }

    private static void send(ServerPlayer p, Session s) {
        if (p.connection == null) {
            return;
        }
        var buf = PacketByteBufs.create();
        buf.writeBoolean(s != null);
        if (s != null) {
            buf.writeBlockPos(s.desk);
            buf.writeByte(s.slot);
        }
        try {
            ServerPlayNetworking.send(p, STATE, buf);
        } catch (Exception ignored) {
            // the connection is going away
        }
    }
}
