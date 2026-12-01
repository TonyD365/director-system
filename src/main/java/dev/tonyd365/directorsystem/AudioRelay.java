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
            hear(level, d, programSlots(d), at, sound, source, volume, pitch, seed, false);
            if (d.pvw >= 0) {
                hear(level, d, List.of(d.pvw), at, sound, source, volume, pitch, seed, true);
            }
        }
    }

    private static void hear(ServerLevel level, DeskBlockEntity d, List<Integer> slots, Vec3 at, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed, boolean previewOnly) {
        float best = 0;
        for (int slot : slots) {
            for (Source s : sources(d, slot)) {
                double dist = s.pos().distanceTo(at);
                if (dist < s.range()) {
                    best = Math.max(best, (float) (1 - dist / s.range()) * s.gain() * Math.min(1F, volume));
                }
            }
        }
        if (best <= 0.01F) {
            return;
        }
        relaying = true;
        try {
            if (!previewOnly) {
                for (ScreenBlockEntity sc : SCREENS) {
                    if (sc.getLevel() == level && sc.desk != null && sc.desk.equals(d.getBlockPos()) && !sc.muted && sc.getBlockState().getBlock() instanceof ScreenBlock sb && !sb.multiview) {
                        level.playSound(null, sc.getBlockPos(), sound.value(), SoundSource.RECORDS, best * 2F * d.speakerLevel, pitch);
                        relayed++;
                    }
                }
            }
            for (ServerPlayer p : level.players()) {
                var hp = p.getItemBySlot(EquipmentSlot.HEAD);
                BlockPos bound = HeadphonesItem.desk(hp);
                if (bound != null && bound.equals(d.getBlockPos()) && HeadphonesItem.monitorsPreview(hp) == previewOnly) {
                    p.connection.send(new ClientboundSoundPacket(sound, SoundSource.RECORDS, p.getX(), p.getY(), p.getZ(), best, pitch, seed));
                    relayed++;
                }
            }
        } finally {
            relaying = false;
        }
    }
}
