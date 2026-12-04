package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.ConsoleBlock;
import dev.tonyd365.directorsystem.ConsolePartBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DeskNet;
import dev.tonyd365.directorsystem.Panel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;

import java.util.HashMap;
import java.util.Map;

/**
 * The T-bar on this client. Dragging: the right button held on the handle, the bar follows the crosshair every frame and the position
 * goes to the server every tick; what the server echoes for that bar is ignored until 300 ms after letting go. Everything else (other
 * players' drags, AUTO) is drawn between the ticks, so a mix is smooth at the frame rate, not 20 steps a second.
 */
public final class TBar {
    /** How far from the middle of the handle (panel pixels) a right-click takes hold of it. */
    private static final double GRAB = 16, DEPTH = 16;
    private static final long ECHO_MS = 300;

    private static BlockPos desk;
    private static boolean dragging;
    private static float value;
    private static long releasedAt;
    private static int pgm, pvw;
    /** Self-test: where the drag is (0..1) instead of the crosshair; negative = off. */
    public static volatile float scripted = -1;

    private static final class Smooth {
        float from, to;
        double at;
        int pgm, pvw;
    }

    private static final Map<BlockPos, Smooth> SMOOTH = new HashMap<>();

    private TBar() {
    }

    static double handleV(Panel.Control k, float v) {
        return k.y() + (1 - v) * (k.h() - DEPTH) + DEPTH / 2;
    }

    private static float at(Panel.Control k, double v) {
        return (float) Mth.clamp(1 - (v - k.y() - DEPTH / 2) / (k.h() - DEPTH), 0, 1);
    }

    /** The crosshair's place on the T-bar of the dragged desk, or -1 when it is not on that desk's top. */
    private static float crosshair(Minecraft mc) {
        if (scripted >= 0) {
            return scripted;
        }
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getDirection() != Direction.UP) {
            return -1;
        }
        var state = mc.level.getBlockState(hit.getBlockPos());
        BlockPos main = state.getBlock() instanceof ConsoleBlock ? hit.getBlockPos() : state.getBlock() instanceof ConsolePartBlock pb ? pb.mainPos(hit.getBlockPos(), state) : null;
        if (main == null || !main.equals(desk) || !(mc.level.getBlockState(main).getBlock() instanceof ConsoleBlock)) {
            return -1;
        }
        var p = Panel.DESK.local(main, mc.level.getBlockState(main).getValue(ConsoleBlock.FACING), hit.getLocation());
        return at(Panel.DESK.byId("tbar"), p.v());
    }

    /** Once per client tick (called by the HUD with what is under the crosshair). */
    static void tick(Minecraft mc, BlockPos hoverMain, Panel.Control hover, double hoverV) {
        if (mc.level == null) {
            dragging = false;
            desk = null;
            return;
        }
        boolean down = mc.options.keyUse.isDown() && mc.screen == null;
        if (!dragging && down && hover != null && hover.id().equals("tbar") && mc.level.getBlockEntity(hoverMain) instanceof DeskBlockEntity d
                && Math.abs(hoverV - handleV(hover, shown(d, 0))) <= GRAB) {
            start(d);
        }
        if (dragging && !(mc.level.getBlockEntity(desk) instanceof DeskBlockEntity)) {
            dragging = false;
        } else if (dragging) {
            float v = crosshair(mc);
            if (v >= 0) {
                value = v;
            }
            send(down || scripted >= 0);
            if (!down && scripted < 0) {
                stop();
            }
        }
    }

    public static void start(DeskBlockEntity d) {
        float from = shown(d, 0);
        desk = d.getBlockPos().immutable();
        value = from;
        dragging = true;
        pgm = d.pgm;
        pvw = d.pvw;
    }

    /** Lets go: the server swaps the pictures if the bar is at its end. */
    public static void stop() {
        if (dragging) {
            send(false);
            dragging = false;
            scripted = -1;
            releasedAt = System.currentTimeMillis();
        }
    }

    private static void send(boolean held) {
        var buf = PacketByteBufs.create();
        buf.writeBlockPos(desk);
        buf.writeFloat(value);
        buf.writeBoolean(held);
        ClientPlayNetworking.send(DeskNet.TBAR, buf);
    }

    private static boolean own(DeskBlockEntity d) {
        if (desk == null || !desk.equals(d.getBlockPos()) || !(dragging || System.currentTimeMillis() - releasedAt < ECHO_MS)) {
            return false;
        }
        if (d.pgm != pgm || d.pvw != pvw) {
            releasedAt = 0;     // the pictures have traded places: the server's bar (back at the start) is the truth
            return false;
        }
        return true;
    }

    /** The bar as drawn now, 0..1. */
    public static float shown(DeskBlockEntity d, float partial) {
        var mc = Minecraft.getInstance();
        if (own(d)) {
            if (dragging) {
                float v = crosshair(mc);
                return v >= 0 ? v : value;
            }
            return value;
        }
        double now = (d.getLevel() == null ? 0 : d.getLevel().getGameTime()) + partial;
        Smooth s = SMOOTH.computeIfAbsent(d.getBlockPos(), k -> {
            Smooth n = new Smooth();
            n.from = n.to = d.tbar;
            return n;
        });
        if (s.pgm != d.pgm || s.pvw != d.pvw) {
            s.from = s.to = d.tbar;
        } else if (s.to != d.tbar) {
            s.from = s.from + (s.to - s.from) * (float) Mth.clamp(now - s.at, 0, 1);
            s.to = d.tbar;
            s.at = now;
        }
        s.pgm = d.pgm;
        s.pvw = d.pvw;
        return s.from + (s.to - s.from) * (float) Mth.clamp(now - s.at, 0, 1);
    }

    /** How far the mix from program to preview is, as drawn now: AUTO by the time since it started, else the bar. */
    public static float blend(DeskBlockEntity d, float partial) {
        if (d.mix > 0 && d.getLevel() != null) {
            return (float) Mth.clamp((d.getLevel().getGameTime() + partial - d.mixStart) / (double) Math.max(1, d.mixLen), 0, 1);
        }
        return shown(d, partial);
    }
}
