package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.DeskBlock;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.Tally;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import org.joml.Matrix4f;

/**
 * Lights the desk in the world: the pressed PGM / PVW buttons on the panel and the tally frames on the multiview
 * monitor. The printed panel and monitor are the block's model; only the lit parts are drawn here.
 */
public class DeskRenderer implements BlockEntityRenderer<DeskBlockEntity> {
    private static final int[] OR = {255, 138, 31}, GR = {46, 232, 106};

    public DeskRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(DeskBlockEntity d, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        ps.pushPose();
        // the block model faces south by default; blockstate "y" turns it clockwise, which is -Y here
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-d.getBlockState().getValue(DeskBlock.FACING).get2DDataValue() * 90F));
        ps.translate(-0.5, 0, -0.5);
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        Matrix4f m = ps.last().pose();
        float top = 10F / 16F + 0.002F;
        boolean mixing = d.mix > 0;
        // panel buttons: texture pixel (128 px per block) -> block units
        for (int i = 0; i <= DeskBlockEntity.SLOTS; i++) {
            int u = 6 + 13 * i;
            int slot = i == DeskBlockEntity.SLOTS ? -1 : i;
            if (d.pgm == slot || (mixing && d.pvw == slot && slot >= 0)) {
                flat(vc, m, u, 24, 11, 14, top, OR);
            }
            if (d.pvw == slot) {
                flat(vc, m, u, 42, 11, 14, top, GR);
            }
        }
        if (mixing) {
            flat(vc, m, 44, 66, 34, 22, top, OR);
        }
        // monitor face (140 x 90 px over 14 x 9 block px, front at z = 3/16, top at y = 21/16)
        face(vc, m, 4, 4, 64, 36, 2, d.pvw >= 0 ? GR : null);
        face(vc, m, 72, 4, 64, 36, 2, d.pgm >= 0 || mixing ? OR : null);
        for (int i = 0; i < DeskBlockEntity.SLOTS; i++) {
            Tally t = d.tallyOf(i);
            boolean ok = d.status[i] == DeskBlockEntity.OK;
            int[] fill = ok ? new int[] {26, 42, 94} : new int[] {11, 14, 24};
            face(vc, m, 3 + 17 * i + 1, 49, 13, 10, 0, null, fill);
            face(vc, m, 3 + 17 * i, 48, 15, 12, 1, t == Tally.PGM ? OR : t == Tally.PVW ? GR : null);
        }
        ps.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
                             float x4, float y4, float z4, int[] c) {
        vc.vertex(m, x1, y1, z1).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x2, y2, z2).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x3, y3, z3).color(c[0], c[1], c[2], 255).endVertex();
        vc.vertex(m, x4, y4, z4).color(c[0], c[1], c[2], 255).endVertex();
    }

    /** A rectangle on the desk top, in panel texture pixels. */
    private static void flat(VertexConsumer vc, Matrix4f m, int u, int v, int w, int h, float y, int[] c) {
        float x1 = u / 128F, x2 = (u + w) / 128F, z1 = v / 128F, z2 = (v + h) / 128F;
        quad(vc, m, x1, y, z1, x1, y, z2, x2, y, z2, x2, y, z1, c);
    }

    private static void face(VertexConsumer vc, Matrix4f m, int u, int v, int w, int h, int border, int[] c) {
        if (c == null) {
            return;
        }
        // a frame of `border` px around the rectangle
        rect(vc, m, u, v, w, border, 0.003F, c);
        rect(vc, m, u, v + h - border, w, border, 0.003F, c);
        rect(vc, m, u, v, border, h, 0.003F, c);
        rect(vc, m, u + w - border, v, border, h, 0.003F, c);
    }

    private static void face(VertexConsumer vc, Matrix4f m, int u, int v, int w, int h, int border, int[] frame, int[] fill) {
        rect(vc, m, u, v, w, h, 0.0015F, fill);
    }

    /** A rectangle on the monitor, in screen texture pixels (140 x 90). */
    private static void rect(VertexConsumer vc, Matrix4f m, int u, int v, int w, int h, float out, int[] c) {
        float z = 3F / 16F + out;
        float x1 = (1 + u / 10F) / 16F, x2 = (1 + (u + w) / 10F) / 16F;
        float y1 = (21 - v / 10F) / 16F, y2 = (21 - (v + h) / 10F) / 16F;
        quad(vc, m, x1, y1, z, x1, y2, z, x2, y2, z, x2, y1, z, c);
    }
}
