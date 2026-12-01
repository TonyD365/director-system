package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Boxes and text in a console's frame, like StageDesk's panels: no printed picture anywhere, every key, plate and
 * letter is geometry. u and v are panel pixels (128 per block; u to the operator's right, v towards the operator,
 * the origin at the back-left of the console), y is in block pixels (1/16 block) above the ground.
 */
final class PanelDraw {
    static final ResourceLocation WHITE = DirectorSystem.id("textures/misc/white.png");
    static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;
    private final PoseStack pose;
    private final MultiBufferSource buffers;
    private final int mainCol, light;

    PanelDraw(PoseStack pose, MultiBufferSource buffers, int mainCol, int light) {
        this.pose = pose;
        this.buffers = buffers;
        this.mainCol = mainCol;
        this.light = light;
    }

    private float x(double u) {
        return (float) (u / 128 - mainCol);
    }

    private float z(double v) {
        return (float) (v / 128);
    }

    /** A box: u, v, width, depth in panel pixels; y0 and height in block pixels. Faces are shaded by direction. */
    void box(double u, double v, double w, double d, double y0, double h, int rgb) {
        float x0 = x(u), x1 = x(u + w), z0 = z(v), z1 = z(v + d), ya = (float) (y0 / 16), yb = (float) ((y0 + h) / 16);
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        quad(vc, m, n, r, g, b, 0, 1, 0, x0, yb, z0, x0, yb, z1, x1, yb, z1, x1, yb, z0);
        quad(vc, m, n, r * 8 / 10, g * 8 / 10, b * 8 / 10, 0, 0, -1, x1, yb, z0, x1, ya, z0, x0, ya, z0, x0, yb, z0);
        quad(vc, m, n, r * 9 / 10, g * 9 / 10, b * 9 / 10, 0, 0, 1, x0, yb, z1, x0, ya, z1, x1, ya, z1, x1, yb, z1);
        quad(vc, m, n, r * 7 / 10, g * 7 / 10, b * 7 / 10, 1, 0, 0, x1, yb, z1, x1, ya, z1, x1, ya, z0, x1, yb, z0);
        quad(vc, m, n, r * 7 / 10, g * 7 / 10, b * 7 / 10, -1, 0, 0, x0, yb, z0, x0, ya, z0, x0, ya, z1, x0, yb, z1);
    }

    /** A slanted post for the joystick: square of side s0 at (u0, v0, y0) up to a square of side s1 at (u1, v1, y1). */
    void post(double u0, double v0, double y0, double s0, double u1, double v1, double y1, double s1, int rgb) {
        float ya = (float) (y0 / 16), yb = (float) (y1 / 16);
        float[] a = {x(u0 - s0 / 2), x(u0 + s0 / 2), z(v0 - s0 / 2), z(v0 + s0 / 2)};
        float[] c = {x(u1 - s1 / 2), x(u1 + s1 / 2), z(v1 - s1 / 2), z(v1 + s1 / 2)};
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        quad(vc, m, n, r, g, b, 0, 0, 1, a[0], ya, a[3], a[1], ya, a[3], c[1], yb, c[3], c[0], yb, c[3]);
        quad(vc, m, n, r * 7 / 10, g * 7 / 10, b * 7 / 10, -1, 0, 0, a[0], ya, a[2], a[0], ya, a[3], c[0], yb, c[3], c[0], yb, c[2]);
        quad(vc, m, n, r * 8 / 10, g * 8 / 10, b * 8 / 10, 1, 0, 0, a[1], ya, a[2], a[1], ya, a[3], c[1], yb, c[3], c[1], yb, c[2]);
        quad(vc, m, n, r * 8 / 10, g * 8 / 10, b * 8 / 10, 0, 0, -1, a[0], ya, a[2], a[1], ya, a[2], c[1], yb, c[2], c[0], yb, c[2]);
    }

    /** One flat face looking at the operator, on the front plane of the monitor (v0) with fu across and fy up from y0 (block pixels). */
    void faceRect(double fu0, double fu1, double fy0, double fy1, double plane, int rgb) {
        float x0 = x(fu0), x1 = x(fu1), ya = (float) (fy0 / 16), yb = (float) (fy1 / 16), zz = z(plane);
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        quad(vc, pose.last().pose(), pose.last().normal(), r, g, b, 0, 0, 1, x0, yb, zz, x0, ya, zz, x1, ya, zz, x1, yb, zz);
    }

    private void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int r, int g, int b, float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 255).uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    static double width(String s, double scale) {
        return Minecraft.getInstance().font.width(s) * scale;
    }

    /** Text lying on the deck reading towards the operator; (u, v) is its top-left corner, scale is panel pixels per font pixel. */
    void text(String s, double u, double v, double y, double scale, int argb) {
        pose.pushPose();
        pose.translate(x(u), y / 16 + 0.002, z(v));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        float k = (float) (scale / 128);
        pose.scale(k, -k, k);
        Minecraft.getInstance().font.drawInBatch(s, 0, 0, argb, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, FULL_BRIGHT);
        pose.popPose();
    }

    void textCentered(String s, double u0, double u1, double v, double y, double scale, int argb) {
        text(s, (u0 + u1) / 2 - width(s, scale) / 2, v, y, scale, argb);
    }

    /** Text standing on the monitor's front plane; (fu, fy) is the top-left corner (fy in block pixels, going down). */
    void faceText(String s, double fu, double fy, double plane, double scale, int argb) {
        pose.pushPose();
        pose.translate(x(fu), fy / 16, z(plane) + 0.001);
        float k = (float) (scale / 128);
        pose.scale(k, -k, k);
        Minecraft.getInstance().font.drawInBatch(s, 0, 0, argb, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, FULL_BRIGHT);
        pose.popPose();
    }
}
