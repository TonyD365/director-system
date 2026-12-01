package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.CameraBlockEntity;
import dev.tonyd365.directorsystem.CraneGeom;
import dev.tonyd365.directorsystem.CraneNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The crane cameras this client knows, and what the player does at one: a right-click on the grip takes hold or lets go; scroll zooms (tilts with Ctrl or Alt). */
public final class Cranes {
    static final List<CameraBlockEntity> LIST = new ArrayList<>();
    private static final double REACH = 4.5;

    private Cranes() {
    }

    /** The crane this player holds. */
    public static CameraBlockEntity operating() {
        var mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        for (CameraBlockEntity c : LIST) {
            if (mc.player.getUUID().equals(c.operator)) {
                return c;
            }
        }
        return null;
    }

    /** A right-click: true when it was for a crane (the game then does nothing else with it). */
    public static boolean click(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null) {
            return false;
        }
        CameraBlockEntity held = operating();
        if (held != null) {
            send(held.getBlockPos());
            return true;
        }
        Vec3 eye = mc.player.getEyePosition(), end = eye.add(mc.player.getViewVector(1F).scale(REACH));
        double blockDist = mc.hitResult instanceof BlockHitResult h && h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? h.getLocation().distanceTo(eye) : Double.MAX_VALUE;
        CameraBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (CameraBlockEntity c : LIST) {
            c.ensureArm();
            var hit = CraneGeom.gripBox(c.getBlockPos(), c.armYaw(mc.getFrameTime()), c.armPitch(mc.getFrameTime())).clip(eye, end);
            if (hit.isPresent() && hit.get().distanceTo(eye) < bestDist) {
                best = c;
                bestDist = hit.get().distanceTo(eye);
            }
        }
        if (best != null && bestDist < blockDist) {
            send(best.getBlockPos());
            return true;
        }
        return false;
    }

    private static void send(BlockPos pos) {
        var buf = PacketByteBufs.create();
        buf.writeBlockPos(pos);
        ClientPlayNetworking.send(CraneNet.GRAB, buf);
    }

    /** The scroll wheel while holding a crane: zoom, or tilt with Ctrl or Alt held. */
    public static boolean scroll(Minecraft mc, double dy) {
        CameraBlockEntity held = mc.screen == null ? operating() : null;
        if (held == null || dy == 0) {
            return false;
        }
        var buf = PacketByteBufs.create();
        buf.writeBlockPos(held.getBlockPos());
        buf.writeBoolean(net.minecraft.client.gui.screens.Screen.hasControlDown() || net.minecraft.client.gui.screens.Screen.hasAltDown());
        buf.writeByte(dy > 0 ? 1 : -1);
        ClientPlayNetworking.send(CraneNet.HEAD, buf);
        return true;
    }
}
