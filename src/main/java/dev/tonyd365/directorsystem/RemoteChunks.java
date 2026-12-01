package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The chunks around a far camera, for a player whose client asks for the camera's picture, in addition to the chunks of the
 * player's own view distance. The server tells the client which slot of its chunk store each far chunk goes in (before the chunk),
 * sends the chunks at a limited rate, and then treats the player as a watcher of them: block, block entity and light updates and the
 * entities in them follow (see the ChunkMap and TrackedEntity mixins). A chunk is only ever "forgotten" by an explicit packet from
 * here, never by the vanilla view change (the client ignores that one for far chunks).
 */
public final class RemoteChunks {
    public static final ResourceLocation WANT = DirectorSystem.id("remote_want");
    public static final ResourceLocation SLOTS = DirectorSystem.id("remote_slots");
    public static final ResourceLocation FORGET = DirectorSystem.id("remote_forget");
    /** Client store slots for far chunks (the server never gives out more). */
    public static final int MAX_SLOTS = 1024;
    private static final TicketType<BlockPos> TICKET = TicketType.create("directorsystem_remote", Comparator.comparingLong(BlockPos::asLong));

    private record Key(ResourceKey<Level> dim, long camera) {
    }

    private static final class Area {
        final BlockPos camera, desk;
        final int slot;
        final List<Long> chunks = new ArrayList<>();
        long lastWant;

        Area(BlockPos camera, BlockPos desk, int slot) {
            this.camera = camera;
            this.desk = desk;
            this.slot = slot;
        }
    }

    private static final class State {
        ResourceKey<Level> dim;
        final Map<BlockPos, Area> areas = new HashMap<>();
        final Map<Long, Integer> slotOf = new HashMap<>(), refs = new HashMap<>();
        final BitSet used = new BitSet(MAX_SLOTS);
        final ArrayDeque<Long> pending = new ArrayDeque<>();
        final Set<Long> sent = ConcurrentHashMap.newKeySet();
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    /** Per far camera on the server: how many players watch it (the first adds the chunk ticket, the last takes it away). */
    private static final Map<Key, Integer> USERS = new HashMap<>();
    /** Chunk packets sent (for the self-test). */
    public static volatile int packetsSent;

    private RemoteChunks() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(WANT, (server, player, handler, buf, sender) -> {
            BlockPos desk = buf.readBlockPos();
            int slot = buf.readByte();
            server.execute(() -> want(player, desk, slot));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> releaseAll(handler.getPlayer()));
        net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> releaseAll(player));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> releaseAll(old));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(RemoteChunks::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var p : new ArrayList<>(server.getPlayerList().getPlayers())) {
                releaseAll(p);
            }
        });
    }

    /** True while this player watches the far chunk (it has been sent): used by the ChunkMap and TrackedEntity mixins. */
    public static boolean watches(UUID player, long chunk) {
        State s = STATES.get(player);
        return s != null && s.sent.contains(chunk);
    }

    public static boolean anyWatchers() {
        return !STATES.isEmpty();
    }

    public static int areaCount(UUID player) {
        State s = STATES.get(player);
        return s == null ? 0 : s.areas.size();
    }

    public static int sentCount(UUID player) {
        State s = STATES.get(player);
        return s == null ? 0 : s.sent.size();
    }

    public static synchronized int serverAreas() {
        return USERS.size();
    }

    // ---- a request ----

    /** A client says it wants the picture of the camera on input {@code slot} of the desk: start or refresh its far area. */
    public static synchronized void want(ServerPlayer p, BlockPos deskPos, int slot) {
        var cfg = DirectorConfig.get();
        if (!cfg.remoteChunks || slot < 0 || slot >= DeskBlockEntity.SLOTS || !(p.level() instanceof ServerLevel level) || !level.isLoaded(deskPos)
                || !(level.getBlockEntity(deskPos) instanceof DeskBlockEntity d) || p.distanceToSqr(deskPos.getX() + 0.5, deskPos.getY(), deskPos.getZ() + 0.5) > (double) cfg.remoteDeskRange * cfg.remoteDeskRange) {
            return;
        }
        BlockPos cam = d.camPos(slot);
        if (cam == null || d.status[slot] != DeskBlockEntity.OK || d.men[slot] != null || !(level.getBlockEntity(cam) instanceof CameraBlockEntity)) {
            return;
        }
        State st = STATES.computeIfAbsent(p.getUUID(), k -> new State());
        if (st.dim != null && !st.dim.equals(level.dimension())) {
            releaseAll(p);
            st = STATES.computeIfAbsent(p.getUUID(), k -> new State());
        }
        st.dim = level.dimension();
        long now = level.getServer().getTickCount();
        Area a = st.areas.get(cam);
        if (a != null) {
            a.lastWant = now;
            return;
        }
        Key key = new Key(level.dimension(), cam.asLong());
        if (st.areas.size() >= cfg.remoteCamerasPerPlayer || (!USERS.containsKey(key) && USERS.size() >= cfg.remoteAreasPerServer)) {
            return;
        }
        a = new Area(cam.immutable(), deskPos.immutable(), slot);
        a.lastWant = now;
        int r = cfg.remoteRadius;
        ChunkPos c0 = new ChunkPos(cam);
        // nearest first: the camera's own chunk comes before the edge of the area
        for (int ring = 0; ring <= r; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                        a.chunks.add(ChunkPos.asLong(c0.x + dx, c0.z + dz));
                    }
                }
            }
        }
        // the client's slots first, then the chunks
        List<long[]> claims = new ArrayList<>();
        for (long chunk : a.chunks) {
            if (st.refs.merge(chunk, 1, Integer::sum) == 1) {
                int slotIndex = st.used.nextClearBit(0);
                if (slotIndex >= MAX_SLOTS) {
                    st.refs.merge(chunk, -1, Integer::sum);
                    continue;
                }
                st.used.set(slotIndex);
                st.slotOf.put(chunk, slotIndex);
                claims.add(new long[] {chunk, slotIndex});
                st.pending.add(chunk);
            }
        }
        if (!claims.isEmpty()) {
            var buf = PacketByteBufs.create();
            buf.writeVarInt(claims.size());
            for (long[] c : claims) {
                buf.writeLong(c[0]);
                buf.writeVarInt((int) c[1]);
            }
            ServerPlayNetworking.send(p, SLOTS, buf);
        }
        st.areas.put(a.camera, a);
        if (USERS.merge(key, 1, Integer::sum) == 1) {
            level.getChunkSource().addRegionTicket(TICKET, c0, r + 1, a.camera);
        }
        entitiesChanged(level, p);
    }

    // ---- once per tick ----

    private static void tick(MinecraftServer server) {
        if (STATES.isEmpty()) {
            return;
        }
        var cfg = DirectorConfig.get();
        for (var e : new ArrayList<>(STATES.entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            State st = e.getValue();
            if (p == null || st.dim == null) {
                continue;
            }
            ServerLevel level = server.getLevel(st.dim);
            if (level == null || p.level() != level) {
                releaseAll(p);
                continue;
            }
            // the chunks, a few a tick
            int n = cfg.remoteChunksPerTick;
            while (n > 0 && !st.pending.isEmpty()) {
                long chunk = st.pending.peek();
                if (!st.slotOf.containsKey(chunk)) {
                    st.pending.poll();
                    continue;
                }
                LevelChunk lc = level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
                if (lc == null) {
                    break;   // not loaded yet (the ticket is loading it): try again next tick
                }
                st.pending.poll();
                p.connection.send(new ClientboundLevelChunkWithLightPacket(lc, level.getLightEngine(), null, null));
                st.sent.add(chunk);
                packetsSent++;
                n--;
                // the entities in it (and its block entities and light follow through the ChunkMap mixin)
            }
            if (server.getTickCount() % 20 == 0) {
                long now = server.getTickCount();
                for (Area a : new ArrayList<>(st.areas.values())) {
                    boolean stale = now - a.lastWant > cfg.remoteReleaseSeconds * 20L;
                    boolean gone = !level.isLoaded(a.desk) || !(level.getBlockEntity(a.desk) instanceof DeskBlockEntity d) || !a.camera.equals(d.camPos(a.slot))
                            || d.status[a.slot] != DeskBlockEntity.OK || !(level.getBlockEntity(a.camera) instanceof CameraBlockEntity)
                            || p.distanceToSqr(a.desk.getX() + 0.5, a.desk.getY(), a.desk.getZ() + 0.5) > (double) cfg.remoteDeskRange * cfg.remoteDeskRange * 4;
                    if (stale || gone) {
                        release(p, level, st, a);
                    }
                }
                if (st.areas.isEmpty() && st.pending.isEmpty()) {
                    STATES.remove(p.getUUID(), st);
                }
            }
            if (!st.sent.isEmpty() && server.getTickCount() % 5 == 0) {
                entitiesChanged(level, p);   // entities that walked in or out of the far chunks
            }
        }
    }

    // ---- letting go ----

    private static synchronized void release(ServerPlayer p, ServerLevel level, State st, Area a) {
        st.areas.remove(a.camera);
        List<Long> forget = new ArrayList<>();
        for (long chunk : a.chunks) {
            if (st.refs.merge(chunk, -1, Integer::sum) <= 0) {
                st.refs.remove(chunk);
                Integer slot = st.slotOf.remove(chunk);
                if (slot != null) {
                    st.used.clear(slot);
                }
                st.sent.remove(chunk);
                forget.add(chunk);
            }
        }
        if (!forget.isEmpty() && p.connection != null) {
            var buf = PacketByteBufs.create();
            buf.writeVarInt(forget.size());
            forget.forEach(buf::writeLong);
            ServerPlayNetworking.send(p, FORGET, buf);
            // a chunk that is also in the player's own view must stay there: the client dropped it with the far chunk, so it is sent again
            for (long chunk : forget) {
                ChunkPos cp = new ChunkPos(chunk);
                if (level.getChunkSource().chunkMap.getPlayers(cp, false).contains(p)) {
                    LevelChunk lc = level.getChunkSource().getChunkNow(cp.x, cp.z);
                    if (lc != null) {
                        p.connection.send(new ClientboundLevelChunkWithLightPacket(lc, level.getLightEngine(), null, null));
                    }
                }
            }
        }
        Key key = new Key(level.dimension(), a.camera.asLong());
        Integer users = USERS.get(key);
        if (users != null && users <= 1) {
            USERS.remove(key);
            level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(a.camera), DirectorConfig.get().remoteRadius + 1, a.camera);
        } else if (users != null) {
            USERS.put(key, users - 1);
        }
        entitiesChanged(level, p);
    }

    /** Everything a player watches is let go (disconnect, respawn, another dimension, server stopping). */
    public static synchronized void releaseAll(ServerPlayer p) {
        State st = STATES.remove(p.getUUID());
        if (st == null || st.dim == null || p.getServer() == null) {
            return;
        }
        ServerLevel level = p.getServer().getLevel(st.dim);
        if (level == null) {
            return;
        }
        for (Area a : new ArrayList<>(st.areas.values())) {
            st.areas.remove(a.camera);
            Key key = new Key(st.dim, a.camera.asLong());
            Integer users = USERS.get(key);
            if (users != null && users <= 1) {
                USERS.remove(key);
                level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(a.camera), DirectorConfig.get().remoteRadius + 1, a.camera);
            } else if (users != null) {
                USERS.put(key, users - 1);
            }
        }
        st.sent.clear();
        if (p.connection != null && p.isAlive() && p.level() == level) {
            // the client forgets its far chunks (a respawn or a new dimension makes a new store anyway)
            var buf = PacketByteBufs.create();
            buf.writeVarInt(st.slotOf.size());
            st.slotOf.keySet().forEach(buf::writeLong);
            try {
                ServerPlayNetworking.send(p, FORGET, buf);
            } catch (Exception ignored) {
                // the connection is going away
            }
            entitiesChanged(level, p);
        }
    }

    /** The tracked entities decide again who sees them (after a far area came or went, and as entities move). */
    private static void entitiesChanged(ServerLevel level, ServerPlayer p) {
        var map = ((dev.tonyd365.directorsystem.mixin.ChunkMapAccessor) level.getChunkSource().chunkMap).directorsystem$entityMap();
        for (var tracked : map.values()) {
            ((dev.tonyd365.directorsystem.mixin.TrackedEntityInvoker) tracked).directorsystem$updatePlayer(p);
        }
    }
}
