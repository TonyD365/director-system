package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.RemoteChunks;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The client's half of far camera chunks: the slot of its chunk store each far chunk lives in (chosen by the server), asking for a
 * camera's area, and what a picture says while the chunks are not there. Drawing them needs Sodium: the vanilla renderer has one
 * set of sections centred on the player, so far cameras are not supported there.
 */
public final class RemoteClient {
    /** chunk (ChunkPos.asLong) to its slot in the store; read by the chunk store mixins. */
    public static final Map<Long, Integer> SLOT = new ConcurrentHashMap<>();
    /** True while this class itself drops a chunk (the mixin lets that through). */
    public static volatile boolean dropping;
    private static final Map<Long, Long> LAST_SENT = new HashMap<>(), SINCE = new HashMap<>();
    private static ClientLevel level;
    private static boolean hinted;
    private static final boolean SODIUM = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium");

    private RemoteClient() {
    }

    /** Far cameras can be drawn: Sodium is installed (it draws sections by position, not around one centre). */
    public static boolean supported() {
        return SODIUM;
    }

    /** Called every client tick: a new world or dimension means a new chunk store, with none of the slots. */
    static void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            SLOT.clear();
            LAST_SENT.clear();
            SINCE.clear();
        }
    }

    /** Whether a block is further than the player's own view reaches (so its chunks come only as a far area). */
    public static boolean isFar(Minecraft mc, BlockPos p) {
        int r = mc.options.getEffectiveRenderDistance() - 1;
        return Math.max(Math.abs((p.getX() >> 4) - mc.player.chunkPosition().x), Math.abs((p.getZ() >> 4) - mc.player.chunkPosition().z)) > r;
    }

    /** Asks the server for the chunks around the camera on this input; at most once a second, and again as long as the picture is wanted. */
    public static void want(BlockPos desk, int slot) {
        long key = desk.asLong() * 64 + slot, now = System.currentTimeMillis();
        SINCE.putIfAbsent(key, now);
        if (now - LAST_SENT.getOrDefault(key, 0L) < 1000) {
            return;
        }
        LAST_SENT.put(key, now);
        var buf = PacketByteBufs.create();
        buf.writeBlockPos(desk);
        buf.writeByte(slot);
        ClientPlayNetworking.send(RemoteChunks.WANT, buf);
    }

    /** The picture has what it needs: the wait starts again next time. */
    public static void arrived(BlockPos desk, int slot) {
        SINCE.remove(desk.asLong() * 64 + slot);
    }

    /** What a camera's picture says while its chunks are not here. */
    public static String notice(BlockPos desk, int slot) {
        Long since = SINCE.get(desk.asLong() * 64 + slot);
        return since != null && System.currentTimeMillis() - since < 8000 ? "LOADING THE VIEW" : "OUT OF VIEW DISTANCE";
    }

    /** One chat hint per session, when the player actually looks at such a camera. */
    public static void hint(Minecraft mc) {
        if (!hinted && mc.gui != null) {
            hinted = true;
            mc.gui.getChat().addMessage(Component.translatable("message.minecraft_live_director_system.remote.sodium"));
        }
    }

    // ---- from the server ----

    /** The slots come before the chunks: a chunk that is already in the ring (it is in the player's own view) is dropped there first and arrives again. */
    static void claim(Minecraft mc, long[] chunks, int[] slots) {
        if (mc.level == null) {
            return;
        }
        for (int i = 0; i < chunks.length; i++) {
            int x = ChunkPos.getX(chunks[i]), z = ChunkPos.getZ(chunks[i]);
            if (!SLOT.containsKey(chunks[i])) {
                dropping = true;
                try {
                    mc.level.getChunkSource().drop(x, z);
                } finally {
                    dropping = false;
                }
            }
            SLOT.put(chunks[i], slots[i]);
        }
    }

    static void forget(Minecraft mc, long[] chunks) {
        if (mc.level == null) {
            return;
        }
        for (long c : chunks) {
            if (SLOT.containsKey(c)) {
                int x = ChunkPos.getX(c), z = ChunkPos.getZ(c);
                dropping = true;
                try {
                    mc.level.getChunkSource().drop(x, z);
                    mc.level.getLightEngine().setLightEnabled(new ChunkPos(x, z), false);
                } finally {
                    dropping = false;
                }
                SLOT.remove(c);
            }
        }
    }
}
