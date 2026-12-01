package dev.tonyd365.directorsystem;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sound for the HTTP output. A client that serves pictures to OBS also serves sound: it tells the server it is
 * listening, and the server sends it the sounds the microphones hear (bus 0..31 = one camera, bus 32 = program), which
 * the client mixes into a WAV stream (see client/AudioMixer).
 */
public final class AudioNet {
    public static final ResourceLocation LISTEN = DirectorSystem.id("audio_listen");
    public static final ResourceLocation EVENT = DirectorSystem.id("audio_event");
    public static final ResourceLocation PCM = DirectorSystem.id("audio_pcm");
    public static final int PROGRAM = DeskBlockEntity.SLOTS;
    private static final Set<UUID> LISTENERS = ConcurrentHashMap.newKeySet();

    private AudioNet() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(LISTEN, (server, player, handler, buf, sender) -> {
            boolean on = buf.readBoolean();
            server.execute(() -> {
                if (on) {
                    LISTENERS.add(player.getUUID());
                } else {
                    LISTENERS.remove(player.getUUID());
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LISTENERS.remove(handler.getPlayer().getUUID()));
    }

    /** A sound a microphone heard, for the listening clients in this level. */
    public static void sendEvent(ServerLevel level, ResourceLocation sound, float volume, float pitch, int bus) {
        for (ServerPlayer p : level.players()) {
            if (LISTENERS.contains(p.getUUID())) {
                FriendlyByteBuf buf = PacketByteBufs.create();
                buf.writeResourceLocation(sound);
                buf.writeFloat(volume);
                buf.writeFloat(pitch);
                buf.writeByte(bus);
                ServerPlayNetworking.send(p, EVENT, buf);
            }
        }
    }

    /** One 20 ms frame (48 kHz, mono, 16 bit) a microphone heard, for the listening clients in this level. */
    public static void sendPcm(ServerLevel level, short[] frame, int bus) {
        for (ServerPlayer p : level.players()) {
            if (LISTENERS.contains(p.getUUID())) {
                FriendlyByteBuf buf = PacketByteBufs.create();
                buf.writeByte(bus);
                buf.writeVarInt(frame.length);
                for (short s : frame) {
                    buf.writeShort(s);
                }
                ServerPlayNetworking.send(p, PCM, buf);
            }
        }
    }

    public static boolean anyListener() {
        return !LISTENERS.isEmpty();
    }
}
