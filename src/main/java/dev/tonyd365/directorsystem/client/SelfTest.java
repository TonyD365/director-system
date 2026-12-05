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
import net.minecraft.world.level.block.Block;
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
 * {@code -Pselftest=true}: builds a 5x3 desk, a camera control unit, sixteen paired cameras (tripods, a slider, a jib),
 * an audience screen and a multiview screen in a flat world, then operates them the way a player does: a right-click on
 * the panel at a position, found through the same hit-to-control mapping. It checks the tally colour of every camera after
 * each step (PGM orange, PVW green, off otherwise), the T-bar, the joystick (held, springing back), faders, presets and
 * the graphics, fetches the program and a camera picture over HTTP, takes pictures, prints PASS or FAIL and quits.
 */
final class SelfTest {
    private static final AtomicInteger failures = new AtomicInteger(), checks = new AtomicInteger();
    private static final int[] SHOTS = {230, 262, 292, 322, 352, 396};
    private static int stage, tick, y;
    private static BlockPos main, ccuMain;
    private static final BlockPos[] cams = new BlockPos[16];

    private SelfTest() {
    }

    static void register() {
        if (Boolean.getBoolean("directorsystem.selftest")) {
            ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
            net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.END.register(ctx -> {
                var mc = Minecraft.getInstance();
                if (frameDesk != null && !Feeds.drawing && mc.level != null && mc.level.getBlockEntity(frameDesk) instanceof DeskBlockEntity d) {
                    float v = TBar.blend(d, mc.getFrameTime());
                    if (v > 0 && v < 1) {
                        FRAMES.add(v);
                    }
                }
            });
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
                if (tracing && craneBe != null) {
                    TRACE.add(new float[] {craneBe.armYaw, craneBe.armPitch});
                }
            });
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
            Tally got = s.getBlock() instanceof CameraBlock ? s.getValue(CameraBlock.TALLY) : null;
            if (got != want) {
                bad.append(" cam").append(i + 1).append('=').append(got).append("(wanted ").append(want).append(')');
            }
        }
        check(step + " [16 cameras: PGM " + java.util.Arrays.toString(java.util.Arrays.stream(pgm).map(v -> v + 1).toArray()) + ", PVW " + (pvw + 1) + "]" + bad, bad.length() == 0);
    }

    private static DeskBlockEntity desk(ServerLevel level) {
        return (DeskBlockEntity) level.getBlockEntity(main);
    }

    private static CcuBlockEntity ccu(ServerLevel level) {
        return (CcuBlockEntity) level.getBlockEntity(ccuMain);
    }

    /** Panel point -> world position on the console top, as a player's crosshair would hit it (consoles face south). */
    private static Vec3 world(Panel panel, BlockPos mainPos, double u, double v) {
        return new Vec3(mainPos.getX() + 0.5 + (u / Panel.PX - panel.mainCol - 0.5), mainPos.getY() + 10.5 / 16.0, mainPos.getZ() + 0.5 + (v / Panel.PX - 0.5));
    }

    /** Right-click the control at (fx, fy) of its rectangle, through the block's real use method. */
    private static void click(ServerLevel level, Panel panel, BlockPos mainPos, String id, double fx, double fy) {
        Panel.Control c = panel.byId(id);
        Vec3 hit = world(panel, mainPos, c.x() + c.w() * fx, c.y() + c.h() * fy);
        BlockPos bp = BlockPos.containing(hit);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        level.getBlockState(bp).use(level, player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, bp, false));
    }

    private static void desk(ServerLevel level, String id) {
        click(level, Panel.DESK, main, id, 0.5, 0.5);
    }

    private static void unit(ServerLevel level, String id, double fx, double fy) {
        click(level, Panel.CCU, ccuMain, id, fx, fy);
    }

    private static void hold(ServerLevel level, String id, double fx, double fy, int ticks) {
        Panel.Control c = Panel.CCU.byId(id);
        for (int i = 0; i < ticks; i++) {
            ccu(level).hold(c, new Panel.Pt(c.x() + c.w() * fx, c.y() + c.h() * fy));
        }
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

    private static void fetch(String path) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + path).openConnection();
            c.setReadTimeout(8000);
            byte[] b = c.getInputStream().readAllBytes();
            boolean jpeg = b.length > 2000 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
            Files.write(Minecraft.getInstance().gameDirectory.toPath().resolve("ds-http-" + path.replaceAll("[^a-z0-9]+", "-") + ".jpg"), b);
            check("HTTP " + path + ": " + b.length + " bytes, JPEG " + jpeg, jpeg);
        } catch (Exception e) {
            check("HTTP " + path + ": " + e, false);
        }
    }

    /** The picture of a camera must show what is in front of that camera (red or blue wool), not what the player sees. */
    private static void colours(String path, String name, boolean wantRed, boolean wantBlue) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + path).openConnection();
            c.setReadTimeout(8000);
            byte[] bytes = c.getInputStream().readAllBytes();
            Files.write(Minecraft.getInstance().gameDirectory.toPath().resolve("ds-http-" + name.replace(' ', '-') + ".jpg"), bytes);
            var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            int red = 0, blue = 0, n = 0;
            for (int yy = 0; yy < img.getHeight(); yy += 3) {
                for (int xx = 0; xx < img.getWidth(); xx += 3) {
                    int rgb = img.getRGB(xx, yy), r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                    n++;
                    if (r > g + 60 && r > b + 60) {
                        red++;
                    }
                    if (b > r + 50 && b > g + 40) {
                        blue++;
                    }
                }
            }
            // straight ahead of the camera is its own wool block (the other one is off to the side)
            int mid = img.getRGB(img.getWidth() / 2, img.getHeight() * 2 / 3), mr = (mid >> 16) & 255, mg = (mid >> 8) & 255, mb = mid & 255;
            boolean ok = wantRed ? mr > mg + 60 && mr > mb + 60 : mb > mr + 50 && mb > mg + 40;
            check("the picture of " + name + " shows its own view, not the player's (red " + red * 100 / n + "%, blue " + blue * 100 / n + "%)", ok);
        } catch (Exception e) {
            check("the picture of " + name + ": " + e, false);
        }
    }

    private static volatile boolean craneDone, finished;
    private static volatile String shotReq;
    private static final java.util.List<float[]> TRACE = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private static volatile boolean tracing;

    private static void tick(Minecraft mc) {
        tick++;
        if (shotReq != null) {
            shot(mc, shotReq);
            shotReq = null;
        }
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
        if (BENCH) {
            bench(mc, server, level);
            return;
        }
        switch (tick) {
            case 100 -> server.execute(() -> {
                desk(level, "pgm.0");
                desk(level, "pvw.1");
                expect(level, "right-click PGM 1, PVW 2", 1, 0);
            });
            case 110 -> server.execute(() -> desk(level, "auto"));
            case 115 -> server.execute(() -> expect(level, "AUTO mix running (both on air)", 1, 0, 1));
            case 150 -> server.execute(() -> expect(level, "after AUTO", 0, 1));
            case 155 -> server.execute(() -> {
                desk(level, "cut");
                expect(level, "CUT", 1, 0);
            });
            case 158 -> server.execute(() -> {
                desk(level, "ftb");
                expect(level, "FTB (black on program)", 1);
            });
            case 160 -> server.execute(() -> {
                desk(level, "pgm.15");
                expect(level, "PGM 16 (the sixteenth camera, a jib)", 1, 15);
                desk(level, "rate.2");
                check("auto mix length key (2 s)", desk(level).mixLen == 40);
                desk(level, "gfx.page");
                check("desk page key: the module next to the T-bar shows the cue list", desk(level).gfxPage == 1);
                desk(level, "cue.1");
                check("cue list: select cue 2", desk(level).cueSel == 1);
                desk(level, "cue.go");
                var dk = desk(level);
                check("cue list: GO takes cue 2 on air and steps on (name " + dk.text[0] + ", next cue " + (dk.cueSel + 1) + ")", dk.cueOn == 1 && dk.text[0].equals("Sam Rivera") && dk.gfxOn[Gfx.LOWER] && dk.cueSel == 2);
                dk.setText(0, "New Name");
                desk(level, "cue.store");
                check("cue list: STORE keeps the texts in the selected cue", dk.cues[2][0].equals("New Name"));
                desk(level, "cue.clear");
                check("cue list: CLEAR takes all graphics off", !dk.gfxOn[0] && !dk.gfxOn[3] && dk.cueOn == -1);
                desk(level, "gfx.page");
                check("desk page key: back to the graphics", dk.gfxPage == 0);
                check("on-air clock runs while the program is live", dk.airSince >= 0);
                desk(level, "screen.2");
                check("audience screens show all cameras", desk(level).screenSrc == 2);
                desk(level, "screen.0");
            });
            case 162 -> server.execute(() -> {
                var d = desk(level);
                var u = ccu(level);
                check("desk panel has no camera control any more", Panel.DESK.byId("ptz.stick") == null && Panel.DESK.byId("stick") == null);
                unit(level, "sel.14", 0.5, 0.5);
                check("control unit: select camera 15 (the slider)", d.ctrlSel == 14);
                hold(level, "stick", 0.95, 0.2, 10);
                check("control unit: held joystick pans right and tilts up (10 ticks: pan " + d.pan[14] + ", tilt " + d.tilt[14] + ")", d.pan[14] > 30 && d.tilt[14] > 8);
                float[] held = u.stick(level.getGameTime());
                check("joystick knob follows the hand (x " + held[0] + ", y " + held[1] + ")", held[0] > 0.8F && held[1] < -0.3F);
                float[] released = u.stick(level.getGameTime() + 3);
                check("joystick springs back to the centre as soon as it is let go", released[0] == 0 && released[1] == 0);
                unit(level, "zoom", 0.5, 0.2);
                check("control unit: zoom fader (zoom " + d.zoom[14] + ")", d.zoom[14] > 0.7F && d.zoom[14] < 0.9F);
                unit(level, "track", 0.5, 0.05);
                check("control unit: track fader moves the slider (track " + d.track[14] + ")", d.track[14] > 0.9F);
                CcuControls.scroll(u, Panel.CCU.byId("zoom"), -1);
                check("control unit: mouse wheel zooms out (zoom " + d.zoom[14] + ")", d.zoom[14] > 0.7F && d.zoom[14] < 0.8F);
                unit(level, "store", 0.5, 0.5);
                unit(level, "preset.0", 0.5, 0.5);
                check("control unit: STORE then P1 saves the position", d.hasPreset[14][0] && Math.abs(d.presets[14][0][0] - d.pan[14]) < 0.01F && !d.storeArmed);
                hold(level, "stick", 0.05, 0.8, 12);
                check("control unit: joystick the other way (pan " + d.pan[14] + ")", d.pan[14] < d.presets[14][0][0] - 20);
                unit(level, "speed.2", 0.5, 0.5);
                unit(level, "preset.0", 0.5, 0.5);
                unit(level, "sel.15", 0.5, 0.5);
                unit(level, "track", 0.5, 0.8);
                check("control unit: the jib's boom (track " + d.track[15] + ")", d.ctrlSel == 15 && d.track[15] < 0.3F);
            });
            case 198 -> server.execute(() -> {
                var d = desk(level);
                check("control unit: preset recall moves the camera back (pan " + d.pan[14] + ")", Math.abs(d.pan[14] - d.presets[14][0][0]) < 0.01F);
                unit(level, "sel.14", 0.5, 0.5);
                unit(level, "home", 0.5, 0.5);
            });
            case 236 -> server.execute(() -> {
                var d = desk(level);
                check("control unit: HOME centres the camera (pan " + d.pan[14] + ", zoom " + d.zoom[14] + ")", d.pan[14] == 0 && d.tilt[14] == 0 && d.zoom[14] == 0);
                unit(level, "sel.14", 0.5, 0.5);
                unit(level, "track", 0.5, 0.3);
                unit(level, "zoom", 0.5, 0.7);
            });
            case 192 -> server.execute(() -> {
                var d = desk(level);
                desk(level, "pgm.8");
                desk(level, "pvw.7");
                var who = java.util.UUID.randomUUID();
                click(level, Panel.DESK, main, "tbar", 0.5, 0.5);
                check("T-bar: a click on the slot does not make it jump (tbar " + d.tbar + ")", d.tbar == 0);
                d.drag(who, 0.1F, true);
                check("T-bar: pushed part way mixes both cameras on air (tbar " + d.tbar + ")", d.tbar > 0 && d.tbar < 0.3F && d.tallyOf(7) == Tally.PGM && d.tallyOf(8) == Tally.PGM);
                d.drag(who, 1F, true);
                boolean notYet = d.tbar == 1F && d.pgm == 8;
                d.drag(who, 1F, false);
                check("T-bar: at the end it swaps program and preview once, on letting go (not on the first tick there " + notYet + ")", notYet && d.pgm == 7 && d.pvw == 8 && d.tbar == 0);
                expect(level, "after T-bar", 8, 7);
                for (int i = 0; i < 4; i++) {
                    desk(level, "gfx.toggle." + i);
                }
                desk(level, "gfx.color.0");
                check("graphics: lower third, logo, title card and ticker cut on, colour changed", d.gfxOn[0] && d.gfxOn[1] && d.gfxOn[2] && d.gfxOn[3] && d.gfxColor[0] == 1);
                desk(level, "gfx.toggle.2");
                check("graphics: title card cut off again", !d.gfxOn[2]);
                d.setText(0, "Alex Chen");
                desk(level, "pgm.7");
                desk(level, "pvw.6");
                expect(level, "PGM 8 and PVW 7 for the pictures", 6, 7);
                look(level, 0.5, y + 1.7, -3.0, 0.0, y + 1.3, -6.0);

            });
            case 207 -> new Thread(() -> {
                fetch("/program.jpg");
                fetch("/camera/15.jpg");
                colours("/camera/8.jpg", "camera 8", true, false);
                colours("/camera/9.jpg", "camera 9", false, true);
            }).start();
            case 196 -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            case 215 -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            case 230 -> shot(mc, "1-tally");
            case 235 -> server.execute(() -> look(level, 0.5, y + 2.2, -1.5, 0.5, y + 1.8, -10.0));
            case 262 -> shot(mc, "2-screens");
            case 265 -> server.execute(() -> look(level, 0.5, y + 3.2, 4.8, 0.5, y + 0.9, 1.2));
            case 292 -> shot(mc, "3-desk");
            case 295 -> server.execute(() -> look(level, -9.5, y + 2.4, 3.2, -9.5, y + 0.9, 0.7));
            case 322 -> shot(mc, "4-control-unit");
            case 325 -> server.execute(() -> look(level, 3.0, y + 2.4, -3.0, 3.0, y + 1.4, -8.0));
            case 352 -> shot(mc, "5-rigs");
            case 326 -> server.execute(() -> {
                var d = desk(level);
                d.togglePair(cams[5]);
                var player = level.getServer().getPlayerList().getPlayers().get(0);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DirectorSystem.HANDHELD));
                var item = player.getMainHandItem();
                item.getItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(main), Direction.UP, main, false)));
                check("handheld camera: right-click the desk takes input 6 (men " + d.men[5] + ")", player.getUUID().equals(d.men[5]) && HandheldCameraItem.pairedWith(item, main, 5));
                d.setPgm(5);
                check("handheld camera: held in a hand it has signal and goes on program (tally " + d.tallyOf(5) + ")", d.status[5] == DeskBlockEntity.OK && d.pgm == 5 && d.tallyOf(5) == Tally.PGM);
                d.setPvw(6);
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            });
            case 344 -> server.execute(() -> desk(level).setPgm(8));
            case 346 -> new Thread(() -> {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + "/program.wav").openConnection();
                    c.setReadTimeout(8000);
                    var in = c.getInputStream();
                    byte[] head = in.readNBytes(44);
                    boolean wav = new String(head, 0, 4).equals("RIFF") && new String(head, 8, 4).equals("WAVE");
                    long end = System.currentTimeMillis() + 2500, fire = System.currentTimeMillis() + 600;
                    int peakBefore = 0, peakAfter = 0;
                    boolean fired = false;
                    byte[] buf = new byte[1920];
                    while (System.currentTimeMillis() < end) {
                        if (!fired && System.currentTimeMillis() > fire) {
                            fired = true;
                            server.execute(() -> level.playSound(null, 1.5, y + 1, -5.0, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F));
                        }
                        int n = in.readNBytes(buf, 0, buf.length);
                        for (int i = 0; i + 1 < n; i += 2) {
                            int s = Math.abs((short) ((buf[i] & 255) | (buf[i + 1] << 8)));
                            if (fired) {
                                peakAfter = Math.max(peakAfter, s);
                            } else {
                                peakBefore = Math.max(peakBefore, s);
                            }
                        }
                    }
                    in.close();
                    check("HTTP sound: /program.wav is a WAV stream, silent first (peak " + peakBefore + "), then carries the bell the program camera's microphone heard (peak " + peakAfter + ")", wav && peakBefore == 0 && peakAfter > 300);
                } catch (Exception e) {
                    check("HTTP sound: " + e, false);
                }
            }).start();
            case 358 -> server.execute(() -> {
                var d = desk(level);
                check("handheld camera: put away, the input has no signal and its tally is off (status " + d.status[5] + ", tally " + d.tallyOf(5) + ")", d.status[5] == DeskBlockEntity.LOST && d.tallyOf(5) == Tally.OFF);
                var player = level.getServer().getPlayerList().getPlayers().get(0);
                player.getInventory().add(new ItemStack(DirectorSystem.HANDHELD));
                var st = new ItemStack(DirectorSystem.HANDHELD);
                st.getOrCreateTag().putLong("desk", main.asLong());
                st.getOrCreateTag().putInt("slot", 5);
                player.setItemInHand(InteractionHand.MAIN_HAND, st);
                look(level, 0.5, y, 3.4, -4.0, y + 1.2, -6.0);
            });
            case 336 -> server.execute(() -> {
                var d = desk(level);
                var bell = net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value();
                d.setPgm(8);
                int before = AudioRelay.relayed;
                check("audio: camera 9 (tripod) has a built-in microphone", AudioRelay.sources(d, 8).size() == 1);
                level.playSound(null, 1.5, y + 1, -5.0, bell, net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F);
                int screens = AudioRelay.relayed - before;
                check("audio: a sound near the camera on program is played at the audience screens (" + screens + " speakers)", screens == 6);
                before = AudioRelay.relayed;
                level.playSound(null, 40.5, y + 1, 30.0, bell, net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F);
                check("audio: a sound far from every microphone is not relayed", AudioRelay.relayed == before);
                d.setPgm(14);
                check("audio: camera 15 (slider) has no built-in microphone, only its bound external mic", AudioRelay.sources(d, 14).size() == 1 && AudioRelay.sources(d, 14).get(0).what().equals("shotgun"));
                before = AudioRelay.relayed;
                level.playSound(null, 0.5, y + 1, -8.0, bell, net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F);
                check("audio: the external microphone bound to the slider camera carries its sound", AudioRelay.relayed - before == 6);
                d.setMic(14, null, false, Float.NaN);
                check("audio: external microphones muted on the camera: no sources", AudioRelay.sources(d, 14).isEmpty());
                d.setMic(14, null, true, Float.NaN);
                var player = level.getServer().getPlayerList().getPlayers().get(0);
                var phones = new ItemStack(DirectorSystem.HEADPHONES);
                phones.getOrCreateTag().putLong("desk", main.asLong());
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, phones);
                before = AudioRelay.relayed;
                level.playSound(null, 0.5, y + 1, -8.0, bell, net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F);
                check("audio: director headphones bound to the desk hear the program too (" + (AudioRelay.relayed - before) + " targets)", AudioRelay.relayed - before == 7);
                phones.getOrCreateTag().putBoolean("pvw", true);
                d.setPvw(8);
                d.fadeToBlack();
                before = AudioRelay.relayed;
                level.playSound(null, 1.5, y + 1, -5.0, bell, net.minecraft.sounds.SoundSource.BLOCKS, 1F, 1F);
                check("audio: headphones set to preview hear the preview camera (" + (AudioRelay.relayed - before) + " targets)", AudioRelay.relayed - before == 1);
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
                d.setPgm(7);
                d.setPvw(6);
            });
            case 360 -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            case 396 -> shot(mc, "6-handheld");
            case 399 -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            case 376 -> server.execute(() -> {
                desk(level).setPvw(6);
                level.setBlockAndUpdate(cams[6], Blocks.AIR.defaultBlockState());
                var d = desk(level);
                check("camera removed: input 7 released, preview cleared", d.pvw == -1 && d.status[6] == DeskBlockEntity.NONE);
                level.destroyBlock(main.east(), false);
                check("breaking one part of the console removes the whole console", !level.getBlockState(main).is(DirectorSystem.DESK) && !level.getBlockState(main.south().west()).is(DirectorSystem.DESK_PART));
                check("tally rule (no signal is dark)", Tally.of(false, 0, 0, 1, false) == Tally.OFF && Tally.of(true, 0, 0, 1, false) == Tally.PGM
                        && Tally.of(true, 1, 0, 1, false) == Tally.PVW && Tally.of(true, 2, 0, 1, false) == Tally.OFF);
            });
            case 362 -> server.execute(() -> {
                var pl = level.getServer().getPlayerList().getPlayers().get(0);
                pl.teleportTo(level, 0.5, y + 0.625, 1.4, 180F, 50F);
                pl.getAbilities().flying = false;
                pl.onUpdateAbilities();
            });
            case 368 -> {
                Panel.Control c = Panel.DESK.byId("pvw.3");
                Vec3 hit = world(Panel.DESK, main, c.x() + c.w() / 2, c.y() + c.h() / 2);
                BlockPos bp = BlockPos.containing(hit);
                mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, bp, false));
            }
            case 340 -> check("the player's view keeps its height in the real frames while camera pictures are drawn (camera y " + Feeds.frameCameraY + ", eyes " + mc.player.getEyeY() + ")", Math.abs(Feeds.frameCameraY - mc.player.getEyeY()) < 0.05);
            case 372 -> check("clicking a desk key while standing on the desk does not move the player (y " + mc.player.getY() + ", view " + (mc.getCameraEntity() == mc.player ? "own" : "foreign") + ")", Math.abs(mc.player.getY() - (y + 0.625)) < 0.01 && mc.getCameraEntity() == mc.player);
            case 380 -> server.execute(() -> {
                var pl = level.getServer().getPlayerList().getPlayers().get(0);
                pl.teleportTo(level, 31.5, y, 20.5, 0F, 0F);
                var ctx = new net.minecraft.world.item.context.BlockPlaceContext(pl, InteractionHand.MAIN_HAND, new ItemStack(DirectorSystem.DESK_ITEM),
                        new BlockHitResult(new Vec3(30.5, y, 20.5), Direction.UP, new BlockPos(30, y - 1, 20), false));
                check("placing a console where the player stands inside its footprint is refused", DirectorSystem.DESK.getStateForPlacement(ctx) == null);
                pl.teleportTo(level, 0.5, y, 3.4, 180F, 0F);
            });
            case 374 -> server.execute(() -> look(level, 0.5, y, 3.4, -4.0, y + 1.2, -6.0));
            case 404 -> new Thread(() -> paTests(server, level)).start();
            case 570 -> new Thread(() -> {
                try {
                    slotTests(mc, server, level);
                    barTests(mc, server, level);
                    remoteTests(mc, server, level);
                    craneTests(mc, server, level);
                } catch (Throwable t) {
                    check("crane: " + t, false);
                }
                craneDone = true;
            }).start();
            case 100000 -> {
                log("RESULT " + (failures.get() == 0 ? "PASS" : "FAIL") + ": " + (checks.get() - failures.get()) + "/" + checks.get() + " checks");
                mc.stop();
            }
            default -> { }
        }
        if (craneDone && !finished) {
            finished = true;
            log("RESULT " + (failures.get() == 0 ? "PASS" : "FAIL") + ": " + (checks.get() - failures.get()) + "/" + checks.get() + " checks");
            mc.stop();
        }
        int next = tick + 1;
        Feeds.skip = false;
        for (int s : SHOTS) {
            Feeds.skip |= next == s;
        }
    }

    // ---- -Dbenchmark: frames per second and cost per world render in four situations ----
    private static final boolean BENCH = Boolean.getBoolean("directorsystem.bench");
    private static final int WARM = 60, SAMPLE = 200;
    private static long f0, r0, n0, t0;

    private static void bench(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level) {
        String[] names = {"away: feeds off", "away: normal", "desk monitor: feeds off", "desk monitor: normal (PGM+PVW)", "screens: feeds off", "screens: multiview+program", "away + HTTP program request"};
        int[] view = {0, 0, 1, 1, 2, 2, 0};
        int per = WARM + SAMPLE, sc = (tick - 100) / per, at = (tick - 100) % per;
        if (tick == 1) {
            mc.options.renderDistance().set(24);
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
        }
        if (tick == 90) {
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1920, 1080);
        }
        if (tick < 100) {
            return;
        }
        if (sc >= names.length) {
            mc.stop();
            return;
        }
        if (at == 0) {
            server.execute(() -> {
                if (desk(level).pgm < 0) {
                    desk(level, "pgm.0");
                    desk(level, "pvw.1");
                }
                switch (view[sc]) {
                    case 0 -> look(level, 0.5, y + 2.2, 4.0, 0.5, y + 2.2, 20.0);
                    case 1 -> look(level, 0.5, y + 3.2, 4.8, 0.5, y + 0.9, 1.2);
                    default -> look(level, 0.5, y + 2.2, -1.5, 0.5, y + 1.8, -10.0);
                }
            });
        }
        Feeds.skip = sc == 0 || sc == 2 || sc == 4;
        if (sc == 6) {
            Feeds.request(true, 0);
        }
        if (at == WARM) {
            f0 = Feeds.frames;
            r0 = Feeds.worldRenders;
            n0 = Feeds.worldNanos;
            t0 = System.nanoTime();
        }
        if (at == per - 1) {
            double sec = (System.nanoTime() - t0) / 1e9, fr = Feeds.frames - f0, rn = Feeds.worldRenders - r0;
            log(String.format("BENCH %-30s %6.1f fps | %5.1f world renders/s | %5.2f ms per world render", names[sc], fr / sec, rn / sec,
                    rn > 0 ? (Feeds.worldNanos - n0) / 1e6 / rn : 0.0) + " wanted: " + Feeds.wantedNow());
        }
    }

    // ---- 32 inputs, 512 blocks, chunk tickets ----

    private static int ticketsAt(ServerLevel level, BlockPos camera) {
        var tickets = ((dev.tonyd365.directorsystem.mixin.DistanceManagerAccessor) ((dev.tonyd365.directorsystem.mixin.ServerChunkCacheAccessor) level.getChunkSource()).directorsystem$distanceManager()).directorsystem$tickets();
        var set = tickets.get(new net.minecraft.world.level.ChunkPos(camera).toLong());
        int n = 0;
        if (set != null) {
            for (var t : set) {
                if (t.getType() == CameraTickets.TYPE) {
                    n++;
                }
            }
        }
        return n;
    }

    private static void slotTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level) throws Exception {
        DirectorConfig.get().remoteReleaseSeconds = 4;
        BlockPos dp = new BlockPos(-44, y, 66);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        var d = onServer(server, () -> {
            for (int x = -60; x <= -20; x++) {
                for (int z = 56; z <= 70; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                    for (int h = 0; h < 4; h++) {
                        level.setBlockAndUpdate(new BlockPos(x, y + h, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            place(level, DirectorSystem.DESK, dp, Direction.SOUTH);
            ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, dp, DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
            var desk = (DeskBlockEntity) level.getBlockEntity(dp);
            for (int i = 0; i < 20; i++) {
                BlockPos cp = new BlockPos(-58 + i * 2, y, 58);
                level.setBlockAndUpdate(cp, DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
                desk.togglePair(cp);
            }
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, -44.5, y, 62.5, 180F, 20F);
            return desk;
        });
        ticks(5);
        int paired = onServer(server, () -> {
            int n = 0;
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                n += d.camPos(i) != null && d.status[i] == DeskBlockEntity.OK ? 1 : 0;
            }
            return n;
        });
        check("32 inputs: twenty cameras paired to one desk (" + paired + " with signal)", paired == 20);
        var r = onServer(server, () -> {
            DeskControls.press(d, Panel.DESK.byId("pgm.2"), new Panel.Pt(0, 0));
            int first = d.pgm;
            DeskControls.press(d, Panel.DESK.byId("shift"), new Panel.Pt(0, 0));
            boolean lit = d.shiftLit();
            DeskControls.press(d, Panel.DESK.byId("pgm.3"), new Panel.Pt(0, 0));
            int second = d.pgm;
            boolean litAfter = d.shiftLit();
            var s = level.getBlockState(d.camPos(19));
            boolean tally = s.getValue(CameraBlock.TALLY) == Tally.PGM;
            DeskControls.press(d, Panel.DESK.byId("shift"), new Panel.Pt(0, 0));
            boolean litBack = d.shiftLit();
            DeskControls.press(d, Panel.DESK.byId("shift"), new Panel.Pt(0, 0));
            return new Object[] {first, lit, second, litAfter, tally, litBack, d.page};
        });
        check("32 inputs: key 3 is camera 3, SHIFT lights while program is on the other page, SHIFT then key 4 is camera 20 on program with its tally lit and SHIFT dark " + java.util.Arrays.toString(r),
                (int) r[0] == 2 && (boolean) r[1] && (int) r[2] == 19 && !(boolean) r[3] && (boolean) r[4] && (boolean) r[5] && (int) r[6] == 1);
        onServer(server, () -> {
            DeskControls.press(d, Panel.DESK.byId("shift"), new Panel.Pt(0, 0));
            return null;
        });
        // a desk saved by an older version (16 inputs) loads unchanged
        var oldTag = onServer(server, () -> {
            d.pan[3] = 12F;
            d.micLevel[5] = 0.3F;
            var tag = d.saveWithFullMetadata();
            long[] cams = tag.getLongArray("cams");
            tag.putLongArray("cams", java.util.Arrays.copyOf(cams, 16));
            tag.putByteArray("status", java.util.Arrays.copyOf(tag.getByteArray("status"), 16));
            for (String k : new java.util.ArrayList<>(tag.getAllKeys())) {
                if (k.matches("(micOn|extOn|man)(1[6-9]|2\\d|3[01])") || k.matches("preset(1[6-9]|2\\d|3[01])_\\d") || k.equals("page") || k.equals("ctrlPage") || k.equals("mvPage")) {
                    tag.remove(k);
                }
            }
            for (String k : new String[] {"pan", "tilt", "zoom", "track", "tPan", "tTilt", "tZoom", "tTrack", "micLevel"}) {
                var t = tag.getCompound(k);
                for (int i = 16; i < 32; i++) {
                    t.remove(Integer.toString(i));
                }
            }
            return tag;
        });
        var old = new DeskBlockEntity(dp, level.getBlockState(dp));
        old.load(oldTag);
        boolean same = old.pan[3] == 12F && old.micLevel[5] == 0.3F && old.camPos(0) != null && old.camPos(15) != null && old.camPos(16) == null && old.status[16] == DeskBlockEntity.NONE && old.page == 0;
        check("32 inputs: a desk saved with 16 inputs loads unchanged (the new inputs empty)", same);
        check("chunk tickets: no more than maxLoadedCameras cameras are kept loaded (" + CameraTickets.count() + " of 20 paired, limit " + DirectorConfig.get().maxLoadedCameras + ")", CameraTickets.count() == 16);
        DirectorConfig.get().maxLoadedCameras = 64;
        // 512 blocks: a camera 440 blocks away has signal, one 600 blocks away does not; its chunk is kept loaded by a ticket that goes when it is unpaired
        BlockPos far = new BlockPos(396, y, 66), tooFar = new BlockPos(-700, y, 66);
        var res = onServer(server, () -> {
            for (BlockPos p : new BlockPos[] {far, tooFar}) {
                level.getChunk(p);
                level.setBlockAndUpdate(p, DirectorSystem.CAMERA.defaultBlockState());
            }
            int a = d.togglePair(far), b = d.togglePair(tooFar);
            return new int[] {a, b, d.status[Math.max(a, 0)], b >= 0 ? d.status[b] : -9, ticketsAt(level, far), CameraTickets.holds(level, far) ? 1 : 0};
        });
        check("512 blocks: a camera 440 blocks away has signal (status " + res[2] + ")", res[0] >= 0 && res[2] == DeskBlockEntity.OK);
        check("512 blocks: a camera 760 blocks away is out of range (status " + res[3] + ")", res[1] >= 0 && res[3] == DeskBlockEntity.LOST);
        check("chunk tickets: the far camera's chunk is held by a ticket (" + res[4] + ")", res[4] == 1 && res[5] == 1);
        var rel = onServer(server, () -> {
            d.unpair(far);
            int afterUnpair = ticketsAt(level, far);
            d.togglePair(far);
            int again = ticketsAt(level, far);
            level.setBlockAndUpdate(far, Blocks.AIR.defaultBlockState());   // broken: the block entity goes, the desk lets go
            level.getChunkSource().tick(() -> true, true);
            return new int[] {afterUnpair, again, ticketsAt(level, far)};
        });
        check("chunk tickets: the ticket goes when its camera is unpaired (" + rel[0] + "), is made again when paired (" + rel[1] + ") and goes when the camera is broken (" + rel[2] + ")", rel[0] == 0 && rel[1] == 1 && rel[2] == 0);
        var restart = onServer(server, () -> {
            level.setBlockAndUpdate(far, DirectorSystem.CAMERA.defaultBlockState());
            d.togglePair(far);
            int before = ticketsAt(level, far);
            CameraTickets.releaseAll();   // what a restart does to tickets: they are not saved
            int gone = ticketsAt(level, far);
            CameraTickets.sync(d);        // and what a desk does when it loads: the cameras it saved
            int back = ticketsAt(level, far);
            CameraTickets.release(d);     // the desk unloaded or broken
            int released = ticketsAt(level, far);
            CameraTickets.sync(d);
            return new int[] {before, gone, back, released};
        });
        check("chunk tickets: after a restart (tickets not saved) the desk makes them again from its saved cameras, and none outlives its desk " + java.util.Arrays.toString(restart),
                restart[0] == 1 && restart[1] == 0 && restart[2] == 1 && restart[3] == 0);
        // a camera whose chunk the client does not have says so in its picture (with far chunks switched off: with them the picture shows the view)
        DirectorConfig.get().remoteChunks = false;
        onServer(server, () -> {
            d.setPgm(d.slotOfKey(0) + (d.page * 0));
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                if (far.equals(d.camPos(i))) {
                    d.setPgm(i);
                }
            }
            return null;
        });
        ticks(25);
        fetchBytes("/program.jpg");
        ticks(25);
        var pic = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        int notice = 0, dark = 0;
        for (int yy = 0; yy < pic.getHeight(); yy += 2) {
            for (int xx = 0; xx < pic.getWidth(); xx += 2) {
                int px = pic.getRGB(xx, yy), rr = px >> 16 & 255, gg = px >> 8 & 255, bb = px & 255;
                notice += rr > 200 && gg > 120 && gg < 200 && bb < 140 ? 1 : 0;
                dark += rr < 30 && gg < 30 && bb < 40 ? 1 : 0;
            }
        }
        check("far camera: its picture says OUT OF VIEW DISTANCE where the client has no chunks (" + notice + " text pixels, " + dark + " dark)", notice > 100 && dark > pic.getWidth() * pic.getHeight() / 8);
        DirectorConfig.get().remoteChunks = true;
        // a multiview screen turns its page for every multiview screen of the desk, without being muted
        var mv = onServer(server, () -> {
            BlockPos sp = new BlockPos(-40, y + 1, 60);
            level.setBlockAndUpdate(sp, DirectorSystem.MULTIVIEW.defaultBlockState().setValue(ScreenBlock.FACING, Direction.SOUTH));
            var se = (ScreenBlockEntity) level.getBlockEntity(sp);
            se.link(dp);
            int before = d.mvPage;
            level.getBlockState(sp).use(level, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(sp), Direction.SOUTH, sp, false));
            return new Object[] {before, d.mvPage, se.muted};
        });
        check("multiview: a right-click on a multiview screen turns its page (" + java.util.Arrays.toString(mv) + ")", (int) mv[0] == 0 && (int) mv[1] == 1 && !(boolean) mv[2]);
        // only the rigs that moved are sent
        int rigs0 = DeskNet.rigPackets;
        onServer(server, () -> {
            d.recall(0, 0);
            d.rig(2, 40F, 10F, 0.5F, Float.NaN);
            d.tPan[2] = 0;
            return null;
        });
        ticks(30);
        check("sync: a moving rig is sent as a small packet for the slots that moved, not the whole desk (" + (DeskNet.rigPackets - rigs0) + " packets)", DeskNet.rigPackets > rigs0);
        onServer(server, () -> {
            for (var p : new BlockPos[] {far, tooFar}) {
                d.unpair(p);
            }
            level.removeBlock(dp, false);
            return null;
        });
    }

    // ---- the T-bar: dragged smoothly, AUTO drawn every frame ----

    private static final java.util.List<Float> FRAMES = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private static volatile BlockPos frameDesk;

    private static void barTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level) throws Exception {
        BlockPos dp = new BlockPos(-44, y, 66);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        var d = onServer(server, () -> {
            place(level, DirectorSystem.DESK, dp, Direction.SOUTH);
            ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, dp, DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
            var desk = (DeskBlockEntity) level.getBlockEntity(dp);
            for (int i = 0; i < 2; i++) {
                BlockPos cp = new BlockPos(-46 + 4 * i, y, 60);
                level.setBlockAndUpdate(cp, DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
                desk.togglePair(cp);
            }
            desk.setPgm(0);
            desk.setPvw(1);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, -43.5, y + 1.6, 70.5, 180F, 35F);
            return desk;
        });
        ticks(15);
        check("desk 5 x 2: parts two blocks to each side, nothing three blocks out", onServer(server, () -> level.getBlockState(dp.east(2)).is(DirectorSystem.DESK_PART)
                && level.getBlockState(dp.west(2).south()).is(DirectorSystem.DESK_PART) && level.getBlockState(dp.east(3)).isAir() && level.getBlockState(dp.west(3)).isAir()));
        // a drag in twenty small steps
        var cli = new java.util.concurrent.CompletableFuture<DeskBlockEntity>();
        mc.execute(() -> {
            var c = (DeskBlockEntity) mc.level.getBlockEntity(dp);
            TBar.scripted = 0.001F;
            TBar.start(c);
            cli.complete(c);
        });
        cli.get(5, java.util.concurrent.TimeUnit.SECONDS);
        java.util.List<Float> seen = new java.util.ArrayList<>();
        boolean back = false;
        for (int i = 1; i <= 20; i++) {
            TBar.scripted = i * 0.045F;
            ticks(3);
            float v = onServer(server, () -> d.tbar);
            back |= !seen.isEmpty() && v < seen.get(seen.size() - 1) - 1e-4;
            if (seen.isEmpty() || v != seen.get(seen.size() - 1)) {
                seen.add(v);
            }
        }
        check("T-bar: a drag in 20 small steps gives 20 positions on the server, never back (" + seen.size() + ")", seen.size() == 20 && !back);
        int before = onServer(server, () -> d.pgm);
        TBar.scripted = 1F;
        ticks(1);
        mc.execute(TBar::stop);
        ticks(8);
        var after = onServer(server, () -> new int[] {d.pgm, d.pvw});
        check("T-bar: let go at the end, the pictures trade places once (program " + before + " -> " + after[0] + ", bar " + d.tbar + ")", before == 0 && after[0] == 1 && after[1] == 0 && d.tbar == 0);
        float n0 = onServer(server, () -> {
            d.notch(1);
            return d.tbar;
        });
        check("T-bar: one notch of the wheel is 2 % (" + n0 + ")", Math.abs(n0 - 0.02F) < 1e-4);
        // AUTO is drawn every frame
        onServer(server, () -> {
            d.setTbar(0);
            d.setMixLength(3);
            return null;
        });
        ticks(5);
        FRAMES.clear();
        frameDesk = dp;
        onServer(server, () -> {
            d.auto();
            return null;
        });
        ticks(30);
        frameDesk = null;
        var f = new java.util.ArrayList<>(FRAMES);
        int run = 1, longest = 1;
        for (int i = 1; i < f.size(); i++) {
            run = f.get(i).floatValue() == f.get(i - 1).floatValue() ? run + 1 : 1;
            longest = Math.max(longest, run);
        }
        long distinct = f.stream().distinct().count();
        check("AUTO: the mix drawn on the client moves every frame (" + f.size() + " frames of the mix, " + distinct + " different, longest standstill " + longest + " frames)", f.size() > 30 && longest <= 2 && distinct > 30);
        ticks(60);
        selfTests(mc, server, level, d);
        controlTests(mc, server, level, d, dp);
        onServer(server, () -> {
            level.removeBlock(dp, false);
            return null;
        });
    }

    // ---- the player of this game in the camera pictures ----

    /** Pixels in the middle of the picture that differ from {@code base}. */
    private static int changed(java.awt.image.BufferedImage base, java.awt.image.BufferedImage p) {
        int n = 0;
        for (int yy = p.getHeight() / 5; yy < p.getHeight() * 9 / 10; yy += 3) {
            for (int xx = p.getWidth() * 3 / 10; xx < p.getWidth() * 7 / 10; xx += 3) {
                int a = base.getRGB(xx, yy), b = p.getRGB(xx, yy);
                n += Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) > 60 ? 1 : 0;
            }
        }
        return n;
    }

    private static java.awt.image.BufferedImage program() throws Exception {
        fetchBytes("/program.jpg");
        ticks(20);
        return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
    }

    private static void selfTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level, DeskBlockEntity d) throws Exception {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        double fx = -45.5, behind = 56.5, front = 63.5;   // camera 1 stands at (-46, y, 60) and looks south
        java.util.function.Consumer<double[]> stand = at -> server.execute(() -> {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, at[0], y, at[1], 180F, 0F);
        });
        server.execute(() -> {
            d.setTbar(0);
            d.setPgm(0);
        });
        stand.accept(new double[] {fx, behind});
        ticks(30);
        var base = program();
        stand.accept(new double[] {fx, front});
        Feeds.showSelf = false;
        ticks(10);
        int without = changed(base, program());
        Feeds.showSelf = true;
        ticks(10);
        var shown = program();
        java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("ds-11-self-picture.jpg"), fetchBytes("/program.jpg"));
        int with = changed(base, shown);
        check("the player of this game stands in front of a camera and is in its picture (changed pixels: " + without + " with vanilla's rule, " + with + " now)", without < 150 && with > 600);
        onServer(server, () -> player.setGameMode(GameType.SPECTATOR));
        ticks(15);
        int spectator = changed(base, program());
        check("a spectator stays out of the pictures (" + spectator + " changed pixels)", spectator < 150);
        onServer(server, () -> player.setGameMode(GameType.CREATIVE));
        // another player (what a second client sees of you): a remote player entity at the same spot; vanilla draws it already
        stand.accept(new double[] {fx, behind});
        Feeds.showSelf = false;
        var made = new java.util.concurrent.CompletableFuture<net.minecraft.client.player.RemotePlayer>();
        mc.execute(() -> {
            var other = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Actor"));
            other.setPos(fx, y, front);
            mc.level.addPlayer(-4711, other);
            made.complete(other);
        });
        made.get(5, java.util.concurrent.TimeUnit.SECONDS);
        ticks(15);
        int remote = changed(base, program());
        check("another player in front of the camera is in the picture, also under vanilla's rule (" + remote + " changed pixels)", remote > 600);
        onClient(mc, () -> mc.level.removeEntity(made.getNow(null).getId(), net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));   // it keeps the id it was made with
        ticks(5);
        boolean[] alone = new boolean[1];
        onClient(mc, () -> alone[0] = mc.level.players().size() == 1);
        check("the stand-in player is gone again", alone[0]);
        Feeds.showSelf = true;
        heldItemTests(mc, server, level, d, stand, fx, front);
        // a handheld camera: its operator is not in their own picture, but is in the others
        onServer(server, () -> {
            var st = new ItemStack(DirectorSystem.HANDHELD);
            player.setItemInHand(InteractionHand.MAIN_HAND, st);
            d.toggleHandheld(player, st);
            return null;
        });
        stand.accept(new double[] {fx, front});
        ticks(30);
        long hid = Feeds.operatorHidden;
        int other = changed(base, program());
        check("the holder of a handheld camera is in another camera's picture (" + other + " changed pixels)", other > 600);
        int slot = onServer(server, () -> {
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                if (player.getUUID().equals(d.men[i])) {
                    d.setPgm(i);
                    return i;
                }
            }
            return -1;
        });
        ticks(20);
        program();
        check("and is left out of their own handheld picture (input " + (slot + 1) + ", left out " + (Feeds.operatorHidden - hid) + " times)", slot >= 0 && Feeds.operatorHidden > hid);
        onServer(server, () -> {
            var st = player.getMainHandItem();
            d.toggleHandheld(player, st);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            d.setPgm(0);
            return null;
        });
    }

    /** Changed pixels in a part of the picture (fractions of its size). */
    private static int changedIn(java.awt.image.BufferedImage a, java.awt.image.BufferedImage b, double x0, double y0, double x1, double y1) {
        int n = 0;
        for (int yy = (int) (a.getHeight() * y0); yy < (int) (a.getHeight() * y1); yy += 3) {
            for (int xx = (int) (a.getWidth() * x0); xx < (int) (a.getWidth() * x1); xx += 3) {
                int p = a.getRGB(xx, yy), q = b.getRGB(xx, yy);
                n += Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 60 ? 1 : 0;
            }
        }
        return n;
    }

    /** A handheld camera held by a player seen from outside: on the shoulder only, in neither hand. The player faces the lens. */
    private static void heldItemTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level, DeskBlockEntity d, java.util.function.Consumer<double[]> stand, double fx, double front) throws Exception {
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        for (InteractionHand hand : InteractionHand.values()) {
            onServer(server, () -> {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                return null;
            });
            stand.accept(new double[] {fx, front});
            ticks(15);
            var empty = program();
            onServer(server, () -> {
                player.setItemInHand(hand, new ItemStack(DirectorSystem.HANDHELD));
                return null;
            });
            ticks(10);
            ShoulderCameraLayer.hideHeld = false;
            ticks(5);
            var before = program();
            ShoulderCameraLayer.hideHeld = true;
            ticks(5);
            var now = program();
            java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("ds-12-held-" + hand.name().toLowerCase() + ".jpg"), fetchBytes("/program.jpg"));
            boolean main = hand == InteractionHand.MAIN_HAND;
            // below the shoulders: where either hand holds the item (the off hand's lies across the body, seen from the front)
            int atHand = changedIn(before, now, 0.20, 0.45, 0.70, 0.80), shoulder = changedIn(empty, now, 0.25, 0.18, 0.75, 0.40);
            check("held handheld camera, " + (main ? "main" : "off") + " hand: not drawn at the hand any more (" + atHand + " pixels of it gone), carried on the shoulder (" + shoulder + " pixels)", atHand > 150 && shoulder > 150);
        }
        onServer(server, () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            return null;
        });
    }

    // ---- control mode: the mouse steers a camera, the player stays put ----

    private static void onClient(Minecraft mc, Runnable r) throws Exception {
        var f = new java.util.concurrent.CompletableFuture<Boolean>();
        mc.execute(() -> {
            try {
                r.run();
                f.complete(true);
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        f.get(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void controlTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level, DeskBlockEntity d, BlockPos dp) throws Exception {
        BlockPos unit = new BlockPos(-36, y, 66);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        onServer(server, () -> {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, -35.5, y, 69.5, 180F, 40F);
            place(level, DirectorSystem.CCU, unit, Direction.SOUTH);
            ((ConsoleBlock) DirectorSystem.CCU).setPlacedBy(level, unit, DirectorSystem.CCU.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
            ((CcuBlockEntity) level.getBlockEntity(unit)).link(dp);
            d.ctrlSel = 0;
            d.rig(0, 0F, 0F, 0F, Float.NaN);
            click(level, Panel.CCU, unit, "nudge.left", 0.5, 0.5);
            return null;
        });
        float nudged = onServer(server, () -> d.pan[0]);
        check("control unit: an arrow key moves the camera 1 degree (pan " + nudged + ")", nudged == -1F);
        ticks(10);
        java.util.function.BooleanSupplier takes = () -> {
            try {
                onServer(server, () -> {
                    player.teleportTo(level, -35.5, y, 69.5, 180F, 40F);
                    player.setShiftKeyDown(false);
                    d.rig(0, 0F, 0F, 0F, Float.NaN);
                    return null;
                });
                ticks(4);
                onServer(server, () -> {
                    click(level, Panel.CCU, unit, "control", 0.5, 0.5);
                    return null;
                });
                ticks(8);
                return CamControl.session(player.getUUID()) != null && CamControlClient.active();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        check("control mode: the CONTROL key takes the camera", takes.getAsBoolean());
        float[] view = onServer(server, () -> new float[] {player.getYRot(), player.getXRot()});
        double[] at = onServer(server, () -> new double[] {player.getX(), player.getY(), player.getZ()});
        var cview = new float[2];
        onClient(mc, () -> {
            cview[0] = mc.player.getYRot();
            cview[1] = mc.player.getXRot();
            var mouse = (dev.tonyd365.directorsystem.mixin.MouseHandlerAccessor) mc.mouseHandler;
            mouse.directorsystem$setDX(200);
            mouse.directorsystem$turn();
            CamControlClient.scroll(1);
            mc.options.keyUp.setDown(true);
        });
        ticks(10);
        onClient(mc, () -> mc.options.keyUp.setDown(false));
        float pan = onServer(server, () -> d.pan[0]), zoom = onServer(server, () -> d.zoom[0]);
        check("control mode: moving the mouse pans the camera and the wheel zooms (pan " + pan + ", zoom " + zoom + ")", pan > 3 && zoom > 0.03F);
        float[] same = onServer(server, () -> new float[] {player.getYRot(), player.getXRot()});
        double[] still = onServer(server, () -> new double[] {player.getX(), player.getY(), player.getZ()});
        boolean[] client = new boolean[1];
        onClient(mc, () -> client[0] = mc.player.getYRot() == cview[0] && mc.player.getXRot() == cview[1]);
        check("control mode: the player is not turned or moved by the mouse or by W", client[0] && same[0] == view[0] && same[1] == view[1] && Math.hypot(still[0] - at[0], still[2] - at[2]) < 0.01);
        onClient(mc, () -> {
            var mouse = (dev.tonyd365.directorsystem.mixin.MouseHandlerAccessor) mc.mouseHandler;
            mouse.directorsystem$setDX(100000);
            mouse.directorsystem$turn();
        });
        ticks(6);
        check("control mode: pan stops at its limit (" + d.pan[0] + ")", d.pan[0] == 90F);
        var fake = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        fake.setPos(-35.5, y, 69.0);
        check("control mode: a second player is refused", !onServer(server, () -> CamControl.toggle(fake, (CcuBlockEntity) level.getBlockEntity(unit))) && CamControl.session(fake.getUUID()) == null);
        ticks(4);
        onClient(mc, CamControlClient::click);
        ticks(6);
        check("control mode: right-click again lets go", CamControl.session(player.getUUID()) == null && !CamControlClient.active());
        takes.getAsBoolean();
        onClient(mc, () -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
        ticks(8);
        boolean[] closed = new boolean[1];
        onClient(mc, () -> closed[0] = mc.screen == null);
        check("control mode: Esc lets go (and no menu opens)", CamControl.session(player.getUUID()) == null && !CamControlClient.active() && closed[0]);
        takes.getAsBoolean();
        onServer(server, () -> {
            player.setShiftKeyDown(true);
            return null;
        });
        ticks(6);
        check("control mode: sneaking lets go", CamControl.session(player.getUUID()) == null && !CamControlClient.active());
        takes.getAsBoolean();
        onServer(server, () -> {
            player.teleportTo(level, -35.5, y, 90.5, 180F, 40F);
            return null;
        });
        ticks(8);
        check("control mode: walking out of range lets go", CamControl.session(player.getUUID()) == null && !CamControlClient.active());
        takes.getAsBoolean();
        var s = CamControl.session(player.getUUID());
        fake.setPos(-35.5, y, 69.0);
        fake.setHealth(0F);
        String died = s == null ? "" : CamControl.endReason(fake, s);
        var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        String left = s == null || nether == null ? "" : CamControl.endReason(net.fabricmc.fabric.api.entity.FakePlayer.get(nether), s);
        check("control mode: dying and changing dimension end it (" + died + ", " + left + ")", "died".equals(died) && "changed dimension".equals(left));
        onServer(server, () -> {
            level.removeBlock(d.camPos(0), false);
            return null;
        });
        ticks(8);
        check("control mode: the camera breaking ends it", CamControl.session(player.getUUID()) == null && !CamControlClient.active());
        onServer(server, () -> {
            d.ctrlSel = 1;
            player.teleportTo(level, -35.5, y, 69.5, 180F, 40F);
            click(level, Panel.CCU, unit, "control", 0.5, 0.5);
            return null;
        });
        ticks(8);
        boolean had = CamControl.session(player.getUUID()) != null;
        onServer(server, () -> {
            level.removeBlock(dp, false);
            return null;
        });
        ticks(8);
        float[] end = onServer(server, () -> new float[] {player.getYRot(), player.getXRot()});
        check("control mode: the desk breaking ends it; the player's view is as it was (" + end[0] + ", " + end[1] + ")", had && CamControl.session(player.getUUID()) == null && !CamControlClient.active() && Math.abs(end[1] - 40F) < 0.1F);
        onServer(server, () -> {
            level.removeBlock(unit, false);
            return null;
        });
    }

    // ---- far chunks (needs Sodium on the client) ----

    private static int farChunks(Minecraft mc, int cx, int cz, int r) throws Exception {
        var f = new java.util.concurrent.CompletableFuture<Integer>();
        mc.execute(() -> {
            int n = 0;
            for (int x = cx - r; x <= cx + r; x++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    n += mc.level.getChunkSource().hasChunk(x, z) ? 1 : 0;
                }
            }
            f.complete(n);
        });
        return f.get(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static String centre(byte[] jpg) throws Exception {
        var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(jpg));
        int px = img.getRGB(img.getWidth() / 2, img.getHeight() / 2);
        return (px >> 16 & 255) + "," + (px >> 8 & 255) + "," + (px & 255);
    }

    private static boolean red(String rgb) {
        String[] c = rgb.split(",");
        int r = Integer.parseInt(c[0]), g = Integer.parseInt(c[1]), b = Integer.parseInt(c[2]);
        return r > 80 && r > 3 * g && r > 3 * b;
    }

    private static void remoteTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level) throws Exception {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium")) {
            log("far chunks: skipped (the client needs Sodium; run with -Psodium=true)");
            return;
        }
        var cfg = DirectorConfig.get();
        BlockPos dp = new BlockPos(-44, y, 62), far = new BlockPos(396, y, 66);
        ticks(80);   // an HTTP request of an earlier check still wants the program for 3 seconds
        // an area made by the checks before this one has to be gone first
        for (int i = 0; i < 60 && farChunks(mc, far.getX() >> 4, far.getZ() >> 4, cfg.remoteRadius) > 0; i++) {
            ticks(10);
        }
        int cx = far.getX() >> 4, cz = far.getZ() >> 4, r = cfg.remoteRadius, want = (2 * r + 1) * (2 * r + 1);
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        var d = onServer(server, () -> {
            place(level, DirectorSystem.DESK, dp, Direction.SOUTH);
            ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, dp, DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
            var desk = (DeskBlockEntity) level.getBlockEntity(dp);
            for (int x = cx - r; x <= cx + r; x++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    level.getChunk(x, z);
                }
            }
            for (int xx = far.getX() - 6; xx <= far.getX() + 6; xx++) {
                for (int zz = far.getZ() - 3; zz <= far.getZ() + 14; zz++) {
                    level.setBlockAndUpdate(new BlockPos(xx, y - 1, zz), Blocks.SPRUCE_PLANKS.defaultBlockState());
                    for (int h = 0; h < 4; h++) {
                        level.setBlockAndUpdate(new BlockPos(xx, y + h, zz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            level.setBlockAndUpdate(far, DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
            level.setBlockAndUpdate(far.offset(0, 0, 4), Blocks.RED_WOOL.defaultBlockState());
            var v = new net.minecraft.world.entity.npc.Villager(net.minecraft.world.entity.EntityType.VILLAGER, level);
            v.setNoAi(true);
            v.setPersistenceRequired();
            v.setPos(far.getX() + 3.5, y, far.getZ() + 5.5);
            level.addFreshEntity(v);
            desk.togglePair(far);
            for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
                if (far.equals(desk.camPos(i))) {
                    desk.setPgm(i);
                }
            }
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, -44.5, y, 58.5, 180F, 20F);
            return desk;
        });
        ticks(10);
        check("far chunks: before anyone asks, the client has none of the camera's chunks (" + farChunks(mc, cx, cz, r) + " of " + want + ")", farChunks(mc, cx, cz, r) == 0);
        byte[] first = fetchBytes("/program.jpg");
        int have = 0;
        for (int i = 0; i < 60 && have < want; i++) {
            ticks(5);
            have = farChunks(mc, cx, cz, r);
        }
        check("far chunks: asked for by the picture, all " + want + " chunks around a camera 440 blocks away arrive (" + have + ")", have == want);
        ticks(20);
        String c0 = centre(fetchBytes("/program.jpg"));
        check("far chunks: the far camera's picture is its view, a red block in front of its lens (centre " + c0 + "), not a notice", red(c0));
        var seen = new java.util.concurrent.CompletableFuture<Integer>();
        mc.execute(() -> {
            int n = 0;
            for (var e : mc.level.entitiesForRendering()) {
                n += e instanceof net.minecraft.world.entity.npc.Villager ? 1 : 0;
            }
            seen.complete(n);
        });
        check("far chunks: the actor near the far camera is known to the client (" + seen.get(5, java.util.concurrent.TimeUnit.SECONDS) + ")", seen.get() >= 1);
        onServer(server, () -> {
            level.setBlockAndUpdate(far.offset(0, 0, 4), Blocks.BLUE_WOOL.defaultBlockState());
            return null;
        });
        ticks(15);
        var blk = new java.util.concurrent.CompletableFuture<Boolean>();
        mc.execute(() -> blk.complete(mc.level.getBlockState(far.offset(0, 0, 4)).is(Blocks.BLUE_WOOL)));
        check("far chunks: a block changed at the far camera reaches the client", blk.get(5, java.util.concurrent.TimeUnit.SECONDS));
        // the watcher walks into the far area and out again, three times: the far chunks must stay
        boolean kept = true;
        StringBuilder counts = new StringBuilder();
        for (int round = 0; round < 3; round++) {
            fetchBytes("/program.jpg");
            onServer(server, () -> {
                player.teleportTo(level, far.getX() + 0.5, y, far.getZ() - 2.5, 0F, 10F);
                return null;
            });
            ticks(40);
            fetchBytes("/program.jpg");
            onServer(server, () -> {
                player.teleportTo(level, -44.5, y, 58.5, 180F, 20F);
                return null;
            });
            StringBuilder trace = new StringBuilder();
            for (int k = 0; k < 8; k++) {
                ticks(5);
                trace.append(farChunks(mc, cx, cz, r)).append(',');
            }
            log("far chunks after walking out, every 5 ticks: " + trace);
            int n = farChunks(mc, cx, cz, r);
            counts.append(n).append(' ');
            kept &= n == want;
            fetchBytes("/program.jpg");
        }
        String c1 = centre(fetchBytes("/program.jpg"));
        check("far chunks: after the watcher walked in and out of the area three times the far chunks are all still there (" + counts + "of " + want + ") and the picture is still the view (centre " + c1 + ")", kept && !c1.equals("0,0,0"));
        // nobody wants the picture any more: the area is let go
        ticks(200);
        int left = farChunks(mc, cx, cz, r);
        check("far chunks: some seconds after the last request the area is let go (" + left + " chunks left, " + RemoteChunks.areaCount(player.getUUID()) + " areas, " + RemoteChunks.serverAreas() + " on the server)", left == 0 && RemoteChunks.areaCount(player.getUUID()) == 0 && RemoteChunks.serverAreas() == 0);
        cfg.remoteReleaseSeconds = 10;
        onServer(server, () -> {
            d.unpair(far);
            level.removeBlock(dp, false);
            return null;
        });
    }

    // ---- the crane camera ----

    private static CameraBlockEntity craneBe;

    private static <T> T onServer(net.minecraft.server.MinecraftServer server, java.util.function.Supplier<T> s) throws Exception {
        var f = new java.util.concurrent.CompletableFuture<T>();
        server.execute(() -> {
            try {
                f.complete(s.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        return f.get(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void ticks(int n) throws InterruptedException {
        Thread.sleep(n * 55L);
    }

    private static void craneTests(Minecraft mc, net.minecraft.server.MinecraftServer server, ServerLevel level) throws Exception {
        BlockPos cp = new BlockPos(-30, y, 40), dp = new BlockPos(-24, y, 52);
        double cx = cp.getX() + 0.5, cz = cp.getZ() + 0.5;
        var player = level.getServer().getPlayerList().getPlayers().get(0);
        onServer(server, () -> {
            for (int x = -36; x <= -22; x++) {
                for (int z = 34; z <= 56; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, y - 1, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                    for (int h = 0; h < 6; h++) {
                        level.setBlockAndUpdate(new BlockPos(x, y + h, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            place(level, DirectorSystem.DESK, dp, Direction.SOUTH);
            ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, dp, DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
            level.setBlockAndUpdate(cp, DirectorSystem.CRANE_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
            craneBe = (CameraBlockEntity) level.getBlockEntity(cp);
            craneBe.ensureArm();
            var d = (DeskBlockEntity) level.getBlockEntity(dp);
            d.togglePair(cp);
            d.setPgm(0);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, cx, y, cz - 2.2, 0F, 10F);
            return null;
        });
        ticks(15);
        var c = craneBe;
        var desk = onServer(server, () -> (DeskBlockEntity) level.getBlockEntity(dp));
        check("crane: placed, paired to the desk, pointing the way its block faces (yaw " + c.armYaw + ")", c.isCrane() && desk.camPos(0) != null && desk.camPos(0).equals(cp) && Math.abs(c.armYaw) < 0.01);
        check("crane: has no microphone of its own", !dev.tonyd365.directorsystem.CameraKind.CRANE.builtInMic && AudioRelay.sources(desk, 0).isEmpty());
        // a right-click on the grip, through the client's own ray test and the packet
        mc.execute(() -> {
            var g = CraneGeom.grip(cp, c.armYaw, c.armPitch);
            Vec3 eye = mc.player.getEyePosition();
            double dx = g.x - eye.x, dy = g.y - eye.y, dz = g.z - eye.z;
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        });
        ticks(3);
        var clicked = new java.util.concurrent.CompletableFuture<Boolean>();
        mc.execute(() -> clicked.complete(Cranes.click(mc)));
        check("crane: the client's click on the grip is for the crane", clicked.get(5, java.util.concurrent.TimeUnit.SECONDS));
        ticks(6);
        check("crane: the right-click took hold (operator " + c.operator + ")", player.getUUID().equals(c.operator));
        var fake = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        fake.setPos(cx, y, cz - 2.0);
        check("crane: only one operator at a time", !CraneNet.grab(c, fake) && player.getUUID().equals(c.operator));
        // the operator walks round to the east side and looks down: the arm follows within its speed limit, and the crane never moves or turns the operator
        TRACE.clear();
        tracing = true;
        onServer(server, () -> {
            player.teleportTo(level, cx - 2.5, y, cz, -90F, 40F);
            return null;
        });
        ticks(90);
        tracing = false;
        float maxStep = 0;
        float[] last = null;
        for (float[] t : new java.util.ArrayList<>(TRACE)) {
            if (last != null) {
                maxStep = Math.max(maxStep, Math.max(Math.abs(CraneGeom.wrap(t[0] - last[0])), Math.abs(t[1] - last[1])));
            }
            last = t;
        }
        double[] after = onServer(server, () -> new double[] {player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()});
        check("crane: the arm followed the operator round (yaw " + c.armYaw + " of -90, pitch " + c.armPitch + " of 40)", Math.abs(c.armYaw + 90) < 2 && Math.abs(c.armPitch - 40) < 2);
        check("crane: the arm moves smoothly within its speed limit (largest step " + maxStep + " degrees a tick, limit " + CraneGeom.MAX_SPEED * 0.05F + ")", maxStep <= CraneGeom.MAX_SPEED * 0.05F + 0.05F && maxStep > 0.5F);
        check("crane: the operator was not moved or turned by the crane", Math.abs(after[0] - (cx - 2.5)) < 0.01 && Math.abs(after[2] - cz) < 0.01 && Math.abs(after[3] + 90) < 0.01 && Math.abs(after[4] - 40) < 0.01);
        // the head: zoom and tilt by the operator, the desk's camera control afterwards (the last input wins)
        float z0 = desk.zoom[0], t0 = desk.tilt[0];
        onServer(server, () -> {
            CraneNet.head(c, false, 1);
            CraneNet.head(c, true, 1);
            return null;
        });
        check("crane: the operator's scroll zooms and (with the modifier) tilts the head (zoom " + z0 + " -> " + desk.zoom[0] + ", tilt " + t0 + " -> " + desk.tilt[0] + ")", desk.zoom[0] > z0 && desk.tilt[0] > t0);
        onServer(server, () -> {
            desk.rig(0, Float.NaN, 0F, 0.5F, Float.NaN);
            return null;
        });
        check("crane: the desk's camera control sets the head after the operator (last input wins)", desk.zoom[0] == 0.5F && desk.tilt[0] == 0F);
        // a wall in the arm's way: it stops at the last free angle (first the arm is brought back behind the wall's place)
        onServer(server, () -> {
            player.teleportTo(level, cx, y, cz - 2.5, 0F, 0F);
            return null;
        });
        ticks(60);
        onServer(server, () -> {
            for (int z = 36; z <= 46; z++) {
                for (int h = 0; h <= 4; h++) {
                    level.setBlockAndUpdate(new BlockPos(cp.getX() + 4, y + h, z), Blocks.STONE.defaultBlockState());
                }
            }
            player.teleportTo(level, cx - 2.5, y, cz, -90F, 0F);
            return null;
        });
        ticks(70);
        float wallYaw = c.armYaw, wallPitch = c.armPitch;
        check("crane: the arm stops in front of a wall (yaw " + wallYaw + ", it was heading for -90) and is not inside it", wallYaw > -75 && wallYaw < -20 && !onServer(server, () -> CraneGeom.blocked(level, cp, wallYaw, wallPitch)));
        onServer(server, () -> {
            for (int z = 36; z <= 46; z++) {
                for (int h = 0; h <= 4; h++) {
                    level.setBlockAndUpdate(new BlockPos(cp.getX() + 4, y + h, z), Blocks.AIR.defaultBlockState());
                }
            }
            return null;
        });
        ticks(60);
        // every way of letting go
        check("crane: still held after all that", player.getUUID().equals(c.operator));
        onServer(server, () -> {
            player.setShiftKeyDown(true);
            return null;
        });
        ticks(4);
        check("crane: sneaking lets go", c.operator == null);
        onServer(server, () -> {
            player.setShiftKeyDown(false);
            player.teleportTo(level, cx - 2.2, y, cz, 0F, 0F);
            return CraneNet.grab(c, player);
        });
        onServer(server, () -> {
            player.teleportTo(level, cx - 9, y, cz, 0F, 0F);
            return null;
        });
        ticks(4);
        check("crane: walking too far lets go", c.operator == null);
        onServer(server, () -> {
            player.teleportTo(level, cx - 2.2, y, cz, 0F, 0F);
            return CraneNet.grab(c, player);
        });
        check("crane: right-click again lets go", onServer(server, () -> {
            boolean now = CraneNet.grab(c, player);
            return !now && c.operator == null;
        }));
        onServer(server, () -> {
            c.operator = java.util.UUID.randomUUID();
            return null;
        });
        ticks(4);
        check("crane: an operator who logged out is let go", c.operator == null);
        fake.setPos(cx, y, cz - 2.0);
        fake.setHealth(0F);
        check("crane: dying lets go (reason: " + CraneNet.releaseReason(c, fake) + ")", "died".equals(CraneNet.releaseReason(c, fake)));
        var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        check("crane: changing dimension lets go", nether != null && "changed dimension".equals(CraneNet.releaseReason(c, net.fabricmc.fabric.api.entity.FakePlayer.get(nether))));
        // unattended: it stays, survives saving and reloading, and nobody holds it afterwards
        onServer(server, () -> CraneNet.grab(c, player));
        var saved = onServer(server, () -> new Object[] {c.saveWithFullMetadata(), c.armYaw, c.armPitch});
        var tag = (net.minecraft.nbt.CompoundTag) saved[0];
        float ys = (float) saved[1], ps = (float) saved[2];
        var copy = new CameraBlockEntity(cp, c.getBlockState());
        copy.load(tag);
        check("crane: saved and loaded again it keeps its arm (yaw " + copy.armYaw + " pitch " + copy.armPitch + ") and nobody holds it", Math.abs(copy.armYaw - ys) < 1e-4 && Math.abs(copy.armPitch - ps) < 1e-4 && copy.operator == null);
        float[] left = onServer(server, () -> {
            CraneNet.release(c, player, "let go");
            return new float[] {c.armYaw, c.armPitch};
        });
        ticks(40);
        check("crane: unattended the arm stays where it was left", c.armYaw == left[0] && c.armPitch == left[1] && c.armYawV == 0 && c.armPitchV == 0);
        // the head keeps its level whatever the arm's pitch, and turns with the arm's yaw
        boolean level1 = true;
        double dyRef = Double.NaN;
        for (float pitch = CraneGeom.MIN_PITCH; pitch <= CraneGeom.MAX_PITCH; pitch += 5) {
            var rig = CameraRig.crane(cp, 30F, pitch, 10F, 5F);
            double dy = rig.lens.y - rig.pivot.y;
            if (Double.isNaN(dyRef)) {
                dyRef = dy;
            }
            level1 &= rig.pitch == -5F && Math.abs(rig.yaw - 40F) < 1e-4 && Math.abs(dy - dyRef) < 1e-6;
        }
        check("crane: the head keeps its level through the arm's whole pitch range, and turns with the arm's yaw", level1);
        // the picture is what the lens sees: a red block in front of the lens, and the lens where the model says
        onServer(server, () -> {
            c.armYaw = 0;
            c.armPitch = 0;
            c.armYawO = 0;
            c.armPitchO = 0;
            desk.rig(0, 0F, 0F, 0F, Float.NaN);
            CraneNet.broadcast(c);
            level.setBlockAndUpdate(new BlockPos(cp.getX(), y + 1, cp.getZ() + 8), Blocks.RED_WOOL.defaultBlockState());
            player.teleportTo(level, cx + 7, y + 2, cz + 1, 90F, 15F);
            return null;
        });
        ticks(12);
        shotReq = "7-crane-side";
        ticks(10);
        fetchBytes("/program.jpg");
        ticks(25);
        byte[] jpg = fetchBytes("/program.jpg");
        var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(jpg));
        int mid = img.getRGB(img.getWidth() / 2, img.getHeight() / 2), mr = (mid >> 16) & 255, mg = (mid >> 8) & 255, mb = mid & 255;
        java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("ds-8-crane-picture.jpg"), jpg);
        check("crane: its picture shows what is in front of its lens (centre pixel " + mr + "," + mg + "," + mb + ", a red block)", mr > 80 && mr > 3 * mg && mr > 3 * mb);
        // an actor in front of the lens must be in the picture: a villager 3 blocks ahead, compared with the same picture without it
        onServer(server, () -> {
            level.setBlockAndUpdate(new BlockPos(cp.getX(), y + 1, cp.getZ() + 8), Blocks.AIR.defaultBlockState());
            return null;
        });
        ticks(25);
        var base = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        onServer(server, () -> {
            var v = new net.minecraft.world.entity.npc.Villager(net.minecraft.world.entity.EntityType.VILLAGER, level);
            v.setNoAi(true);
            v.setPersistenceRequired();
            v.setPos(cx, y, cp.getZ() + 0.5 + 5.47 + 3.0);
            level.addFreshEntity(v);
            return null;
        });
        ticks(25);
        var withV = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        java.nio.file.Files.write(mc.gameDirectory.toPath().resolve("ds-10-villager-picture.jpg"), fetchBytes("/program.jpg"));
        int diff = 0;
        double sc = base.getWidth() / 1280.0;
        for (int yy = (int) (150 * sc); yy < (int) (570 * sc); yy += 2) {
            for (int xx = (int) (400 * sc); xx < (int) (880 * sc); xx += 2) {
                int a = base.getRGB(xx, yy), b = withV.getRGB(xx, yy);
                if (Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) > 60) {
                    diff++;
                }
            }
        }
        check("crane: an actor (a villager 3 blocks in front of the lens) is in the picture (" + diff + " of 50400 sampled pixels changed)", diff > 4000 * sc * sc);
        // and a far one (20 blocks ahead, small but there)
        onServer(server, () -> {
            for (var v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, new net.minecraft.world.phys.AABB(cx - 30, y - 5, cz - 5, cx + 30, y + 10, cz + 60))) {
                v.setPos(cx, y, cp.getZ() + 0.5 + 5.47 + 20.0);
            }
            return null;
        });
        ticks(25);
        var farV = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        onServer(server, () -> {
            for (var v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, new net.minecraft.world.phys.AABB(cx - 30, y - 5, cz - 5, cx + 30, y + 10, cz + 70))) {
                v.discard();
            }
            return null;
        });
        ticks(25);
        var farBase = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        int farDiff = 0;
        double fs = farBase.getWidth() / 1280.0;
        for (int yy = (int) (200 * fs); yy < (int) (520 * fs); yy++) {
            for (int xx = (int) (560 * fs); xx < (int) (720 * fs); xx++) {
                int a = farBase.getRGB(xx, yy), b = farV.getRGB(xx, yy);
                if (Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) > 60) {
                    farDiff++;
                }
            }
        }
        check("crane: an actor 20 blocks in front of the lens is in the picture too (" + farDiff + " pixels changed)", farDiff > 150 * fs * fs);
        // the program has no black band along the horizon where the fog colour should be (it was 3676 near-black pixels at the right edge before)
        var bandPic = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fetchBytes("/program.jpg")));
        int black = 0;
        for (int yy = 0; yy < bandPic.getHeight(); yy += 2) {
            for (int xx = (int) (bandPic.getWidth() * 0.8); xx < bandPic.getWidth(); xx += 2) {
                int a = bandPic.getRGB(xx, yy);
                black += (a >> 16 & 255) < 12 && (a >> 8 & 255) < 12 && (a & 255) < 12 ? 1 : 0;
            }
        }
        check("crane: no black band along the horizon in the program picture (" + black + " near-black pixels at its right edge, was 3676)", black < 700);
        var cliF = new java.util.concurrent.CompletableFuture<CameraBlockEntity>();
        mc.execute(() -> cliF.complete((CameraBlockEntity) mc.level.getBlockEntity(cp)));
        var cli = cliF.get(5, java.util.concurrent.TimeUnit.SECONDS);
        var rig = CameraRig.crane(cp, cli.armYaw(mc.getFrameTime()), cli.armPitch(mc.getFrameTime()), desk.pan[0], desk.tilt[0]);
        check("crane: the picture's lens is where the model puts it (" + Feeds.lastLens + " vs " + rig.lens + ")", Feeds.lastLens != null && Feeds.lastLens.distanceTo(rig.lens) < 0.05);
        // the operator's place, with the arm raised a little
        onServer(server, () -> {
            c.armPitch = 18;
            c.armPitchO = 18;
            CraneNet.broadcast(c);
            player.teleportTo(level, cx + 0.6, y, cz - 2.6, -15F, 12F);
            return null;
        });
        ticks(14);
        shotReq = "9-crane-operator";
        ticks(10);
        onServer(server, () -> {
            level.removeBlock(cp, false);
            return null;
        });
        ticks(5);
        check("crane: taken down, nobody holds it", onServer(server, () -> level.getBlockState(cp).isAir()) && c.operator == null);
    }

    private static byte[] fetchBytes(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + path).openConnection();
        c.setReadTimeout(8000);
        try (var in = c.getInputStream()) {
            return in.readAllBytes();
        }
    }

    // ---- PA speakers (VenueSound) into the camera microphones, heard in /program.wav ----

    /** Pretends to be a speaker's voice thread: one 20 ms sine frame per speaker every 20 ms, until stopped. */
    private static final class Pa extends Thread {
        volatile boolean stop;
        final ServerLevel level;
        final double[][] speakers;
        double phase;
        java.lang.reflect.Method venue;

        Pa(ServerLevel level, double[][] speakers) {
            this.level = level;
            this.speakers = speakers;
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("venuesound")) {
                try {
                    venue = Class.forName("dev.tonyd365.venuesound.api.SpeakerAudio").getMethod("dispatch", ServerLevel.class, BlockPos.class, double.class, double.class, double.class, int.class, short[].class);
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            }
        }

        @Override
        public void run() {
            long next = System.nanoTime();
            while (!stop) {
                short[] f = new short[960];
                for (int i = 0; i < 960; i++) {
                    f[i] = (short) (8000 * Math.sin(phase));
                    phase += 2 * Math.PI * 440 / 48000;
                }
                for (int k = 0; k < speakers.length; k++) {
                    double[] s = speakers[k];
                    if (venue != null) {
                        // through VenueSound's own API and our listener on it
                        try {
                            venue.invoke(null, level, new BlockPos(k, 0, 0), s[0], s[1], s[2], 16, f.clone());
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                    } else {
                        PaMixer.onFrame(level, new BlockPos(k, 0, 0), s[0], s[1], s[2], 16, f.clone());
                    }
                }
                next += 20_000_000L;
                try {
                    Thread.sleep(Math.max(1, (next - System.nanoTime()) / 1_000_000L));
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private static int peak(java.io.InputStream in, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        int peak = 0;
        byte[] buf = new byte[1920];
        while (System.currentTimeMillis() < end) {
            int n = in.readNBytes(buf, 0, buf.length);
            for (int i = 0; i + 1 < n; i += 2) {
                peak = Math.max(peak, Math.abs((short) ((buf[i] & 255) | (buf[i + 1] << 8))));
            }
        }
        return peak;
    }

    private static void paTests(net.minecraft.server.MinecraftServer server, ServerLevel level) {
        try {
            var holder = new Object() { double[] mic; float level1; };
            server.execute(() -> {
                // the first desk was taken apart by an earlier check: a small one of its own, with one camera
                BlockPos dp = new BlockPos(30, y, 40), cp = new BlockPos(30, y, 36);
                place(level, DirectorSystem.DESK, dp, Direction.SOUTH);
                ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, dp, DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH), null, ItemStack.EMPTY);
                level.setBlockAndUpdate(cp, DirectorSystem.CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
                var d = (DeskBlockEntity) level.getBlockEntity(dp);
                d.togglePair(cp);
                d.setPgm(0);
                PaMixer.enable();
                var pos = AudioRelay.sources(d, 0).get(0).pos();
                holder.mic = new double[] {pos.x, pos.y, pos.z};
                holder.level1 = d.micLevel[0];
            });
            Thread.sleep(300);
            double[] m = holder.mic;
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + Integer.getInteger("directorsystem.httpPort", 8765) + "/program.wav").openConnection();
            c.setReadTimeout(8000);
            var in = c.getInputStream();
            in.readNBytes(44);
            int relayedBefore = AudioRelay.relayed;
            peak(in, 500);
            // one speaker 2 blocks from the microphone (range 16): (1 - 2/16) of its level
            Pa one = new Pa(level, new double[][] {{m[0] + 2, m[1], m[2]}});
            one.start();
            peak(in, 700);
            long f0 = PaMixer.framesSent;
            long t0 = System.currentTimeMillis();
            int pOne = peak(in, 1000);
            double framesOne = (PaMixer.framesSent - f0) * 1000.0 / (System.currentTimeMillis() - t0);
            one.stop = true;
            double want = 8000 * (1 - 2.0 / 16) * holder.level1;
            check("PA" + (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("venuesound") ? " (through VenueSound's API)" : "") + ": a speaker 2 blocks from the program camera's microphone is heard in /program.wav at its distance level (peak " + pOne + ", expected about " + (int) want + ")", pOne > want * 0.8 && pOne < want * 1.15);
            peak(in, 600);
            // a speaker out of reach: nothing
            Pa far = new Pa(level, new double[][] {{m[0] + 40, m[1], m[2]}});
            far.start();
            peak(in, 700);
            int pFar = peak(in, 800);
            far.stop = true;
            check("PA: a speaker out of range is not heard (peak " + pFar + ")", pFar < 60);
            peak(in, 600);
            // two speakers in reach: their sum, still one frame every 20 ms per output
            Pa two = new Pa(level, new double[][] {{m[0] + 2, m[1], m[2]}, {m[0] - 2, m[1], m[2]}});
            two.start();
            peak(in, 700);
            f0 = PaMixer.framesSent;
            t0 = System.currentTimeMillis();
            int pTwo = peak(in, 1000);
            double framesTwo = (PaMixer.framesSent - f0) * 1000.0 / (System.currentTimeMillis() - t0);
            two.stop = true;
            check("PA: two speakers in reach add up (peak " + pTwo + ", expected about " + (int) (2 * want) + ")", pTwo > 2 * want * 0.8 && pTwo < 2 * want * 1.15);
            check("PA: two speakers do not change the number of frames per second (" + (int) framesOne + " with one, " + (int) framesTwo + " with two)", framesOne > 60 && Math.abs(framesTwo - framesOne) < framesOne * 0.1);
            check("PA: audience screens do not replay the speaker sound (" + (AudioRelay.relayed - relayedBefore) + " sounds played)", AudioRelay.relayed == relayedBefore);
            in.close();
        } catch (Exception e) {
            check("PA: " + e, false);
        }
    }

    private static void place(ServerLevel level, Block block, BlockPos pos, Direction f) {
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(ConsoleBlock.FACING, f));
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
        var state = DirectorSystem.DESK.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(main, state);
        ((ConsoleBlock) DirectorSystem.DESK).setPlacedBy(level, main, state, null, ItemStack.EMPTY);
        ccuMain = new BlockPos(-9, y, 0);
        var cs = DirectorSystem.CCU.defaultBlockState().setValue(ConsoleBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(ccuMain, cs);
        ((ConsoleBlock) DirectorSystem.CCU).setPlacedBy(level, ccuMain, cs, null, ItemStack.EMPTY);
        ccu(level).link(main);
        var d = desk(level);
        for (int i = 0; i < 16; i++) {
            Block b = i == 14 ? DirectorSystem.SLIDER_CAMERA : i == 15 ? DirectorSystem.JIB_CAMERA : DirectorSystem.CAMERA;
            cams[i] = i == 14 ? new BlockPos(0, y, -8) : i == 15 ? new BlockPos(8, y, -8) : new BlockPos(-15 + 2 * i, y, -6);
            level.setBlockAndUpdate(cams[i], b.defaultBlockState().setValue(CameraBlock.FACING, Direction.SOUTH));
            d.togglePair(cams[i]);
        }
        for (int x = -1; x <= 1; x++) {
            for (int h = 1; h <= 2; h++) {
                for (int side : new int[] {-5, 5}) {
                    BlockPos p = new BlockPos(x + side, y + h, -10);
                    level.setBlockAndUpdate(p, (side < 0 ? DirectorSystem.SCREEN : DirectorSystem.MULTIVIEW).defaultBlockState().setValue(ScreenBlock.FACING, Direction.SOUTH));
                    ((ScreenBlockEntity) level.getBlockEntity(p)).link(main);
                }
            }
        }
        // an external shotgun microphone bound to the slider camera (camera 15)
        BlockPos micPos = new BlockPos(3, y, -8);
        level.setBlockAndUpdate(micPos, DirectorSystem.SHOTGUN_MIC.defaultBlockState());
        ((MicrophoneBlockEntity) level.getBlockEntity(micPos)).camera = cams[14];
        AudioRelay.MICS.add((MicrophoneBlockEntity) level.getBlockEntity(micPos));
        // a red block 3 in front of camera 8 and a blue one in front of camera 9: each camera's picture must show its own view
        for (int h = 0; h < 2; h++) {
            level.setBlockAndUpdate(new BlockPos(-1, y + h, -3), Blocks.RED_WOOL.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(1, y + h, -3), Blocks.BLUE_WOOL.defaultBlockState());
        }
        if (BENCH) {
            // a town to draw, so a world render costs something: columns of stone, brick and glass
            var rnd = new java.util.Random(7);
            for (int x = -60; x <= 60; x += 2) {
                for (int z = 14; z <= 90; z += 2) {
                    int h = 2 + rnd.nextInt(12);
                    for (int k = 0; k < h; k++) {
                        level.setBlock(new BlockPos(x, y + k, z), (k % 3 == 2 ? Blocks.GLASS : rnd.nextBoolean() ? Blocks.STONE_BRICKS : Blocks.OAK_PLANKS).defaultBlockState(), 2);
                    }
                }
            }
        }
        look(level, 0.5, y + 3.2, 6.0, 0.5, y + 0.8, -4.0);
    }
}
