package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.DeskBlock;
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
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * The live parts of the desk. The panel and the monitor frame are baked into the block models (one texture, no
 * drawing at all); here only what changes is drawn on top: lit buttons, fader handles, the joystick dot, the
 * hover outline, and the monitor's pictures and tally frames.
 */
public class DeskRenderer implements BlockEntityRenderer<DeskBlockEntity> {
    private static final int[] OR = {255, 138, 31}, GR = {46, 232, 106}, RED = {208, 64, 64}, WHITE = {255, 255, 255};
    private static final int NEAR = 24;
    private final net.minecraft.client.gui.Font font;

    public DeskRenderer(BlockEntityRendererProvider.Context ctx) {
        font = ctx.getFont();
    }

    @Override
    public boolean shouldRenderOffScreen(DeskBlockEntity be) {
        return true;
    }

    @Override
    public void render(DeskBlockEntity d, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceToSqr(d.getBlockPos().getX() + 0.5, d.getBlockPos().getY(), d.getBlockPos().getZ() + 0.5) > NEAR * NEAR) {
            return;
        }
        ps.pushPose();
        // the block models face south by default; the blockstate "y" turns them clockwise, which is -Y here
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-d.getBlockState().getValue(DeskBlock.FACING).get2DDataValue() * 90F));
        ps.translate(-0.5, 0, -0.5);
        MultiBufferSource vc = buffers;
        Matrix4f m = ps.last().pose();
        float top = (10F + 1.5F) / 16F + 0.002F;   // on top of the key caps
        float panelTop = 10F / 16F + 0.002F;
        boolean mixing = d.blend() > 0;
        for (int i = 0; i <= 16; i++) {
            int slot = i == 16 ? -1 : i;
            if (d.pgm == slot || (mixing && d.pvw == slot && slot >= 0)) {
                lit(vc, m, "pgm." + i, top, OR);
            }
            if (d.pvw == slot) {
                lit(vc, m, "pvw." + i, top, GR);
            }
        }
        if (d.mix > 0) {
            lit(vc, m, "auto", top, OR);
        }
        if (d.pgm == -1) {
            lit(vc, m, "ftb", top, RED);
        }
        for (int i = 0; i < 4; i++) {
            int c = Gfx.PALETTE[d.gfxColor[i]];
            int[] col = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
            lit(vc, m, "gfx.color." + i, top, col);
            if (d.gfxOn[i]) {
                lit(vc, m, "gfx.toggle." + i, top, col);
            }
        }
        handle(vc, m, "tbar", d.tbar, 14, 4);
        handle(vc, m, "ptz.zoom", d.zoom[d.ctrlSel], 12, 4);
        Panel.Control st = Panel.byId("ptz.stick");
        double cx = st.x() + st.w() / 2, cy = st.y() + st.h() / 2;
        double kx = cx + d.pan[d.ctrlSel] / 90 * 22, ky = cy - d.tilt[d.ctrlSel] / 45 * 22;
        // shaft from the base to the knob, then the knob
        prism(vc, m, cx, cy, 11F / 16F, 7, kx, ky, 14F / 16F, 7, new int[] {70, 72, 80}, new int[] {40, 42, 48});
        cuboid(vc, m, kx - 7, ky - 7, 14F / 16F, 14, 14, 3F / 16F, new int[] {58, 60, 68}, new int[] {30, 31, 36});
        flat(vc, m, kx - 2.5, ky - 2.5, 5, 5, 17F / 16F + 0.002F, OR);
        if (DeskHud.hoverMain != null && DeskHud.hoverMain.equals(d.getBlockPos()) && DeskHud.hover != null) {
            Panel.Control c = DeskHud.hover;
            float hy = (c.kind().equals("button") || c.kind().equals("text") ? top : panelTop + 0.0005F) + 0.002F;
            flat(vc, m, c.x() - 1, c.y() - 1, c.w() + 2, 1, hy, WHITE);
            flat(vc, m, c.x() - 1, c.y() + c.h(), c.w() + 2, 1, hy, WHITE);
            flat(vc, m, c.x() - 1, c.y(), 1, c.h(), hy, WHITE);
            flat(vc, m, c.x() + c.w(), c.y(), 1, c.h(), hy, WHITE);
        }
        // monitor: pictures first, then tally frames and thumbnails
        int s = d.ctrlSel;
        text(ps, buffers, "CAM " + (s + 1), 218, 131, top + 0.003F);
        text(ps, buffers, "P " + Math.round(d.pan[s]), 304, 160, panelTop + 0.003F);
        text(ps, buffers, "T " + Math.round(d.tilt[s]), 304, 172, panelTop + 0.003F);
        text(ps, buffers, "Z " + Math.round(d.zoom[s] * 100) + "%", 304, 184, panelTop + 0.003F);
        if (d.pvw >= 0 && d.status[d.pvw] == DeskBlockEntity.OK) {
            picture(buffers, m, Feeds.camera(d.getBlockPos(), d.pvw), 8, 8, 228, 128);
        }
        picture(buffers, m, Feeds.program(d.getBlockPos()), 244, 8, 228, 128);
        for (int i = 0; i < 16; i++) {
            Tally t = d.tallyOf(i);
            boolean ok = d.status[i] == DeskBlockEntity.OK;
            rect(vc, m, 8 + 29 * i + 1, 145, 25, 18, 0.0015F, ok ? new int[] {26, 42, 94} : new int[] {11, 14, 24});
            if (t != Tally.OFF) {
                int[] c = t == Tally.PGM ? OR : GR;
                int x = 8 + 29 * i;
                rect(vc, m, x, 144, 27, 2, 0.003F, c);
                rect(vc, m, x, 162, 27, 2, 0.003F, c);
                rect(vc, m, x, 144, 2, 20, 0.003F, c);
                rect(vc, m, x + 25, 144, 2, 20, 0.003F, c);
            }
        }
        if (d.pvw >= 0) {
            frame(vc, m, 8, 8, 228, 128, GR);
        }
        if (d.pgm >= 0 || mixing) {
            frame(vc, m, 244, 8, 228, 128, OR);
        }
        ps.popPose();
    }

    private static void quad(MultiBufferSource src, Matrix4f m, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
                             float x4, float y4, float z4, int[] c) {
        VertexConsumer vc = src.getBuffer(RenderType.debugQuads());
        vc.vertex(m, x1, y1, z1).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x2, y2, z2).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x3, y3, z3).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x4, y4, z4).color(c[0], c[1], c[2], 255).endVertex();
    }

    /** A rectangle on the desk top, in panel pixels (u across, v towards the operator). */
    private static void flat(MultiBufferSource vc, Matrix4f m, double u, double v, double w, double h, float y, int[] c) {
        float x1 = (float) (u / Panel.PX - 1), x2 = (float) ((u + w) / Panel.PX - 1), z1 = (float) (v / Panel.PX), z2 = (float) ((v + h) / Panel.PX);
        quad(vc, m, x1, y, z1, x1, y, z2, x2, y, z2, x2, y, z1, c);
    }

    private static void lit(MultiBufferSource vc, Matrix4f m, String id, float y, int[] c) {
        Panel.Control k = Panel.byId(id);
        flat(vc, m, k.x(), k.y(), k.w(), k.h(), y, c);
    }

    /** A fader knob: a small box that slides along the control's track. */
    private static void handle(MultiBufferSource vc, Matrix4f m, String id, float value, double depth, double heightPx) {
        Panel.Control k = Panel.byId(id);
        double vc0 = k.y() + depth / 2 + (1 - value) * (k.h() - depth);
        cuboid(vc, m, k.x() - 4, vc0 - depth / 2, 10F / 16F + 0.5F / 16F, k.w() + 8, depth, (float) heightPx / 16F, new int[] {225, 228, 235}, new int[] {110, 112, 120});
        flat(vc, m, k.x() - 4, vc0 - 1, k.w() + 8, 2, (10F + 0.5F + (float) heightPx) / 16F + 0.002F, OR);
    }

    private static int[] shade(int[] c, float f) {
        return new int[] {(int) (c[0] * f), (int) (c[1] * f), (int) (c[2] * f)};
    }

    /** A box standing on the panel: u, v, width, depth in panel pixels; y0 and height in blocks. */
    private static void cuboid(MultiBufferSource vc, Matrix4f m, double u, double v, float y0, double w, double d, float h, int[] top, int[] side) {
        float x1 = (float) (u / Panel.PX - 1), x2 = (float) ((u + w) / Panel.PX - 1), z1 = (float) (v / Panel.PX), z2 = (float) ((v + d) / Panel.PX), y1 = y0 + h;
        quad(vc, m, x1, y1, z1, x1, y1, z2, x2, y1, z2, x2, y1, z1, top);
        quad(vc, m, x1, y0, z2, x2, y0, z2, x2, y1, z2, x1, y1, z2, shade(side, 1.0F));
        quad(vc, m, x1, y0, z1, x1, y1, z1, x2, y1, z1, x2, y0, z1, shade(side, 0.8F));
        quad(vc, m, x1, y0, z1, x1, y0, z2, x1, y1, z2, x1, y1, z1, shade(side, 0.7F));
        quad(vc, m, x2, y0, z1, x2, y1, z1, x2, y1, z2, x2, y0, z2, shade(side, 0.9F));
    }

    /** A slanted post (the joystick shaft): a square of side px at (u0, v0) on the panel up to a square at (u1, v1), height y1. */
    private static void prism(MultiBufferSource vc, Matrix4f m, double u0, double v0, float y0, double s0, double u1, double v1, float y1, double s1, int[] side, int[] top) {
        float[] a = {(float) ((u0 - s0 / 2) / Panel.PX - 1), (float) ((u0 + s0 / 2) / Panel.PX - 1), (float) ((v0 - s0 / 2) / Panel.PX), (float) ((v0 + s0 / 2) / Panel.PX)};
        float[] b = {(float) ((u1 - s1 / 2) / Panel.PX - 1), (float) ((u1 + s1 / 2) / Panel.PX - 1), (float) ((v1 - s1 / 2) / Panel.PX), (float) ((v1 + s1 / 2) / Panel.PX)};
        quad(vc, m, a[0], y0, a[3], a[1], y0, a[3], b[1], y1, b[3], b[0], y1, b[3], shade(side, 1.0F));
        quad(vc, m, a[0], y0, a[2], a[0], y0, a[3], b[0], y1, b[3], b[0], y1, b[2], shade(side, 0.7F));
        quad(vc, m, a[1], y0, a[2], a[1], y0, a[3], b[1], y1, b[3], b[1], y1, b[2], shade(side, 0.9F));
        quad(vc, m, a[0], y0, a[2], a[1], y0, a[2], b[1], y1, b[2], b[0], y1, b[2], shade(side, 0.8F));
    }

    private void text(PoseStack ps, MultiBufferSource buffers, String s, double u, double v, float y) {
        ps.pushPose();
        ps.translate(u / Panel.PX - 1, y, v / Panel.PX);
        ps.mulPose(Axis.XP.rotationDegrees(-90));
        float sc = 1F / Panel.PX;
        ps.scale(sc, -sc, sc);
        font.drawInBatch(s, 0, 0, 0xFFE6E8EE, false, ps.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    // ---- the monitor face: 480 x 180 texture pixels over 3 blocks x 18 block pixels, front at z = 3/16, top at y = 30/16 ----

    private static void rect(MultiBufferSource vc, Matrix4f m, double u, double v, double w, double h, float out, int[] c) {
        float z = 3F / 16F + out;
        float x1 = (float) (-1 + u / 160), x2 = (float) (-1 + (u + w) / 160), y1 = (float) ((30 - v / 10) / 16), y2 = (float) ((30 - (v + h) / 10) / 16);
        quad(vc, m, x1, y1, z, x1, y2, z, x2, y2, z, x2, y1, z, c);
    }

    private static void frame(MultiBufferSource vc, Matrix4f m, int u, int v, int w, int h, int[] c) {
        rect(vc, m, u, v, w, 3, 0.003F, c);
        rect(vc, m, u, v + h - 3, w, 3, 0.003F, c);
        rect(vc, m, u, v, 3, h, 0.003F, c);
        rect(vc, m, u + w - 3, v, 3, h, 0.003F, c);
    }

    private static void picture(MultiBufferSource buffers, Matrix4f m, Feeds.Feed f, double u, double v, double w, double h) {
        if (!f.valid) {
            return;
        }
        ResourceLocation tex = f.tex;
        VertexConsumer vc = buffers.getBuffer(RenderType.text(tex));
        float z = 3F / 16F + 0.002F;
        float x1 = (float) (-1 + u / 160), x2 = (float) (-1 + (u + w) / 160), y1 = (float) ((30 - v / 10) / 16), y2 = (float) ((30 - (v + h) / 10) / 16);
        int l = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x1, y1, z).color(255, 255, 255, 255).uv(0, 1).uv2(l).endVertex();
        vc.vertex(m, x1, y2, z).color(255, 255, 255, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y2, z).color(255, 255, 255, 255).uv(1, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y1, z).color(255, 255, 255, 255).uv(1, 1).uv2(l).endVertex();
    }
}
