package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the chunk of every paired camera loaded (a camera can be up to 512 blocks from its desk, far beyond anyone's view
 * distance). One ticket per camera (its value is the camera's position, so cameras in the same chunk count separately and the
 * chunk lives while any of them is paired). Nothing is saved: after a restart each desk makes its tickets again when it loads,
 * from the cameras it has saved. A ticket goes when its camera is unpaired or broken, when the desk is broken or unloaded, and while
 * nobody is online. At most {@code maxLoadedCameras} cameras on the server are kept.
 */
public final class CameraTickets {
    public static final TicketType<BlockPos> TYPE = TicketType.create("directorsystem_camera", Comparator.comparingLong(BlockPos::asLong));
    /** Entity ticking in the camera's chunk, loaded around it. */
    private static final int RADIUS = 2;

    private record Key(ResourceKey<Level> dim, long camera) {
    }

    private record Rec(ServerLevel level, BlockPos camera, BlockPos desk) {
    }

    private static final Map<Key, Rec> ACTIVE = new HashMap<>();
    private static boolean warned;

    private CameraTickets() {
    }

    /** How many cameras are being kept loaded now. */
    public static synchronized int count() {
        return ACTIVE.size();
    }

    public static synchronized boolean holds(ServerLevel level, BlockPos camera) {
        return ACTIVE.containsKey(new Key(level.dimension(), camera.asLong()));
    }

    /** Brings this desk's tickets in line with the cameras it has paired now. */
    public static synchronized void sync(DeskBlockEntity d) {
        if (!(d.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var cfg = DirectorConfig.get();
        Set<BlockPos> want = new HashSet<>();
        if (cfg.keepCamerasLoaded && level.getServer().getPlayerCount() > 0) {
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                BlockPos p = d.camPos(i);
                if (p != null && d.men[i] == null) {
                    want.add(p);
                }
            }
        }
        // drop what this desk no longer wants
        var it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Rec r = e.getValue();
            if (r.level == level && r.desk.equals(d.getBlockPos()) && !want.contains(r.camera)) {
                r.level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(r.camera), RADIUS, r.camera);
                it.remove();
            }
        }
        for (BlockPos p : want) {
            Key k = new Key(level.dimension(), p.asLong());
            if (ACTIVE.containsKey(k)) {
                continue;
            }
            if (ACTIVE.size() >= cfg.maxLoadedCameras) {
                if (!warned) {
                    warned = true;
                    DirectorSystem.LOGGER.warn("More than {} cameras: the others are not kept loaded (config maxLoadedCameras)", cfg.maxLoadedCameras);
                }
                continue;
            }
            level.getChunkSource().addRegionTicket(TYPE, new ChunkPos(p), RADIUS, p.immutable());
            ACTIVE.put(k, new Rec(level, p.immutable(), d.getBlockPos().immutable()));
        }
    }

    /** The desk is gone (broken or unloaded): all its tickets go. */
    public static synchronized void release(DeskBlockEntity d) {
        var it = ACTIVE.values().iterator();
        while (it.hasNext()) {
            Rec r = it.next();
            if (r.level == d.getLevel() && r.desk.equals(d.getBlockPos())) {
                r.level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(r.camera), RADIUS, r.camera);
                it.remove();
            }
        }
    }

    /** Every ticket goes (nobody online, or the server is stopping). */
    public static synchronized void releaseAll() {
        for (Rec r : ACTIVE.values()) {
            r.level.getChunkSource().removeRegionTicket(TYPE, new ChunkPos(r.camera), RADIUS, r.camera);
        }
        ACTIVE.clear();
        warned = false;
    }

    /** Once a second: tickets go while nobody is online and come back when someone is. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        boolean online = server.getPlayerCount() > 0;
        if (!online && count() > 0) {
            releaseAll();
        } else if (online && count() == 0) {
            for (DeskBlockEntity d : AudioRelay.DESKS) {
                sync(d);
            }
        }
    }
}
