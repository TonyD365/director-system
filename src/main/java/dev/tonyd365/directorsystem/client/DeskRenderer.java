package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.ConsoleBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.Gfx;
import dev.tonyd365.directorsystem.Panel;
import dev.tonyd365.directorsystem.Tally;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import org.joml.Matrix4f;

import java.util.Arrays;

/**
 * The director desk, drawn entirely in code (no printed picture, like StageDesk): plates, key caps, letters, fader
 * slots, the monitor. The solid drawing is kept in video memory ({@link Baked}) and redrawn only when the desk's state
 * changes; only the live pictures and the hover outline are drawn every frame.
 */
public class DeskRenderer implements BlockEntityRenderer<DeskBlockEntity> {
    private static final int NEAR = 40;
    /** The monitor's front plane (v, panel pixels) and where the top of its face is (block pixels). */
    private static final double PLANE = 24.5, FACE_TOP = 54.5;
    private static final double[] PVW = {16, 12, 296, 166}, PGM = {328, 12, 296, 166};
    /** The camera grid under the two pictures: 8 columns, 2 rows. */
    private static final double GX = 16, GY = 190, CW = 72, CH = 36, GAP = 4;

    public DeskRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public boolean shouldRenderOffScreen(DeskBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    private static double fy(double fv) {
        return FACE_TOP - fv / 8;
    }

    @Override
    public void render(DeskBlockEntity d, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceToSqr(d.getBlockPos().getX() + 0.5, d.getBlockPos().getY(), d.getBlockPos().getZ() + 0.5) > NEAR * NEAR) {
            return;
        }
        Panel panel = Panel.DESK;
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-d.getBlockState().getValue(ConsoleBlock.FACING).get2DDataValue() * 90F));
        ps.translate(-0.5, 0, -0.5);
        Baked.draw(d, key(d, light), ps, buffers, (p, out) -> solid(new PanelDraw(p, out, panel.mainCol, light), d, panel));
        // the T-bar handle moves every frame: not part of the kept geometry
        ConsoleGfx.handle(new PanelDraw(ps, buffers, panel.mainCol, light), panel.byId("tbar"), TBar.shown(d, partial), 16, 4);
        // live: the pictures on the monitor and the outline of the control under the crosshair
        // both monitors sit above the deck, about 4.8 blocks wide, centred on the main block (before turning)
        var turn = Axis.YP.rotationDegrees(-d.getBlockState().getValue(ConsoleBlock.FACING).get2DDataValue() * 90F).transform(new org.joml.Vector3f(0F, 0, -0.31F));
        double seen = Feeds.seen(new net.minecraft.world.phys.Vec3(d.getBlockPos().getX() + 0.5 + turn.x, d.getBlockPos().getY() + 2.65, d.getBlockPos().getZ() + 0.5 + turn.z), 2.5, null);
        if (seen >= 0) {
            if (d.pvw >= 0 && d.status[d.pvw] == DeskBlockEntity.OK) {
                picture(ps, buffers, Feeds.camera(d.getBlockPos(), d.pvw, seen), PVW, panel.mainCol);
            }
            picture(ps, buffers, Feeds.program(d.getBlockPos(), seen), PGM, panel.mainCol);
        }
        if (DeskHud.hoverMain != null && DeskHud.hoverMain.equals(d.getBlockPos()) && DeskHud.hover != null) {
            Panel.Control c = DeskHud.hover;
            PanelDraw g = new PanelDraw(ps, buffers, panel.mainCol, PanelDraw.FULL_BRIGHT);
            double y = ConsoleGfx.KEY_Y + ConsoleGfx.PLATE_H + (c.kind().equals("button") || c.kind().equals("text") ? ConsoleGfx.KEY_H : 0.35) + 0.05;
            g.box(c.x() - 2, c.y() - 2, c.w() + 4, 1.4, y, 0.1, 0xFFFFFF);
            g.box(c.x() - 2, c.y() + c.h() + 0.6, c.w() + 4, 1.4, y, 0.1, 0xFFFFFF);
            g.box(c.x() - 2, c.y() - 2, 1.4, c.h() + 4, y, 0.1, 0xFFFFFF);
            g.box(c.x() + c.w() + 0.6, c.y() - 2, 1.4, c.h() + 4, y, 0.1, 0xFFFFFF);
        }
        ps.popPose();
    }

    private static long airSeconds(DeskBlockEntity d) {
        var mc = Minecraft.getInstance();
        return d.airSince < 0 || mc.level == null ? -1 : Math.max(0, (mc.level.getGameTime() - d.airSince) / 20);
    }

    private static Object key(DeskBlockEntity d, int light) {
        StringBuilder sb = new StringBuilder();
        sb.append(light).append('|').append(d.page).append(d.mvPage).append(d.ctrlPage).append(d.pgm).append(',').append(d.pvw).append(',').append(d.mix > 0).append(',').append(d.tbar > 0).append(Math.round(d.tbar * 20)).append(',').append(d.gfxPage).append(',').append(d.mixLen).append(',').append(d.screenSrc);
        sb.append(Arrays.toString(d.gfxOn)).append(Arrays.toString(d.gfxColor)).append(Arrays.toString(d.status));
        for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
            sb.append(d.tallyOf(i).ordinal());
        }
        sb.append(String.join("\n", d.text)).append(d.cueSel).append(',').append(d.cueOn).append(Arrays.deepToString(d.cues));
        sb.append(airSeconds(d));
        return sb.toString();
    }

    private static void solid(PanelDraw g, DeskBlockEntity d, Panel panel) {
        boolean mixing = d.mix > 0 || d.blend() > 0;
        ConsoleGfx.base(g, panel, c -> {
            String[] id = c.id().split("\\.");
            switch (id[0]) {
                case "shift" -> {
                    return d.shiftLit() ? ConsoleGfx.ORANGE : -1;
                }
                case "pgm" -> {
                    int slot = d.slotOfKey(Integer.parseInt(id[1]));
                    return d.pgm == slot || (mixing && d.pvw == slot && slot >= 0) ? ConsoleGfx.ORANGE : -1;
                }
                case "pvw" -> {
                    int slot = d.slotOfKey(Integer.parseInt(id[1]));
                    return d.pvw == slot ? ConsoleGfx.GREEN : -1;
                }
                case "auto" -> {
                    return d.mix > 0 ? ConsoleGfx.ORANGE : -1;
                }
                case "ftb" -> {
                    return d.pgm == -1 ? ConsoleGfx.RED : -1;
                }
                case "cue" -> {
                    if (id[1].equals("go")) {
                        return d.cueOn >= 0 ? ConsoleGfx.GREEN : -1;
                    }
                    if (id[1].length() == 1 && Character.isDigit(id[1].charAt(0))) {
                        int i = Integer.parseInt(id[1]);
                        return d.cueOn == i ? ConsoleGfx.ORANGE : d.cueSel == i ? ConsoleGfx.GREEN : -1;
                    }
                    return -1;
                }
                case "rate" -> {
                    return DeskBlockEntity.MIX_LENGTHS[Integer.parseInt(id[1])] == d.mixLen ? ConsoleGfx.GREEN : -1;
                }
                case "screen" -> {
                    return Integer.parseInt(id[1]) == d.screenSrc ? (d.screenSrc == 1 ? ConsoleGfx.GREEN : ConsoleGfx.ORANGE) : -1;
                }
                case "gfx" -> {
                    if (id[1].equals("page")) {
                        return -1;
                    }
                    if (id[1].equals("text")) {
                        return -1;
                    }
                    int i = Integer.parseInt(id[2]);
                    int pal = Gfx.PALETTE[d.gfxColor[i]] & 0xFFFFFF;
                    return id[1].equals("color") || d.gfxOn[i] && id[1].equals("toggle") ? pal : -1;
                }
                default -> {
                    return -1;
                }
            }
        }, c -> {
            String[] id = c.id().split("\\.");
            if (c.id().equals("gfx.page")) {
                return d.gfxPage == 0 ? "PAGE: GRAPHICS" : "PAGE: CUE LIST";
            }
            return (id[0].equals("pgm") || id[0].equals("pvw")) && !id[1].equals("16") ? String.valueOf(d.page * DeskBlockEntity.KEYS + Integer.parseInt(id[1]) + 1) : c.text();
        }, d.gfxPage);
        double top = ConsoleGfx.KEY_Y + ConsoleGfx.PLATE_H + 0.7;
        for (Panel.Extra e : panel.extras) {
            if (e.kind().equals("timer")) {
                long t = airSeconds(d);
                g.textCentered(t < 0 ? "--:--:--" : String.format("%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60), e.x(), e.x() + e.w(), e.y() + 3, top, 1.3, t < 0 ? 0xFF555A64 : 0xFFFFFFFF);
                g.textCentered("CUE " + (d.cueOn < 0 ? "-" : d.cueOn + 1) + " NEXT " + (d.cueSel + 1), e.x(), e.x() + e.w(), e.y() + 15, top, 0.9, 0xFF9EE8B8);
            } else if (e.kind().equals("onair")) {
                boolean live = d.pgm >= 0 || mixing;
                g.box(e.x(), e.y(), e.w(), e.h(), top, 0.5, live ? 0xC81E1E : 0x341010);
                g.textCentered("ON AIR", e.x(), e.x() + e.w(), e.y() + 6, top + 0.5, 1.5, live ? 0xFFFFFFFF : 0xFF7A3A3A);
            } else {
                g.text("PGM " + (d.pgm < 0 ? "BLK" : "CAM " + (d.pgm + 1) + (d.isCrane(d.pgm) ? " (ARM: MANUAL)" : "")) + "  PVW " + (d.pvw < 0 ? "-" : "CAM " + (d.pvw + 1)), e.x() + 6, e.y() + 5, top, 1.0, 0xFFFFC080);
                g.text("MIX " + d.mixLen / 20F + "s  TBAR " + Math.round(d.tbar * 100) + "%  SCR " + new String[] {"PGM", "PVW", "ALL"}[Math.max(0, Math.min(2, d.screenSrc))],
                        e.x() + 6, e.y() + 17, top, 1.0, 0xFF9EE8B8);
            }
        }
        monitor(g, d, mixing);
    }

    /** The monitor: housing, glass, the panes for the two live pictures, and the tally tiles of the sixteen cameras. */
    private static void monitor(PanelDraw g, DeskBlockEntity d, boolean mixing) {
        g.box(0, 24, 640, 24, 10, 3, 0x1A1B20);
        g.box(0, 4, 640, 20, 12, 44, 0x15161A);
        g.box(280, 4, 80, 20, 56, 1.5, d.pgm >= 0 || mixing ? 0xC81E1E : 0x341010);
        g.faceRect(8, 632, 13.0, 55.0, PLANE, 0x04060C);
        g.faceRect(PVW[0], PVW[0] + PVW[2], fy(PVW[1] + PVW[3]), fy(PVW[1]), PLANE + 0.1, 0x0B0E18);
        g.faceRect(PGM[0], PGM[0] + PGM[2], fy(PGM[1] + PGM[3]), fy(PGM[1]), PLANE + 0.1, 0x0B0E18);
        frame(g, PVW, d.pvw >= 0 ? 0x2EE86A : 0x30333B);
        frame(g, PGM, d.pgm >= 0 || mixing ? 0xFF8A1F : 0x30333B);
        g.faceText("PREVIEW" + (d.pvw >= 0 ? "  CAM " + (d.pvw + 1) : ""), PVW[0] + 2, fy(PVW[1] + PVW[3] + 4), PLANE + 0.2, 1.3, 0xFF2EE86A);
        g.faceText("PROGRAM" + (d.pgm >= 0 ? "  CAM " + (d.pgm + 1) : ""), PGM[0] + 2, fy(PGM[1] + PGM[3] + 4), PLANE + 0.2, 1.3, 0xFFFF8A1F);
        if (BoostNotice.shown()) {
            g.faceText("BEAMS NEED THEATRICAL BOOST", PGM[0] + 130, fy(PGM[1] + PGM[3] + 4), PLANE + 0.2, 1.0, 0xFFFFC080);
        }
        // the cue list under the camera tiles: two rows of four, what is on air in orange, what is next in green
        for (int i = 0; i < DeskBlockEntity.CUES; i++) {
            double x = 16 + (i % 4) * 152, y = 266 + (i / 4) * 33;
            g.faceRect(x, x + 148, fy(y + 31), fy(y), PLANE + 0.1, d.cueOn == i ? 0x4A2A0C : d.cueSel == i ? 0x0E3A22 : 0x0B0E18);
            if (d.cueOn == i || d.cueSel == i) {
                frame(g, new double[] {x, y, 148, 31}, d.cueOn == i ? 0xFF8A1F : 0x2EE86A);
            }
            boolean empty = d.cues[i][0].isEmpty() && d.cues[i][2].isEmpty() && d.cues[i][3].isEmpty();
            String name = (i + 1) + " " + (empty ? "(empty)" : d.cues[i][0].isEmpty() ? d.cues[i][2] : d.cues[i][0]);
            g.faceText(name.length() > 22 ? name.substring(0, 22) : name, x + 5, fy(y + 4), PLANE + 0.2, 1.0, empty ? 0xFF666A75 : 0xFFFFFFFF);
            if (!empty) {
                String line = d.cues[i][1].isEmpty() ? d.cues[i][3] : d.cues[i][1];
                g.faceText(line.length() > 28 ? line.substring(0, 28) : line, x + 5, fy(y + 18), PLANE + 0.2, 0.8, 0xFFB0B6C4);
            }
        }
        for (int k = 0; k < DeskBlockEntity.KEYS; k++) {
            int i = d.page * DeskBlockEntity.KEYS + k;
            double x = GX + (k % 8) * (CW + GAP), y = GY + (k / 8) * (CH + GAP);
            boolean ok = d.status[i] == DeskBlockEntity.OK;
            Tally t = d.tallyOf(i);
            g.faceRect(x, x + CW, fy(y + CH), fy(y), PLANE + 0.1, ok ? 0x1A2A5E : 0x0B0E18);
            if (t != Tally.OFF) {
                frame(g, new double[] {x, y, CW, CH}, t == Tally.PGM ? 0xFF8A1F : 0x2EE86A);
            }
            g.faceText("CAM " + (i + 1), x + 4, fy(y + 4), PLANE + 0.2, 1.1, ok ? 0xFFFFFFFF : 0xFF666A75);
        }
    }

    private static void frame(PanelDraw g, double[] r, int rgb) {
        double x = r[0], y = r[1], w = r[2], h = r[3], t = 2.2;
        g.faceRect(x, x + w, fy(y + t), fy(y), PLANE + 0.3, rgb);
        g.faceRect(x, x + w, fy(y + h), fy(y + h - t), PLANE + 0.3, rgb);
        g.faceRect(x, x + t, fy(y + h), fy(y), PLANE + 0.3, rgb);
        g.faceRect(x + w - t, x + w, fy(y + h), fy(y), PLANE + 0.3, rgb);
    }

    private static void picture(PoseStack ps, MultiBufferSource buffers, Feeds.Feed f, double[] r, int mainCol) {
        if (!f.valid) {
            return;
        }
        Matrix4f m = ps.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(f.tex));
        float z = (float) ((PLANE + 0.15) / 128);
        float x1 = (float) (r[0] / 128 - mainCol), x2 = (float) ((r[0] + r[2]) / 128 - mainCol);
        float y1 = (float) (fy(r[1]) / 16), y2 = (float) (fy(r[1] + r[3]) / 16);
        int l = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x1, y1, z).color(255, 255, 255, 255).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, x1, y2, z).color(255, 255, 255, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y2, z).color(255, 255, 255, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y1, z).color(255, 255, 255, 255).uv(1, 1).uv2(l).endVertex();
    }
}
