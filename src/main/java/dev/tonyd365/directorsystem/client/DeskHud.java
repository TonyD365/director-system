package dev.tonyd365.directorsystem.client;

import dev.tonyd365.directorsystem.DeskBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DeskControls;
import dev.tonyd365.directorsystem.DeskNet;
import dev.tonyd365.directorsystem.DeskPartBlock;
import dev.tonyd365.directorsystem.Panel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;

/** Finds the desk control under the crosshair, outlines it (see {@link DeskRenderer}) and prints what it is and its value. */
public final class DeskHud {
    public static BlockPos hoverMain;
    public static Panel.Control hover;
    public static Panel.Pt hoverPt;

    private DeskHud() {
    }

    public static void tick(Minecraft mc) {
        hoverMain = null;
        hover = null;
        if (mc.level == null || mc.screen != null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != BlockHitResult.Type.BLOCK || hit.getDirection() != Direction.UP) {
            return;
        }
        var state = mc.level.getBlockState(hit.getBlockPos());
        BlockPos main = state.getBlock() instanceof DeskBlock ? hit.getBlockPos() : state.getBlock() instanceof DeskPartBlock ? DeskPartBlock.mainPos(hit.getBlockPos(), state) : null;
        if (main == null || !(mc.level.getBlockState(main).getBlock() instanceof DeskBlock)) {
            return;
        }
        Panel.Pt p = Panel.local(main, mc.level.getBlockState(main).getValue(DeskBlock.FACING), hit.getLocation());
        hover = Panel.at(p.u(), p.v());
        hoverPt = p;
        hoverMain = hover == null ? null : main;
        // holding the right button on the joystick or a fader: one update per tick, so it follows at once
        if (hover != null && DeskControls.holdable(hover) && mc.options.keyUse.isDown()) {
            var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            DeskNet.writeScroll(buf, main, hit.getLocation(), 0);
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(DeskNet.HOLD, buf);
        }
    }

    public static void render(GuiGraphics g, float partial) {
        var mc = Minecraft.getInstance();
        if (hover == null || !(mc.level.getBlockEntity(hoverMain) instanceof DeskBlockEntity d)) {
            return;
        }
        String text = DeskControls.readout(d, hover) + (DeskControls.scrollable(hover) ? "  (scroll)" : "");
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 14;
        int w = mc.font.width(text);
        g.fill(x - w / 2 - 3, y - 2, x + w / 2 + 3, y + 10, 0xA0000000);
        g.drawCenteredString(mc.font, text, x, y, 0xFFFFFFFF);
    }
}
