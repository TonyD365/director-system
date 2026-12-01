package dev.tonyd365.directorsystem;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The sound of PA speakers (other mods' speakers that play through Simple Voice Chat, so no Minecraft sound is played
 * for them) in the camera microphones, for the HTTP sound output.
 * <p>
 * Frames arrive on voice threads ({@link #onFrame}); the world is only touched on the server thread. Once per server
 * tick a snapshot of the microphones is built there (immutable); the audio thread reads only that. Every speaker has a
 * small jitter buffer and is stepped once per 20 ms; every output (one per camera, and the program) is the sum of the
 * speakers in reach of its microphones, each at (1 - distance / the speaker's range) times the microphone level, passed
 * through a soft limiter, and sent as exactly one frame per 20 ms. A speaker that reaches the microphones of two inputs
 * of the program is heard once.
 */
public final class PaMixer {
    public static final int FRAME = 960, PREBUFFER = 2, MAX_QUEUE = 6;
    /** Switched on when something that makes speaker frames is present (or by the self-test). */
    public static volatile boolean active;
    /** Frames sent to the listening clients (for the self-test). */
    public static volatile long framesSent;

    private record Mic(double x, double y, double z, float gain) {
    }

    private record Out(ServerLevel level, int bus, Mic[] mics) {
    }

    private record Snapshot(Map<ResourceKey<Level>, List<Out>> outs) {
    }

    private static volatile Snapshot snapshot = new Snapshot(Map.of());

    private static final class Spk {
        final ResourceKey<Level> dim;
        final ArrayDeque<short[]> queue = new ArrayDeque<>();
        double x, y, z;
        int range;
        boolean playing;
        short[] cur;
        long last;

        Spk(ResourceKey<Level> dim) {
            this.dim = dim;
        }
    }

    private static final Map<String, Spk> SPEAKERS = new ConcurrentHashMap<>();
    private static ScheduledExecutorService clock;

    private PaMixer() {
    }

    public static synchronized void enable() {
        active = true;
        if (clock == null) {
            clock = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "directorsystem-pa");
                t.setDaemon(true);
                return t;
            });
            clock.scheduleAtFixedRate(() -> {
                try {
                    step();
                } catch (Throwable t) {
                    DirectorSystem.LOGGER.warn("PA mixer: {}", t.toString());
                }
            }, 20, 20, TimeUnit.MILLISECONDS);
        }
    }

    // ---- the voice thread ----

    /** A speaker's mixed 20 ms frame (48 kHz, mono). Any thread; touches no world state. */
    public static void onFrame(ServerLevel level, BlockPos speaker, double x, double y, double z, int range, short[] pcm) {
        if (!active || snapshot.outs().isEmpty() || pcm == null || pcm.length != FRAME) {
            return;
        }
        Spk s = SPEAKERS.computeIfAbsent(level.dimension().location() + "|" + speaker.asLong(), k -> new Spk(level.dimension()));
        synchronized (s) {
            s.x = x;
            s.y = y;
            s.z = z;
            s.range = range;
            s.last = System.nanoTime();
            if (s.queue.size() < MAX_QUEUE) {
                s.queue.add(pcm);
            }
        }
    }

    // ---- the server thread: who listens ----

    /** Once per server tick. */
    public static void tick(MinecraftServer server) {
        if (!active) {
            return;
        }
        if (!AudioNet.anyListener()) {
            snapshot = new Snapshot(Map.of());
            return;
        }
        Map<ResourceKey<Level>, Map<Integer, List<Mic>>> by = new HashMap<>();
        for (DeskBlockEntity d : AudioRelay.DESKS) {
            if (!(d.getLevel() instanceof ServerLevel)) {
                continue;
            }
            var buses = by.computeIfAbsent(d.getLevel().dimension(), k -> new HashMap<>());
            for (int slot = 0; slot < DeskBlockEntity.SLOTS; slot++) {
                for (AudioRelay.Source src : AudioRelay.sources(d, slot)) {
                    Mic m = new Mic(src.pos().x, src.pos().y, src.pos().z, src.gain());
                    buses.computeIfAbsent(slot, k -> new ArrayList<>()).add(m);
                    if (AudioRelay.onProgram(d, slot)) {
                        buses.computeIfAbsent(AudioNet.PROGRAM, k -> new ArrayList<>()).add(m);
                    }
                }
            }
        }
        Map<ResourceKey<Level>, List<Out>> outs = new HashMap<>();
        by.forEach((dim, buses) -> {
            ServerLevel level = server.getLevel(dim);
            if (level != null) {
                List<Out> l = new ArrayList<>();
                buses.forEach((bus, mics) -> l.add(new Out(level, bus, mics.toArray(new Mic[0]))));
                outs.put(dim, l);
            }
        });
        snapshot = new Snapshot(outs);
    }

    // ---- the audio thread: one step per 20 ms ----

    private static void step() {
        Snapshot snap = snapshot;
        long now = System.nanoTime();
        List<Spk> live = new ArrayList<>();
        var it = SPEAKERS.values().iterator();
        while (it.hasNext()) {
            Spk s = it.next();
            synchronized (s) {
                if (!s.playing && s.queue.size() >= PREBUFFER) {
                    s.playing = true;
                }
                s.cur = null;
                if (s.playing) {
                    s.cur = s.queue.poll();
                    if (s.cur == null) {
                        s.playing = false;
                    }
                }
                if (now - s.last > 2_000_000_000L) {
                    it.remove();
                    continue;
                }
            }
            if (s.cur != null) {
                live.add(s);
            }
        }
        if (live.isEmpty()) {
            return;
        }
        for (var e : snap.outs().entrySet()) {
            for (Out out : e.getValue()) {
                float[] sum = null;
                for (Spk s : live) {
                    if (!s.dim.equals(e.getKey())) {
                        continue;
                    }
                    float g = gain(out.mics, s);
                    if (g > 0.003F) {
                        if (sum == null) {
                            sum = new float[FRAME];
                        }
                        for (int i = 0; i < FRAME; i++) {
                            sum[i] += s.cur[i] * g;
                        }
                    }
                }
                if (sum != null) {
                    short[] frame = new short[FRAME];
                    for (int i = 0; i < FRAME; i++) {
                        frame[i] = (short) limit(sum[i]);
                    }
                    out.level.getServer().execute(() -> {
                        if (AudioNet.anyListener()) {
                            AudioNet.sendPcm(out.level, frame, out.bus);
                            framesSent++;
                        }
                    });
                }
            }
        }
    }

    /** The speaker heard by these microphones: the loudest of them counts, so one speaker is never heard twice. */
    private static float gain(Mic[] mics, Spk s) {
        float best = 0;
        for (Mic m : mics) {
            double dist = Math.sqrt(new Vec3(m.x, m.y, m.z).distanceToSqr(s.x, s.y, s.z));
            if (dist < s.range) {
                best = Math.max(best, (float) (1 - dist / s.range) * m.gain);
            }
        }
        return best;
    }

    /** Linear up to 75 % of full scale, then bent smoothly towards full scale. */
    static float limit(float v) {
        float knee = 24576F, a = Math.abs(v);
        if (a <= knee) {
            return v;
        }
        float room = 32767F - knee, over = a - knee;
        float out = knee + room * (over / (over + room));
        return v < 0 ? -out : out;
    }
}
