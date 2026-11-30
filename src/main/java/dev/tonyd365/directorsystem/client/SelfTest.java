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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@code -Pselftest=true}: builds a 3x2 desk, sixteen paired cameras and an audience screen wall in a flat world, then
 * operates the desk the way a player does (right-click on the panel at a position, found through the same hit-to-control
 * mapping) and checks the tally colour of every camera after each step: PGM orange, PVW green, off otherwise. It also
 * checks fader, camera control and graphics controls, fetches the program and a camera picture over HTTP, takes pictures,
 * prints PASS or FAIL and quits.
 */
final class SelfTest {
    private static final AtomicInteger failures = new AtomicInteger(), checks = new AtomicInteger();
    private static int stage, tick, y;
    private static final BlockPos desk = new BlockPos(0, 0, 0);
    private static BlockPos main;
    private static final BlockPos[] cams = new BlockPos[16];
    private static volatile String httpResult = "not run";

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

    private static void check(String name, boolean ok) {
        checks.incrementAndGet();
        if (!ok) {
            failures.incrementAndGet();
        }
        log((ok ? "PASS " : "FAIL ") + name);
    }

    /** Every camera's tally against what the buses say: slots in {@code pgm} orange, {@code pvw} green, the rest off. */
    private static void expect(ServerLevel level, String step, int pvw, int... pgm) {
        StringBuilder bad = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            Tally want = Tally.OFF;
            for (int p : pgm) {
                if (p == i) {
                    want = Tally.PGM;
                }
            }
            if (want == Tally.OFF && pvw == i) {
                want = Tally.PVW;
            }
            var s = level.getBlockState(cams[i]);
            Tally got = s.is(DirectorSystem.CAMERA) ? s.getValue(CameraBlock.TALLY) : null;
            if (got != want) {
                bad.append(" cam").append(i + 1).append('=').append(got).append("(wanted ").append(want).append(')');
            }
        }
        check(step + " [16 cameras: PGM " + java.util.Arrays.toString(java.util.Arrays.stream(pgm).map(v -> v + 1).toArray()) + ", PVW " + (pvw + 1) + "]" + bad, bad.length() == 0);
    }

    private static DeskBlockEntity desk(ServerLevel level) {
        return (DeskBlockEntity) level.getBlockEntity(main);
    }

    /** Panel point -> world position on the console top, as a player's crosshair would hit it. */
    private static Vec3 world(Direction f, double u, double v) {
        Direction r = f.getCounterClockWise();
        double along = u / Panel.PX - 1.5, deep = v / Panel.PX - 0.5;
        return new Vec3(main.getX() + 0.5 + r.getStepX() * along + f.getStepX() * deep, main.getY() + 10 / 16.0, main.getZ() + 0.5 + r.getStepZ() * along + f.getStepZ() * deep);
    }

    /** Right-click the control at (fx, fy) of its rectangle, through the block's real use method. */
    private static void click(ServerLevel level, String id, double fx, double fy) {
        Panel.Control c = Panel.byId(id);
        Vec3 hit = world(Direction.SOUTH, c.x() + c.w() * fx, c.y() + c.h() * fy);
        BlockPos bp = BlockPos.containing(hit);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        level.getBlockState(bp).use(level, player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, bp, false));
    }

    private static void click(ServerLevel level, String id) {
        click(level, id, 0.5, 0.5);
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

    private static void fetch(String name, String path) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + path).openConnection();
            c.setReadTimeout(8000);
            byte[] b = c.getInputStream().readAllBytes();
            boolean jpeg = b.length > 2000 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
            Files.write(Minecraft.getInstance().gameDirectory.toPath().resolve("ds-http-" + name + ".jpg"), b);
            log((jpeg ? "PASS" : "FAIL") + " HTTP " + path + ": " + b.length + " bytes, JPEG " + jpeg);
            checks.incrementAndGet();
            if (!jpeg) {
                failures.incrementAndGet();
            }
        } catch (Exception e) {
            log("FAIL HTTP " + path + ": " + e);
            checks.incrementAndGet();
            failures.incrementAndGet();
        }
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
            case 100 -> server.execute(() -> {
                click(level, "pgm.0");
                click(level, "pvw.1");
                expect(level, "right-click PGM 1, PVW 2", 1, 0);
            });
            case 110 -> server.execute(() -> click(level, "auto"));
            case 115 -> server.execute(() -> expect(level, "AUTO mix running (both on air)", 1, 0, 1));
            case 150 -> server.execute(() -> expect(level, "after AUTO", 0, 1));
            case 155 -> server.execute(() -> {
                click(level, "cut");
                expect(level, "CUT", 1, 0);
            });
            case 158 -> server.execute(() -> {
                click(level, "ftb");
                expect(level, "FTB (black on program)", 1);
            });
            case 160 -> server.execute(() -> {
                click(level, "pgm.15");
                expect(level, "PGM 16 (the sixteenth camera)", 1, 15);
            });
            case 162 -> server.execute(() -> {
                var d = desk(level);
                click(level, "ptz.next");
                check("camera control: select next camera", d.ctrlSel == 1);
                Panel.Control stick = Panel.byId("ptz.stick");
                for (int i = 0; i < 10; i++) {
                    DeskControls.hold(d, stick, new Panel.Pt(stick.x() + stick.w() * 0.9, stick.y() + stick.h() * 0.3));
                }
                check("camera control: holding the joystick pans right and tilts up fast (10 ticks: pan " + d.pan[1] + ", tilt " + d.tilt[1] + ")", d.pan[1] > 30 && d.tilt[1] > 8);
                click(level, "ptz.zoom", 0.5, 0.2);
                check("camera control: zoom fader (zoom " + d.zoom[1] + ")", d.zoom[1] > 0.7F && d.zoom[1] < 0.9F);
                DeskControls.scroll(d, Panel.byId("ptz.zoom"), -1);
                check("camera control: mouse wheel zoom out (zoom " + d.zoom[1] + ")", d.zoom[1] > 0.7F && d.zoom[1] < 0.8F);
                click(level, "ptz.home");
                check("camera control: home", d.pan[1] == 0 && d.tilt[1] == 0 && d.zoom[1] == 0);
                click(level, "ptz.prev");
                check("camera control: select previous camera", d.ctrlSel == 0);
            });
            case 165 -> server.execute(() -> {
                var d = desk(level);
                click(level, "tbar", 0.5, 0.9);
                check("T-bar: pushed part way mixes both cameras on air (tbar " + d.tbar + ")", d.tbar > 0 && d.tbar < 0.3F && d.tallyOf(1) == Tally.PGM && d.tallyOf(15) == Tally.PGM);
                click(level, "tbar", 0.5, 0.0);
                check("T-bar: pushed to the end swaps program and preview", d.pgm == 1 && d.pvw == 15 && d.tbar == 0);
                expect(level, "after T-bar", 15, 1);
            });
            case 168 -> server.execute(() -> {
                var d = desk(level);
                for (int i = 0; i < 4; i++) {
                    click(level, "gfx.toggle." + i);
                }
                click(level, "gfx.color.0");
                check("graphics: lower third, logo, title card and ticker cut on, colour changed", d.gfxOn[0] && d.gfxOn[1] && d.gfxOn[2] && d.gfxOn[3] && d.gfxColor[0] == 1);
                click(level, "gfx.toggle.2");
                check("graphics: title card cut off again", !d.gfxOn[2]);
                d.setText(0, "Alex Chen");
                click(level, "pgm.7");
                click(level, "pvw.6");
                expect(level, "PGM 8 and PVW 7 for the pictures", 6, 7);
            });
            case 200 -> {
                server.execute(() -> look(level, 0.5, y + 1.7, -3.0, 0.0, y + 1.3, -6.0));
                new Thread(() -> {
                    fetch("program", "/program.jpg");
                    fetch("camera7", "/camera/7.jpg");
                    httpResult = "done";
                }).start();
            }
            case 230 -> shot(mc, "1-tally");
            case 235 -> server.execute(() -> look(level, 0.5, y + 2.4, -2.6, 0.5, y + 2.0, -9.0));
            case 262 -> shot(mc, "2-audience-screen");
            case 265 -> server.execute(() -> look(level, 0.5, y + 2.6, 3.4, 0.5, y + 1.0, 0.6));
            case 292 -> shot(mc, "3-desk");
            case 295 -> server.execute(() -> {
                level.setBlockAndUpdate(cams[6], Blocks.AIR.defaultBlockState());
                var d = desk(level);
                check("camera removed: input 7 released, preview cleared", d.pvw == -1 && d.status[6] == DeskBlockEntity.NONE);
                level.destroyBlock(main.east(), false);
                check("breaking one part of the console removes the whole console", !level.getBlockState(main).is(DirectorSystem.DESK) && !level.getBlockState(main.south().west()).is(DirectorSystem.DESK_PART));
                check("tally rule (no signal is dark)", Tally.of(false, 0, 0, 1, false) == Tally.OFF && Tally.of(true, 0, 0, 1, false) == Tally.PGM
                        && Tally.of(true, 1, 0, 1, false) == Tally.PVW && Tally.of(true, 2, 0, 1, false) == Tally.OFF);
            });
            case 330 -> {
                log("RESULT " + (failures.get() == 0 ? "PASS" : "FAIL") + ": " + (checks.get() - failures.get()) + "/" + checks.get() + " checks");
                mc.stop();
            }
            default -> { }
        }
        Feeds.skip = tick + 1 == 230 || tick + 1 == 262 || tick + 1 == 292;
    }

    private static void build(ServerLevel level) {
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        y = level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0);
        for (int x = -18; x <= 18; x++) {
            for (int z = -10; z <= 8; z++) {
                level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            for (int h = 0; h < 6; h++) {
                level.setBlockAndUpdate(new BlockPos(x, y + h, -11), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
        }
        main = new BlockPos(0, y, 0);
        var state = DirectorSystem.DESK.defaultBlockState().setValue(DeskBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(main, state);
        ((DeskBlock) DirectorSystem.DESK).setPlacedBy(level, main, state, null, ItemStack.EMPTY);
        var d = desk(level);
        for (int i = 0; i < 16; i++) {
            cams[i] = new BlockPos(-15 + 2 * i, y, -6);
            level.setBlockAndUpdate(cams[i], DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
            d.togglePair(cams[i]);
        }
        for (int x = -1; x <= 1; x++) {
            for (int h = 1; h <= 2; h++) {
                BlockPos p = new BlockPos(x, y + h, -10);
                level.setBlockAndUpdate(p, DirectorSystem.SCREEN.defaultBlockState().setValue(ScreenBlock.FACING, Direction.SOUTH));
                ((ScreenBlockEntity) level.getBlockEntity(p)).link(main);
            }
        }
        look(level, 0.5, y + 3.2, 6.0, 0.5, y + 0.8, -4.0);
    }
}
