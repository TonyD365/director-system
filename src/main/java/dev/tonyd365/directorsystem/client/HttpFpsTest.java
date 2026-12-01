package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.InputStream;
import java.net.URL;

/** {@code -Phttpfps=true}: counts the pictures /program.mjpg really delivers, with the game held at 60, 40 and 120 fps, then quits. */
final class HttpFpsTest {
    /** Game frame limit, the least program pictures a second that must come, and whether two single cameras are watched too. */
    private static final int[] LIMITS = {120, 60, 40, 120};
    private static final int[] NEED = {57, 52, 36, 50};
    private static int stage, tick, run;
    private static final java.util.concurrent.atomic.AtomicLongArray COUNT = new java.util.concurrent.atomic.AtomicLongArray(3);
    private static final long[] COUNT0 = new long[3];
    private static long frames0, ms0;

    private HttpFpsTest() {
    }

    static void register() {
        if (Boolean.getBoolean("directorsystem.httpfps")) {
            ClientTickEvents.END_CLIENT_TICK.register(HttpFpsTest::tick);
        }
    }

    private static void read(String path, int index) {
        try (InputStream in = new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + path).openStream()) {
            byte[] mark = "--frame\r\n".getBytes(), buf = new byte[1 << 16];
            int m = 0, n;
            while ((n = in.read(buf)) > 0) {
                for (int i = 0; i < n; i++) {
                    m = buf[i] == mark[m] ? m + 1 : buf[i] == mark[0] ? 1 : 0;
                    if (m == mark.length) {
                        COUNT.incrementAndGet(index);
                        m = 0;
                    }
                }
            }
        } catch (Exception e) {
            DirectorSystem.LOGGER.info("httpfps: reader stopped: {}", e.toString());
        }
    }

    private static void tick(Minecraft mc) {
        tick++;
        mc.options.pauseOnLostFocus = false;
        if (stage == 0 && mc.screen instanceof TitleScreen && tick > 40) {
            stage = 1;
            LevelSettings st = new LevelSettings("f", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("httpfps-" + System.currentTimeMillis(), st, new WorldOptions(1L, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            return;
        }
        var server = mc.getSingleplayerServer();
        if (stage == 0 || server == null || mc.player == null) {
            return;
        }
        if (stage == 1) {
            stage = 2;
            tick = 0;
            mc.options.enableVsync().set(false);
            server.execute(() -> {
                var level = server.overworld();
                BlockPos desk = mc.player.blockPosition().north(5), cam = desk.east(8), cam2 = desk.east(10);
                level.setBlockAndUpdate(desk, DirectorSystem.DESK.defaultBlockState());
                level.setBlockAndUpdate(cam, DirectorSystem.CAMERA.defaultBlockState());
                level.setBlockAndUpdate(cam2, DirectorSystem.CAMERA.defaultBlockState());
                DeskBlockEntity d = (DeskBlockEntity) level.getBlockEntity(desk);
                d.togglePair(cam);
                d.togglePair(cam2);
                server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 20, () -> d.setPgm(0)));
            });
        }
        if (stage == 2 && tick == 60) {
            Thread t = new Thread(() -> read("/program.mjpg", 0), "httpfps-reader");
            t.setDaemon(true);
            t.start();
        }
        if (stage == 2 && tick == 60 + 300 * (LIMITS.length - 1) + 100) {
            // the last case: two single cameras are watched as well
            for (int i = 1; i <= 2; i++) {
                int slot = i;
                Thread t = new Thread(() -> read("/camera/" + slot + ".mjpg", slot), "httpfps-camera-reader");
                t.setDaemon(true);
                t.start();
            }
        }
        if (stage == 2 && tick >= 100) {
            int at = (tick - 100) % 300;
            if (at == 0) {
                mc.getWindow().setFramerateLimit(LIMITS[run]);
                mc.options.framerateLimit().set(LIMITS[run]);
            } else if (at == 160) {
                // the rates have had 8 s to settle
                for (int i = 0; i < 3; i++) {
                    COUNT0[i] = COUNT.get(i);
                }
                frames0 = Feeds.frames;
                ms0 = System.currentTimeMillis();
            } else if (at == 299) {
                double sec = (System.currentTimeMillis() - ms0) / 1000.0;
                double fps = (COUNT.get(0) - COUNT0[0]) / sec, cam1 = (COUNT.get(1) - COUNT0[1]) / sec, cam2 = (COUNT.get(2) - COUNT0[2]) / sec;
                boolean withCameras = run == LIMITS.length - 1;
                boolean ok = fps >= NEED[run] && (!withCameras || cam1 >= 12 && cam1 <= 18 && cam2 >= 12 && cam2 <= 18);
                DirectorSystem.LOGGER.info("httpfps: {} game limit {}: game {} fps, program.mjpg {} pictures/s (need {}){}", ok ? "PASS" : "FAIL", LIMITS[run],
                        Math.round((Feeds.frames - frames0) / sec), Math.round(fps * 10) / 10.0, NEED[run],
                        withCameras ? ", camera 1 " + Math.round(cam1 * 10) / 10.0 + ", camera 2 " + Math.round(cam2 * 10) / 10.0 + " pictures/s (need 12 to 18)" : "");
                if (++run == LIMITS.length) {
                    mc.stop();
                }
            }
        }
    }
}
