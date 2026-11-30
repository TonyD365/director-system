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
        float top = 10F / 16F + 0.002F;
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
        handle(vc, m, "tbar", d.tbar, top);
        handle(vc, m, "ptz.zoom", d.zoom[d.ctrlSel], top);
        Panel.Control st = Panel.byId("ptz.stick");
        double cx = st.x() + st.w() / 2 + d.pan[d.ctrlSel] / 90 * 30, cy = st.y() + st.h() / 2 - d.tilt[d.ctrlSel] / 45 * 30;
        flat(vc, m, cx - 4, cy - 4, 8, 8, top + 0.001F, OR);
        if (DeskHud.hoverMain != null && DeskHud.hoverMain.equals(d.getBlockPos()) && DeskHud.hover != null) {
            Panel.Control c = DeskHud.hover;
            flat(vc, m, c.x() - 1, c.y() - 1, c.w() + 2, 1, top + 0.002F, WHITE);
            flat(vc, m, c.x() - 1, c.y() + c.h(), c.w() + 2, 1, top + 0.002F, WHITE);
            flat(vc, m, c.x() - 1, c.y(), 1, c.h(), top + 0.002F, WHITE);
            flat(vc, m, c.x() + c.w(), c.y(), 1, c.h(), top + 0.002F, WHITE);
        }
        // monitor: pictures first, then tally frames and thumbnails
        int s = d.ctrlSel;
        text(ps, buffers, "CAM " + (s + 1), 218, 131, top + 0.003F);
        text(ps, buffers, "P " + Math.round(d.pan[s]), 304, 160, top + 0.003F);
        text(ps, buffers, "T " + Math.round(d.tilt[s]), 304, 172, top + 0.003F);
        text(ps, buffers, "Z " + Math.round(d.zoom[s] * 100) + "%", 304, 184, top + 0.003F);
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

    private static void handle(MultiBufferSource vc, Matrix4f m, String id, float value, float y) {
        Panel.Control k = Panel.byId(id);
        flat(vc, m, k.x() - 2, k.y() + (1 - value) * (k.h() - 6), k.w() + 4, 6, y + 0.001F, new int[] {220, 222, 230});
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
