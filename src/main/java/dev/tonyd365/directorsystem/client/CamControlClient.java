package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.CamControl;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.Map;

/**
 * Control mode on this client: the mouse pans and tilts the camera (the game's sensitivity and invert-Y), the wheel zooms, W/S move a
 * slider or jib along; the player's own view and movement are frozen. The camera's head is drawn from this client's own values at once
 * (the server's echo is ignored until 300 ms after letting go). Also: other cameras' moves are drawn between the ticks.
 */
public final class CamControlClient {
    private static final long ECHO_MS = 300;
    private static BlockPos desk;
    private static int slot;
    private static boolean active, armed;
    private static long endedAt;
    /** pan, tilt (degrees), zoom, track (0..1): predicted, and what has not gone to the server yet. */
    private static final float[] value = new float[4], pending = new float[4];

    private CamControlClient() {
    }

    public static boolean active() {
        return active;
    }

    static void state(Minecraft mc, boolean on, BlockPos d, int s) {
        if (on && mc.level != null && mc.level.getBlockEntity(d) instanceof DeskBlockEntity be) {
            desk = d.immutable();
            slot = s;
            active = true;
            armed = false;
            value[0] = be.pan[s];
            value[1] = be.tilt[s];
            value[2] = be.zoom[s];
            value[3] = be.track[s];
            java.util.Arrays.fill(pending, 0);
        } else if (active) {
            active = false;
            endedAt = System.currentTimeMillis();
        }
    }

    /** Whether this client's own values count for this camera now. */
    public static boolean owns(DeskBlockEntity d, int s) {
        return desk != null && s == slot && desk.equals(d.getBlockPos()) && (active || System.currentTimeMillis() - endedAt < ECHO_MS);
    }

    private static void add(int i, float delta) {
        float lo = i == 0 ? -90 : i == 1 ? -45 : 0, hi = i == 0 ? 90 : i == 1 ? 45 : 1;
        float v = Mth.clamp(value[i] + delta, lo, hi);
        pending[i] += v - value[i];
        value[i] = v;
    }

    /** The mouse moved by this much (the game's raw units). */
    public static void mouse(double dx, double dy) {
        var mc = Minecraft.getInstance();
        double s = mc.options.sensitivity().get() * 0.6 + 0.2;
        double k = s * s * s * 8 * 0.15 * (70 - 58 * value[2]) / 70;   // as the game turns the player; finer the further the camera is zoomed in
        add(0, (float) (dx * k));
        add(1, (float) (-dy * k * (mc.options.invertYMouse().get() ? -1 : 1)));
    }

    public static void scroll(double dir) {
        add(2, dir > 0 ? 0.04F : -0.04F);
    }

    /** A fresh right-click while controlling lets go. */
    public static void click() {
        if (armed) {
            leave();
        }
    }

    public static void leave() {
        if (active) {
            ClientPlayNetworking.send(CamControl.END, PacketByteBufs.create());
            active = false;
            endedAt = System.currentTimeMillis();
        }
    }

    /** Every client tick (at most 20 messages a second). */
    static void tick(Minecraft mc) {
        if (mc.level == null) {
            active = false;
            desk = null;
            return;
        }
        if (!active) {
            return;
        }
        if (mc.screen instanceof PauseScreen) {   // Esc
            mc.setScreen(null);
            leave();
            return;
        }
        if (mc.options.keyShift.isDown()) {
            leave();
            return;
        }
        armed |= !mc.options.keyUse.isDown();
        float along = (mc.options.keyUp.isDown() ? 0.015F : 0) - (mc.options.keyDown.isDown() ? 0.015F : 0);
        if (along != 0) {
            add(3, along);
        }
        if (pending[0] != 0 || pending[1] != 0 || pending[2] != 0 || pending[3] != 0) {
            var buf = PacketByteBufs.create();
            for (float p : pending) {
                buf.writeFloat(p);
            }
            ClientPlayNetworking.send(CamControl.MOVE, buf);
            java.util.Arrays.fill(pending, 0);
        }
    }

    /** Every frame, before anything draws the camera: this client's values into its copy of the desk. */
    static void frame(Minecraft mc) {
        if (desk != null && mc.level != null && mc.level.getBlockEntity(desk) instanceof DeskBlockEntity d && owns(d, slot)) {
            d.applyRig(slot, value[0], value[1], value[2], value[3]);
        }
    }

    static void hud(GuiGraphics g, Minecraft mc) {
        if (!active) {
            return;
        }
        String top = "CONTROLLING CAM " + (slot + 1) + " (Esc to leave)";
        String values = String.format("pan %.0f   tilt %.0f   zoom %d%%", value[0], value[1], Math.round(value[2] * 100));
        int x = g.guiWidth() / 2, w = Math.max(mc.font.width(top), mc.font.width(values)) / 2 + 4;
        g.fill(x - w, 6, x + w, 30, 0xA0000000);
        g.drawCenteredString(mc.font, top, x, 9, 0xFFFF8A1F);
        g.drawCenteredString(mc.font, values, x, 20, 0xFFFFFFFF);
    }

    // ---- everyone else's cameras: drawn between the ticks ----

    private static final class Smooth {
        final float[] from = new float[4], to = new float[4];
        double at;
    }

    private static final Map<Long, Smooth> SMOOTH = new HashMap<>();

    /** pan, tilt, zoom, track of a camera as drawn now. */
    static float[] rig(DeskBlockEntity d, int s, float partial) {
        float[] now = {d.pan[s], d.tilt[s], d.zoom[s], d.track[s]};
        if (owns(d, s) || d.getLevel() == null) {
            return now;
        }
        double t = d.getLevel().getGameTime() + partial;
        Smooth m = SMOOTH.computeIfAbsent(d.getBlockPos().asLong() * 64 + s, k -> {
            Smooth n = new Smooth();
            System.arraycopy(now, 0, n.from, 0, 4);
            System.arraycopy(now, 0, n.to, 0, 4);
            return n;
        });
        float a = (float) Mth.clamp(t - m.at, 0, 1);
        if (!java.util.Arrays.equals(m.to, now)) {
            for (int i = 0; i < 4; i++) {
                m.from[i] += (m.to[i] - m.from[i]) * a;
                m.to[i] = now[i];
            }
            m.at = t;
            a = 0;
        }
        float[] out = new float[4];
        for (int i = 0; i < 4; i++) {
            out[i] = m.from[i] + (m.to[i] - m.from[i]) * a;
        }
        return out;
    }
}
