package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.AudioNet;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import com.mojang.blaze3d.audio.OggAudioStream;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The sound of the HTTP output: mixes the sounds the server says the microphones heard into 48 kHz mono 16 bit audio, one
 * stream per camera (bus 0..31) and one for the program (bus 32), in 20 ms chunks. The sounds are decoded from the game's
 * own sound files; Minecraft does not give mods its mixed output, so this is a separate, simple mix: no positioning, a
 * single level per sound.
 */
public final class AudioMixer {
    public static final int RATE = 48000, CHUNK = 960, BUSES = dev.tonyd365.directorsystem.DeskBlockEntity.SLOTS + 1;

    private static final class Voice {
        final float[] pcm;
        final float gain, step;
        double pos;

        Voice(float[] pcm, float gain, float step) {
            this.pcm = pcm;
            this.gain = gain;
            this.step = step;
        }
    }

    private static final Map<ResourceLocation, float[]> CACHE = new HashMap<>();
    private static final ConcurrentLinkedQueue<Object[]> INBOX = new ConcurrentLinkedQueue<>();
    private static final List<Voice>[] VOICES = new List[BUSES];
    private static final byte[][] CHUNKS = new byte[BUSES][CHUNK * 2];
    private static final int[] SEQ = new int[BUSES];
    private static boolean started;

    private AudioMixer() {
    }

    public static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        for (int i = 0; i < BUSES; i++) {
            VOICES[i] = new ArrayList<>();
        }
        var ex = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "directorsystem-audio");
            t.setDaemon(true);
            return t;
        });
        ex.scheduleAtFixedRate(AudioMixer::mix, 0, 20, TimeUnit.MILLISECONDS);
    }

    /** A sound event from the server (on the game's network thread). */
    public static void event(ResourceLocation id, float volume, float pitch, int bus) {
        INBOX.add(new Object[] {id, volume, pitch, bus});
    }

    /** Frames of ready-made sound per bus, played one after another (they come in bursts, once per server tick). */
    private static final java.util.ArrayDeque<float[]>[] PQ = newQueues();
    private static final float[][] PCUR = new float[BUSES][];
    private static final int[] PPOS = new int[BUSES];
    private static final boolean[] PPLAY = new boolean[BUSES];

    @SuppressWarnings("unchecked")
    private static java.util.ArrayDeque<float[]>[] newQueues() {
        var q = new java.util.ArrayDeque[BUSES];
        for (int i = 0; i < BUSES; i++) {
            q[i] = new java.util.ArrayDeque<float[]>();
        }
        return q;
    }

    public static void pcm(int bus, short[] frame) {
        INBOX.add(new Object[] {frame, bus});
    }

    public static byte[] chunk(int bus) {
        synchronized (CHUNKS[bus]) {
            return CHUNKS[bus].clone();
        }
    }

    public static int seq(int bus) {
        return SEQ[bus];
    }

    /** Decodes a sound of the game to 48 kHz mono, or null (streamed music, missing). */
    private static float[] decode(ResourceLocation id) {
        if (CACHE.containsKey(id)) {
            return CACHE.get(id);
        }
        float[] out = null;
        try {
            var mc = Minecraft.getInstance();
            WeighedSoundEvents w = mc.getSoundManager().getSoundEvent(id);
            Sound s = w == null ? null : w.getSound(RandomSource.create());
            if (s != null && s != net.minecraft.client.sounds.SoundManager.EMPTY_SOUND && !s.shouldStream()) {
                ResourceLocation file = new FileToIdConverter("sounds", ".ogg").idToFile(s.getLocation());
                try (OggAudioStream ogg = new OggAudioStream(mc.getResourceManager().open(file))) {
                    ByteBuffer buf = ogg.readAll().order(ByteOrder.LITTLE_ENDIAN);
                    AudioFormat f = ogg.getFormat();
                    int ch = f.getChannels(), frames = buf.remaining() / 2 / ch;
                    float ratio = f.getSampleRate() / (float) RATE;
                    int n = (int) (frames / ratio);
                    out = new float[n];
                    for (int i = 0; i < n; i++) {
                        double src = i * (double) ratio;
                        int a = Math.min(frames - 1, (int) src), b = Math.min(frames - 1, a + 1);
                        float fr = (float) (src - a);
                        float va = 0, vb = 0;
                        for (int c = 0; c < ch; c++) {
                            va += buf.getShort((a * ch + c) * 2) / 32768F;
                            vb += buf.getShort((b * ch + c) * 2) / 32768F;
                        }
                        out[i] = (va + (vb - va) * fr) / ch;
                    }
                }
            }
        } catch (Exception e) {
            DirectorSystem.LOGGER.warn("Could not decode sound {}: {}", id, e.toString());
        }
        CACHE.put(id, out);
        return out;
    }

    private static void mix() {
        try {
            Object[] m;
            while ((m = INBOX.poll()) != null) {
                if (m.length == 4) {
                    float[] pcm = decode((ResourceLocation) m[0]);
                    int bus = (Integer) m[3];
                    if (pcm != null && bus >= 0 && bus < BUSES) {
                        VOICES[bus].add(new Voice(pcm, (Float) m[1], Math.max(0.25F, Math.min(4F, (Float) m[2]))));
                    }
                } else {
                    short[] f = (short[]) m[0];
                    float[] pcm = new float[f.length];
                    for (int i = 0; i < f.length; i++) {
                        pcm[i] = f[i] / 32768F;
                    }
                    int bus = (Integer) m[1];
                    if (bus >= 0 && bus < BUSES) {
                        PQ[bus].add(pcm);
                        while (PQ[bus].size() > 12) {
                            PQ[bus].poll();
                        }
                    }
                }
            }
            for (int bus = 0; bus < BUSES; bus++) {
                float[] mixed = new float[CHUNK];
                var it = VOICES[bus].iterator();
                while (it.hasNext()) {
                    Voice v = it.next();
                    for (int i = 0; i < CHUNK; i++) {
                        int idx = (int) v.pos;
                        if (idx >= v.pcm.length) {
                            break;
                        }
                        mixed[i] += v.pcm[idx] * v.gain;
                        v.pos += v.step;
                    }
                    if (v.pos >= v.pcm.length) {
                        it.remove();
                    }
                }
                // ready-made sound: back to back, after a short run-up so a late frame does not leave a gap
                if (!PPLAY[bus] && PQ[bus].size() >= 2) {
                    PPLAY[bus] = true;
                }
                for (int i = 0; i < CHUNK && PPLAY[bus]; i++) {
                    if (PCUR[bus] == null) {
                        PCUR[bus] = PQ[bus].poll();
                        PPOS[bus] = 0;
                        if (PCUR[bus] == null) {
                            PPLAY[bus] = false;
                            break;
                        }
                    }
                    mixed[i] += PCUR[bus][PPOS[bus]++];
                    if (PPOS[bus] >= PCUR[bus].length) {
                        PCUR[bus] = null;
                    }
                }
                synchronized (CHUNKS[bus]) {
                    byte[] out = CHUNKS[bus];
                    for (int i = 0; i < CHUNK; i++) {
                        int s = Math.max(-32768, Math.min(32767, Math.round(mixed[i] * 32767F)));
                        out[i * 2] = (byte) s;
                        out[i * 2 + 1] = (byte) (s >> 8);
                    }
                }
                SEQ[bus]++;
            }
        } catch (Throwable t) {
            DirectorSystem.LOGGER.warn("Audio mixer: {}", t.toString());
        }
    }

    /** The header of an endless 48 kHz mono 16 bit WAV stream. */
    public static byte[] header() {
        ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(-1).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(-1);
        return b.array();
    }
}
