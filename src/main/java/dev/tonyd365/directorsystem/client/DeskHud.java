package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.ConsoleBlock;
import dev.tonyd365.directorsystem.ConsoleEntity;
import dev.tonyd365.directorsystem.ConsolePartBlock;
import dev.tonyd365.directorsystem.DeskNet;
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

    public static void tick(Minecraft mc) {
        hoverMain = null;
        hover = null;
        hoverEntity = null;
        if (mc.level == null || mc.screen != null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != BlockHitResult.Type.BLOCK || hit.getDirection() != Direction.UP) {
            return;
        }
        var state = mc.level.getBlockState(hit.getBlockPos());
        BlockPos main = state.getBlock() instanceof ConsoleBlock ? hit.getBlockPos() : state.getBlock() instanceof ConsolePartBlock pb ? pb.mainPos(hit.getBlockPos(), state) : null;
        if (main == null || !(mc.level.getBlockState(main).getBlock() instanceof ConsoleBlock) || !(mc.level.getBlockEntity(main) instanceof ConsoleEntity ce)) {
            return;
        }
        Panel.Pt p = ce.panel().local(main, mc.level.getBlockState(main).getValue(ConsoleBlock.FACING), hit.getLocation());
        hover = ce.panel().at(p.u(), p.v());
        hoverEntity = hover == null ? null : ce;
        hoverMain = hover == null ? null : main;
        // holding the right button on the joystick or a fader: one update per tick, so it follows at once
        if (hover != null && ce.holdable(hover) && mc.options.keyUse.isDown()) {
            var buf = PacketByteBufs.create();
            DeskNet.writeScroll(buf, main, hit.getLocation(), 0);
            ClientPlayNetworking.send(DeskNet.HOLD, buf);
        }
    }

    public static void render(GuiGraphics g, float partial) {
        var mc = Minecraft.getInstance();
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
