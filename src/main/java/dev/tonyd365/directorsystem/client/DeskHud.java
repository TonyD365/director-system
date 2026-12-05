package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.ConsoleBlock;
import dev.tonyd365.directorsystem.ConsoleEntity;
import dev.tonyd365.directorsystem.ConsolePartBlock;
import dev.tonyd365.directorsystem.DeskNet;
import dev.tonyd365.directorsystem.DirectorSystem;
import dev.tonyd365.directorsystem.Panel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;

/** Finds the console control under the crosshair, outlines it (see the renderers), prints what it is and its value, and sends held buttons. */
public final class DeskHud {
    public static BlockPos hoverMain;
    public static ConsoleEntity hoverEntity;
    public static Panel.Control hover;

    private DeskHud() {
    }

    private static int watch;

    /** After a click on a console: for a second, writes where the player and the view are to the log (to find out what moves them). */
    private static void watch(Minecraft mc) {
        if (watch > 0 && mc.player != null && mc.level != null) {
            watch--;
            var below = mc.level.getBlockState(mc.player.blockPosition().below());
            DirectorSystem.LOGGER.info("console click watch {}: player {} onGround {} vel {} pitch {} yaw {} view {} camera {} fov {} below {} inBlock {}", 30 - watch, mc.player.position(), mc.player.onGround(),
                    mc.player.getDeltaMovement(), mc.player.getXRot(), mc.player.getYRot(), mc.getCameraEntity() == mc.player ? "player" : mc.getCameraEntity(), mc.gameRenderer.getMainCamera().getPosition(), mc.options.fov().get(),
                    below, !mc.level.getBlockState(mc.player.blockPosition()).getCollisionShape(mc.level, mc.player.blockPosition()).isEmpty());
        }
    }

    public static void tick(Minecraft mc) {
        watch(mc);
        if (hover != null && mc.options.keyUse.isDown() && watch == 0) {
            watch = 30;
        }
        BlockPos barMain = null;
        Panel.Control barHover = null;
        double barV = 0;
        hoverMain = null;
        hover = null;
        hoverEntity = null;
        if (mc.level != null && mc.screen == null && mc.hitResult instanceof BlockHitResult bar && bar.getDirection() == Direction.UP) {
            var s = mc.level.getBlockState(bar.getBlockPos());
            BlockPos m = s.getBlock() instanceof ConsoleBlock ? bar.getBlockPos() : s.getBlock() instanceof ConsolePartBlock pb ? pb.mainPos(bar.getBlockPos(), s) : null;
            if (m != null && mc.level.getBlockState(m).getBlock() instanceof ConsoleBlock cb && cb.panel == Panel.DESK && mc.level.getBlockEntity(m) instanceof ConsoleEntity ce) {
                var at = cb.panel.local(m, mc.level.getBlockState(m).getValue(ConsoleBlock.FACING), bar.getLocation());
                barMain = m;
                barHover = cb.panel.at(at.u(), at.v(), ce.panelPage());
                barV = at.v();
            }
        }
        TBar.tick(mc, barMain, barHover, barV);
        if (mc.level == null || mc.screen != null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != BlockHitResult.Type.BLOCK || hit.getDirection() != Direction.UP) {
            return;
        }
        var state = mc.level.getBlockState(hit.getBlockPos());
        BlockPos main = state.getBlock() instanceof ConsoleBlock ? hit.getBlockPos() : state.getBlock() instanceof ConsolePartBlock pb ? pb.mainPos(hit.getBlockPos(), state) : null;
        if (main == null || !(mc.level.getBlockState(main).getBlock() instanceof ConsoleBlock) || !(mc.level.getBlockEntity(main) instanceof ConsoleEntity ce)) {
            return;
        }
        Panel.Pt p = ce.panel().local(main, mc.level.getBlockState(main).getValue(ConsoleBlock.FACING), hit.getLocation());
        hover = ce.panel().at(p.u(), p.v(), ce.panelPage());
        hoverEntity = hover == null ? null : ce;
        hoverMain = hover == null ? null : main;
        // holding the right button on the joystick or a fader: one update per tick, so it follows at once
        if (hover != null && ce.holdable(hover) && mc.options.keyUse.isDown()) {
            var buf = PacketByteBufs.create();
            DeskNet.writeScroll(buf, main, hit.getLocation(), 0);
            ClientPlayNetworking.send(DeskNet.HOLD, buf);
        }
    }

    /** A viewfinder frame for the operator of a handheld camera: orange when on program, green on preview. */
    private static void viewfinder(GuiGraphics g, Minecraft mc) {
        if (mc.player == null || mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) {
            return;
        }
        for (var d : Feeds.desks) {
            for (int i = 0; i < dev.tonyd365.directorsystem.DeskBlockEntity.SLOTS; i++) {
                if (mc.player.getUUID().equals(d.men[i]) && d.status[i] == dev.tonyd365.directorsystem.DeskBlockEntity.OK) {
                    var t = d.tallyOf(i);
                    int col = t == dev.tonyd365.directorsystem.Tally.PGM ? 0xFFFF8A1F : t == dev.tonyd365.directorsystem.Tally.PVW ? 0xFF2EE86A : 0x66FFFFFF;
                    int w = g.guiWidth(), h = g.guiHeight(), k = t == dev.tonyd365.directorsystem.Tally.OFF ? 1 : 3;
                    g.fill(0, 0, w, k, col);
                    g.fill(0, h - k, w, h, col);
                    g.fill(0, 0, k, h, col);
                    g.fill(w - k, 0, w, h, col);
                    g.drawString(mc.font, "CAM " + (i + 1) + (t == dev.tonyd365.directorsystem.Tally.PGM ? "  ON AIR" : t == dev.tonyd365.directorsystem.Tally.PVW ? "  NEXT" : ""), 8, 8, col, true);
                    return;
                }
            }
        }
    }

    public static void render(GuiGraphics g, float partial) {
        var mc = Minecraft.getInstance();
        viewfinder(g, mc);
        CamControlClient.hud(g, mc);
        if (hover == null || hoverEntity == null) {
            return;
        }
        String text = hoverEntity.readout(hover) + (hoverEntity.scrollable(hover) ? "  (scroll)" : "");
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 14;
        int w = mc.font.width(text);
        g.fill(x - w / 2 - 3, y - 2, x + w / 2 + 3, y + 10, 0xA0000000);
        g.drawCenteredString(mc.font, text, x, y, 0xFFFFFFFF);
    }
}
