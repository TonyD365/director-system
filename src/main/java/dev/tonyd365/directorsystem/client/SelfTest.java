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
                desk(level, "tbar");
                click(level, Panel.DESK, main, "tbar", 0.5, 0.9);
                check("T-bar: pushed part way mixes both cameras on air (tbar " + d.tbar + ")", d.tbar > 0 && d.tbar < 0.3F && d.tallyOf(7) == Tally.PGM && d.tallyOf(8) == Tally.PGM);
                click(level, Panel.DESK, main, "tbar", 0.5, 0.0);
                check("T-bar: pushed to the end swaps program and preview", d.pgm == 7 && d.pvw == 8 && d.tbar == 0);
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
            case 560 -> {
                log("RESULT " + (failures.get() == 0 ? "PASS" : "FAIL") + ": " + (checks.get() - failures.get()) + "/" + checks.get() + " checks");
                mc.stop();
            }
            default -> { }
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
