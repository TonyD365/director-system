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
    private static final int[] LIMITS = {60, 40, 120};
    private static int stage, tick, run;
    private static volatile long parts;
    private static long parts0, frames0, ms0;

    private HttpFpsTest() {
    }

    static void register() {
        if (Boolean.getBoolean("directorsystem.httpfps")) {
            ClientTickEvents.END_CLIENT_TICK.register(HttpFpsTest::tick);
        }
    }

    private static void read() {
        try (InputStream in = new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + "/program.mjpg").openStream()) {
            byte[] mark = "--frame\r\n".getBytes(), buf = new byte[1 << 16];
            int m = 0, n;
            while ((n = in.read(buf)) > 0) {
                for (int i = 0; i < n; i++) {
                    m = buf[i] == mark[m] ? m + 1 : buf[i] == mark[0] ? 1 : 0;
                    if (m == mark.length) {
                        parts++;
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
                BlockPos desk = mc.player.blockPosition().north(5), cam = desk.east(8);
                level.setBlockAndUpdate(desk, DirectorSystem.DESK.defaultBlockState());
                level.setBlockAndUpdate(cam, DirectorSystem.CAMERA.defaultBlockState());
                DeskBlockEntity d = (DeskBlockEntity) level.getBlockEntity(desk);
                d.togglePair(cam);
                server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 20, () -> d.setPgm(0)));
            });
        }
        if (stage == 2 && tick == 60) {
            Thread t = new Thread(HttpFpsTest::read, "httpfps-reader");
            t.setDaemon(true);
            t.start();
        }
        if (stage == 2 && tick >= 100) {
            int at = (tick - 100) % 300;
            if (at == 0) {
                mc.getWindow().setFramerateLimit(LIMITS[run]);
                mc.options.framerateLimit().set(LIMITS[run]);
            } else if (at == 160) {
                // the rates have had 8 s to settle
                parts0 = parts;
                frames0 = Feeds.frames;
                ms0 = System.currentTimeMillis();
            } else if (at == 299) {
                double s = (System.currentTimeMillis() - ms0) / 1000.0, fps = (parts - parts0) / s;
                DirectorSystem.LOGGER.info("httpfps: {} game limit {}: game {} fps, program.mjpg {} pictures/s", fps >= 27 ? "PASS" : "FAIL", LIMITS[run],
                        Math.round((Feeds.frames - frames0) / s), Math.round(fps * 10) / 10.0);
                if (++run == LIMITS.length) {
                    mc.stop();
                }
            }
        }
    }
}
