package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@code -Pselftest=true}: builds a desk and three paired cameras in a flat world, drives the desk (preview, program,
 * AUTO mix, CUT, FTB, releasing a camera) and checks the tally colour of every camera after each step: PGM orange,
 * PVW green, otherwise off. Photographs the result, prints PASS or FAIL, and quits.
 */
final class SelfTest {
    private static final AtomicInteger failures = new AtomicInteger(), checks = new AtomicInteger();
    private static int stage, tick, y;
    private static BlockPos desk;
    private static final BlockPos[] cams = new BlockPos[3];

    private SelfTest() {
    }

    static void register() {
        if (Boolean.getBoolean("directorsystem.selftest")) {
            ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
        }
    }

    private static void log(String s) {
        DirectorSystem.LOGGER.info("selftest: {}", s);
    }

    private static void expect(ServerLevel level, String step, Tally c0, Tally c1, Tally c2) {
        Tally[] want = {c0, c1, c2};
        StringBuilder sb = new StringBuilder(step + ":");
        boolean ok = true;
        for (int i = 0; i < 3; i++) {
            var s = level.getBlockState(cams[i]);
            Tally got = s.is(DirectorSystem.CAMERA) ? s.getValue(CameraBlock.TALLY) : null;
            sb.append(" cam").append(i + 1).append('=').append(got).append(got == want[i] ? "" : " (wanted " + want[i] + ")");
            ok &= got == want[i];
        }
        checks.incrementAndGet();
        if (!ok) {
            failures.incrementAndGet();
        }
        log((ok ? "PASS " : "FAIL ") + sb);
    }

    private static DeskBlockEntity desk(ServerLevel level) {
        return (DeskBlockEntity) level.getBlockEntity(desk);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "ds-" + name + ".png", mc.getMainRenderTarget(), m -> log(m.getString()));
    }

    private static void look(ServerLevel level, double x, double yy, double z, double tx, double ty, double tz) {
        double dx = tx - x, dz = tz - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(ty - yy, Math.hypot(dx, dz)));
        var p = level.getServer().getPlayerList().getPlayers().get(0);
        p.teleportTo(level, x, yy, z, yaw, pitch);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
    }

    private static void tick(Minecraft mc) {
        tick++;
        mc.options.pauseOnLostFocus = false;
        if (stage == 0 && mc.screen instanceof TitleScreen && tick > 40) {
            stage = 1;
            LevelSettings st = new LevelSettings("ds", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("ds-" + System.currentTimeMillis(), st, new WorldOptions(1L, false, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
            return;
        }
        var server = mc.getSingleplayerServer();
        if (stage == 0 || server == null || mc.player == null) {
            return;
        }
        ServerLevel level = server.overworld();
        if (stage == 1) {
            stage = 2;
            tick = 0;
            server.execute(() -> build(level));
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            return;
        }
        if (stage != 2) {
            return;
        }
        switch (tick) {
            case 100 -> {
                server.execute(() -> expect(level, "PGM=1 PVW=2", Tally.PGM, Tally.PVW, Tally.OFF));
                shot(mc, "1-pgm-pvw");
            }
            case 110 -> server.execute(() -> desk(level).auto());
            case 115 -> server.execute(() -> expect(level, "AUTO mix running (both on air)", Tally.PGM, Tally.PGM, Tally.OFF));
            case 150 -> {
                server.execute(() -> expect(level, "after AUTO", Tally.PVW, Tally.PGM, Tally.OFF));
                shot(mc, "2-after-auto");
            }
            case 160 -> server.execute(() -> {
                DeskNet.apply(desk(level), DeskNet.CUT, 0);
                expect(level, "CUT", Tally.PGM, Tally.PVW, Tally.OFF);
            });
            case 165 -> server.execute(() -> {
                DeskNet.apply(desk(level), DeskNet.FTB, 0);
                expect(level, "FTB (black on program)", Tally.OFF, Tally.PVW, Tally.OFF);
            });
            case 170 -> server.execute(() -> {
                DeskNet.apply(desk(level), DeskNet.SET_PGM, 2);
                expect(level, "PGM=3 PVW=2", Tally.OFF, Tally.PVW, Tally.PGM);
                look(level, 0.5, y + 1.9, -1.6, 0.5, y + 1.4, -6.0);
            });
            case 200 -> shot(mc, "3-close-up");
            case 205 -> server.execute(() -> look(level, 0.5, y + 2.3, 2.4, 0.5, y + 0.9, 0.3));
            case 230 -> shot(mc, "4-desk-close");
            case 235 -> {
                mc.options.hideGui = false;
                mc.setScreen(new DeskScreen(desk));
            }
            case 260 -> shot(mc, "5-desk-screen");
            case 265 -> {
                mc.setScreen(null);
                server.execute(() -> {
                    level.setBlockAndUpdate(cams[1], Blocks.AIR.defaultBlockState());
                    var d = desk(level);
                    boolean ok = d.pvw == -1 && d.status[1] == DeskBlockEntity.NONE;
                    checks.incrementAndGet();
                    if (!ok) {
                        failures.incrementAndGet();
                    }
                    log((ok ? "PASS" : "FAIL") + " camera removed: input 2 released, preview cleared");
                });
            }
            case 275 -> {
                boolean rule = Tally.of(false, 0, 0, 1, false) == Tally.OFF && Tally.of(true, 0, 0, 1, false) == Tally.PGM
                        && Tally.of(true, 1, 0, 1, false) == Tally.PVW && Tally.of(true, 2, 0, 1, false) == Tally.OFF;
                checks.incrementAndGet();
                if (!rule) {
                    failures.incrementAndGet();
                }
                log((rule ? "PASS" : "FAIL") + " tally rule (no signal is dark)");
                log("RESULT " + (failures.get() == 0 ? "PASS" : "FAIL") + ": " + (checks.get() - failures.get()) + "/" + checks.get() + " checks");
                mc.stop();
            }
            default -> { }
        }
    }

    private static void build(ServerLevel level) {
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        y = level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0);
        for (int x = -8; x <= 8; x++) {
            for (int z = -10; z <= 6; z++) {
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
        }
        for (int x = -8; x <= 8; x++) {
            for (int h = 0; h < 6; h++) {
                level.setBlockAndUpdate(new BlockPos(x, y + h, -11), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
        }
        desk = new BlockPos(0, y, 0);
        level.setBlockAndUpdate(desk, DirectorSystem.DESK.defaultBlockState().setValue(DeskBlock.FACING, Direction.SOUTH));
        int[][] at = {{-3, -6}, {0, -6}, {3, -6}};
        var d = desk(level);
        for (int i = 0; i < 3; i++) {
            cams[i] = new BlockPos(at[i][0], y, at[i][1]);
            level.setBlockAndUpdate(cams[i], DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
            d.togglePair(cams[i]);
        }
        d.setPgm(0);
        d.setPvw(1);
        look(level, 0.5, y + 3.2, 6.0, 0.5, y + 0.8, -4.0);
    }
}
