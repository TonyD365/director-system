package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.CameraBlock;
import dev.tonyd365.directorsystem.CcuBlockEntity;
import dev.tonyd365.directorsystem.ConsoleBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.Panel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

import java.util.Arrays;

/** The camera control unit, drawn in code and kept in video memory like the desk; the joystick follows the held position without any easing. */
public class CcuRenderer implements BlockEntityRenderer<CcuBlockEntity> {
    public CcuRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public boolean shouldRenderOffScreen(CcuBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void render(CcuBlockEntity u, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.player.distanceToSqr(u.getBlockPos().getX() + 0.5, u.getBlockPos().getY(), u.getBlockPos().getZ() + 0.5) > 40 * 40) {
            return;
        }
        Panel panel = Panel.CCU;
        DeskBlockEntity d = u.desk();
        float[] defl = u.stick(mc.level.getGameTime());
        String kind = "NO CAMERA";
        if (d != null && d.men[d.ctrlSel] != null) {
            kind = "HANDHELD";
        } else if (d != null && d.camPos(d.ctrlSel) != null && mc.level.getBlockState(d.camPos(d.ctrlSel)).getBlock() instanceof CameraBlock cb) {
            kind = cb.kind.name();
        }
        String key = light + "|" + (d == null ? "unlinked" : d.ctrlPage + "," + d.ctrlSel + "," + d.speed + "," + d.storeArmed + Arrays.toString(d.hasPreset[d.ctrlSel]) + Math.round(d.pan[d.ctrlSel]) + "," + Math.round(d.tilt[d.ctrlSel])
                + "," + Math.round(d.zoom[d.ctrlSel] * 100) + "," + Math.round(d.track[d.ctrlSel] * 100) + kind) + Math.round(defl[0] * 20) + "," + Math.round(defl[1] * 20);
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-u.getBlockState().getValue(ConsoleBlock.FACING).get2DDataValue() * 90F));
        ps.translate(-0.5, 0, -0.5);
        String kindF = kind;
        Baked.draw(u, key, ps, buffers, (p, out) -> solid(new PanelDraw(p, out, panel.mainCol, light), panel, d, defl, kindF));
        if (DeskHud.hoverMain != null && DeskHud.hoverMain.equals(u.getBlockPos()) && DeskHud.hover != null) {
            Panel.Control c = DeskHud.hover;
            PanelDraw g = new PanelDraw(ps, buffers, panel.mainCol, PanelDraw.FULL_BRIGHT);
            double y = ConsoleGfx.KEY_Y + ConsoleGfx.PLATE_H + (c.kind().equals("button") ? ConsoleGfx.KEY_H : 0.35) + 0.05;
            g.box(c.x() - 2, c.y() - 2, c.w() + 4, 1.4, y, 0.1, 0xFFFFFF);
            g.box(c.x() - 2, c.y() + c.h() + 0.6, c.w() + 4, 1.4, y, 0.1, 0xFFFFFF);
            g.box(c.x() - 2, c.y() - 2, 1.4, c.h() + 4, y, 0.1, 0xFFFFFF);
            g.box(c.x() + c.w() + 0.6, c.y() - 2, 1.4, c.h() + 4, y, 0.1, 0xFFFFFF);
        }
        ps.popPose();
    }

    private static void solid(PanelDraw g, Panel panel, DeskBlockEntity d, float[] defl, String kind) {
        ConsoleGfx.base(g, panel, c -> {
            if (d == null) {
                return -1;
            }
            String[] id = c.id().split("\\.");
            return switch (id[0]) {
                case "sel" -> id[1].equals("shift") ? (d.ctrlSel / DeskBlockEntity.KEYS != d.ctrlPage ? ConsoleGfx.ORANGE : -1)
                        : d.ctrlPage * DeskBlockEntity.KEYS + Integer.parseInt(id[1]) == d.ctrlSel ? ConsoleGfx.GREEN : -1;
                case "speed" -> Integer.parseInt(id[1]) == d.speed ? ConsoleGfx.GREEN : -1;
                case "preset" -> d.hasPreset[d.ctrlSel][Integer.parseInt(id[1])] ? ConsoleGfx.BLUE : -1;
                case "store" -> d.storeArmed ? ConsoleGfx.ORANGE : -1;
                case "mic" -> id[1].equals("builtin") ? (d.micOn[d.ctrlSel] ? ConsoleGfx.GREEN : -1) : id[1].equals("ext") ? (d.extOn[d.ctrlSel] ? ConsoleGfx.GREEN : -1) : -1;
                default -> -1;
            };
        }, c -> {
            String[] id = c.id().split("\\.");
            return d != null && id[0].equals("sel") && !id[1].equals("shift") ? String.valueOf(d.ctrlPage * DeskBlockEntity.KEYS + Integer.parseInt(id[1]) + 1) : c.text();
        }, 0);
        Panel.Extra lcd = panel.extras.get(0);
        double top = ConsoleGfx.KEY_Y + ConsoleGfx.PLATE_H + 0.7;
        if (d == null) {
            g.text("NOT LINKED", lcd.x() + 8, lcd.y() + 5, top, 2.4, 0xFFFF8080);
            g.text("tune a Pairing Remote on a desk, then use it here", lcd.x() + 8, lcd.y() + 25, top, 1.3, 0xFF9A9EAA);
        } else {
            int s = d.ctrlSel;
            ConsoleGfx.handle(g, panel.byId("zoom"), d.zoom[s], 12, 3.5);
            if (!d.isCrane(s)) {
                ConsoleGfx.handle(g, panel.byId("track"), d.track[s], 12, 3.5);
            }
            ConsoleGfx.handle(g, panel.byId("mic.level"), d.micLevel[s], 10, 3.5);
            ConsoleGfx.stick(g, panel.byId("stick"), defl[0] * 26, defl[1] * 22);
            g.text("CAM " + (s + 1) + "  " + kind, lcd.x() + 8, lcd.y() + 4, top, 2.2, 0xFFFFC080);
            g.text("PAN " + Math.round(d.pan[s]) + "   TILT " + Math.round(d.tilt[s]) + "   ZOOM " + Math.round(d.zoom[s] * 100) + "%   " + (d.isCrane(s) ? "ARM: MANUAL" : "TRACK " + Math.round(d.track[s] * 100) + "%") + "   MIC " + (d.micOn[s] ? "IN" : "-") + "/" + (d.extOn[s] ? "EXT" : "-") + " " + Math.round(d.micLevel[s] * 100) + "%",
                    lcd.x() + 8, lcd.y() + 24, top, 1.5, 0xFF9EE8B8);
        }
    }
}
