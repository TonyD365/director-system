package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sound for the pictures. A camera's microphones (the one built into the camera, and external microphones bound to it)
 * pick up the Minecraft sounds played near them. The sound of the camera on program is played again, as an ordinary
 * Minecraft sound, at the audience screens linked to the desk (so players near a screen hear it, positional, about 16
 * blocks at full level) and to the wearers of director headphones bound to the desk (anywhere in the dimension).
 * Nothing here needs another mod; Simple Voice Chat voices are not picked up.
 */
public final class AudioRelay {
    public static final Set<DeskBlockEntity> DESKS = ConcurrentHashMap.newKeySet();
    public static final Set<MicrophoneBlockEntity> MICS = ConcurrentHashMap.newKeySet();
    public static final Set<ScreenBlockEntity> SCREENS = ConcurrentHashMap.newKeySet();
    /** Built-in microphones hear this far (blocks). */
    public static final double BUILT_IN_RANGE = 12;
    /** Count of sounds relayed (for the self-test). */
    public static volatile int relayed;
    private static boolean relaying;

    private AudioRelay() {
    }

    public record Source(Vec3 pos, double range, float gain, String what) {
    }

    /** The microphones that carry the sound of input {@code slot}. */
    public static List<Source> sources(DeskBlockEntity d, int slot) {
        List<Source> out = new ArrayList<>();
        if (slot < 0 || slot >= DeskBlockEntity.SLOTS || d.status[slot] != DeskBlockEntity.OK || d.getLevel() == null) {
            return out;
        }
        float gain = d.micLevel[slot];
        var level = d.getLevel();
        if (d.micOn[slot]) {
            if (d.men[slot] != null) {
                var p = level.getPlayerByUUID(d.men[slot]);
                if (p != null) {
                    out.add(new Source(p.getEyePosition(), BUILT_IN_RANGE, gain, "handheld"));
                }
            } else if (d.camPos(slot) != null && level.getBlockState(d.camPos(slot)).getBlock() instanceof CameraBlock cb && cb.kind.builtInMic) {
                out.add(new Source(Vec3.atCenterOf(d.camPos(slot)).add(0, 0.8, 0), BUILT_IN_RANGE, gain, "built-in"));
            }
        }
        if (d.extOn[slot] && d.camPos(slot) != null) {
            for (MicrophoneBlockEntity m : MICS) {
                if (m.getLevel() == level && d.camPos(slot).equals(m.camera) && m.getBlockState().getBlock() instanceof MicrophoneBlock mb) {
                    out.add(new Source(Vec3.atCenterOf(m.getBlockPos()).add(0, 0.5, 0), mb.kind.range, gain, mb.kind.name().toLowerCase()));
                }
            }
        }
        return out;
    }

    /** The inputs whose sound is on the program now: the program camera, and the preview camera once a mix is past halfway. */
    private static List<Integer> programSlots(DeskBlockEntity d) {
        List<Integer> l = new ArrayList<>();
        if (d.pgm >= 0) {
            l.add(d.pgm);
        }
        if (d.pvw >= 0 && d.blend() > 0.5F) {
            l.add(d.pvw);
        }
        return l;
    }

    /** How loud each input hears a sound at {@code at} (0..1), from its microphones. */
    private static float[] gains(DeskBlockEntity d, Vec3 at, float volume) {
        float[] g = new float[DeskBlockEntity.SLOTS];
        for (int slot = 0; slot < DeskBlockEntity.SLOTS; slot++) {
            for (Source s : sources(d, slot)) {
                double dist = s.pos().distanceTo(at);
                if (dist < s.range()) {
                    g[slot] = Math.max(g[slot], (float) (1 - dist / s.range()) * s.gain() * Math.min(1F, volume));
                }
            }
        }
        return g;
    }

    /** Called for every sound the server plays at a position. */
    public static void onSound(ServerLevel level, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        if (relaying || DESKS.isEmpty()) {
            return;
        }
        Vec3 at = new Vec3(x, y, z);
        for (DeskBlockEntity d : DESKS) {
            if (d.getLevel() != level) {
                continue;
            }
            float[] g = gains(d, at, volume);
            float prog = 0;
            for (int slot : programSlots(d)) {
                prog = Math.max(prog, g[slot]);
            }
            float prev = d.pvw >= 0 ? g[d.pvw] : 0;
            if (prog > 0.01F || prev > 0.01F) {
                play(level, d, prog, prev, sound, pitch, seed);
            }
            if (AudioNet.anyListener()) {
                var id = sound.value().getLocation();
                for (int slot = 0; slot < g.length; slot++) {
                    if (g[slot] > 0.01F) {
                        AudioNet.sendEvent(level, id, g[slot], pitch, slot);
                    }
                }
                if (prog > 0.01F) {
                    AudioNet.sendEvent(level, id, prog, pitch, AudioNet.PROGRAM);
                }
            }
        }
    }

    /**
     * For a sound source that is not a Minecraft sound (Simple Voice Chat audio from another mod, say): one 20 ms frame
     * (48 kHz, mono) played at {@code at}. The microphones near it carry it to the HTTP sound output of their camera
     * and of the program. It is not played again in the world: such a source already plays itself there.
     */
    public static void pushPcm(ServerLevel level, Vec3 at, short[] frame) {
        if (!AudioNet.anyListener()) {
            return;
        }
        for (DeskBlockEntity d : DESKS) {
            if (d.getLevel() != level) {
                continue;
            }
            float[] g = gains(d, at, 1F);
            float prog = 0;
            for (int slot : programSlots(d)) {
                prog = Math.max(prog, g[slot]);
            }
            for (int slot = 0; slot < g.length; slot++) {
                if (g[slot] > 0.01F) {
                    AudioNet.sendPcm(level, scale(frame, g[slot]), slot);
                }
            }
            if (prog > 0.01F) {
                AudioNet.sendPcm(level, scale(frame, prog), AudioNet.PROGRAM);
            }
        }
    }

    private static short[] scale(short[] f, float gain) {
        short[] o = new short[f.length];
        for (int i = 0; i < f.length; i++) {
            o[i] = (short) Math.max(-32768, Math.min(32767, f[i] * gain));
        }
        return o;
    }

    private static void play(ServerLevel level, DeskBlockEntity d, float prog, float prev, Holder<SoundEvent> sound, float pitch, long seed) {
        relaying = true;
        try {
            if (prog > 0.01F) {
                for (ScreenBlockEntity sc : SCREENS) {
                    if (sc.getLevel() == level && sc.desk != null && sc.desk.equals(d.getBlockPos()) && !sc.muted && sc.getBlockState().getBlock() instanceof ScreenBlock sb && !sb.multiview) {
                        level.playSound(null, sc.getBlockPos(), sound.value(), SoundSource.RECORDS, prog * 2F * d.speakerLevel, pitch);
                        relayed++;
                    }
                }
            }
            for (ServerPlayer p : level.players()) {
                var hp = p.getItemBySlot(EquipmentSlot.HEAD);
                BlockPos bound = HeadphonesItem.desk(hp);
                if (bound != null && bound.equals(d.getBlockPos())) {
                    float g = HeadphonesItem.monitorsPreview(hp) ? prev : prog;
                    if (g > 0.01F) {
                        p.connection.send(new ClientboundSoundPacket(sound, SoundSource.RECORDS, p.getX(), p.getY(), p.getZ(), g, pitch, seed));
                        relayed++;
                    }
                }
            }
        } finally {
            relaying = false;
        }
    }
}
