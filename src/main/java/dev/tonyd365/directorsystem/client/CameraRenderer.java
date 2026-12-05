package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.CameraBlock;
import dev.tonyd365.directorsystem.CameraBlockEntity;
import dev.tonyd365.directorsystem.CameraKind;
import dev.tonyd365.directorsystem.CraneGeom;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorSystem;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws what moves on a camera: the head (it turns with pan and tilt) and, on a slider, the carriage on a longer rail,
 * on a jib, the boom and counterweight. The base is a plain block model. The head is a baked model (one per tally colour).
 */
public class CameraRenderer implements BlockEntityRenderer<CameraBlockEntity> {
    private static final ResourceLocation[] HEADS = {DirectorSystem.id("block/camera_head_off"), DirectorSystem.id("block/camera_head_pvw"), DirectorSystem.id("block/camera_head_pgm")};
    private static final ResourceLocation STEEL = DirectorSystem.id("textures/block/steel.png"), BODY = DirectorSystem.id("textures/block/camera.png");

    public CameraRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    static ResourceLocation head(int tally) {
        return HEADS[tally];
    }

    static void registerModels() {
        ModelLoadingPlugin.register(ctx -> ctx.addModels(HEADS));
    }

    @Override
    public boolean shouldRenderOffScreen(CameraBlockEntity be) {
        return true;
    }

    @Override
    public void render(CameraBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        var state = be.getBlockState();
        if (!(state.getBlock() instanceof CameraBlock cb) || mc.level == null) {
            return;
        }
        if (cb.kind == CameraKind.CRANE) {
            renderCrane(be, partial, ps, buffers, light);
            return;
        }
        float pan = 0, tilt = 0, track = 0.5F;
        if (be.desk != null && mc.level.getBlockEntity(be.desk) instanceof DeskBlockEntity d) {
            float[] head = CamControlClient.rig(d, be.slot, partial);
            pan = head[0];
            tilt = head[1];
            track = head[3];
        }
        CameraRig rig = CameraRig.of(cb.kind, be.getBlockPos(), state.getValue(CameraBlock.FACING), pan, tilt, track);
        double ox = be.getBlockPos().getX(), oy = be.getBlockPos().getY(), oz = be.getBlockPos().getZ();
        // slider: the longer rail
        if (cb.kind == CameraKind.SLIDER) {
            ps.pushPose();
            ps.translate(0.5, 0, 0.5);
            ps.mulPose(Axis.YP.rotationDegrees(-state.getValue(CameraBlock.FACING).get2DDataValue() * 90F + 180F));
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(STEEL));
            box(ps, vc, -1.7, 2.0 / 16, -0.19, 1.7, 4.0 / 16, 0.19, light);
            box(ps, vc, -1.7, 0, -0.3, -1.55, 2.0 / 16, 0.3, light);
            box(ps, vc, 1.55, 0, -0.3, 1.7, 2.0 / 16, 0.3, light);
            double off = (track - 0.5) * CameraRig.SLIDE;
            box(ps, vc, off - 0.35, 4.0 / 16, -0.17, off + 0.35, 6.0 / 16, 0.17, light);
            ps.popPose();
        }
        // jib: boom and counterweight
        if (cb.kind == CameraKind.JIB && rig.boomPivot != null) {
            ps.pushPose();
            ps.translate(rig.boomPivot.x - ox, rig.boomPivot.y - oy, rig.boomPivot.z - oz);
            ps.mulPose(Axis.YP.rotationDegrees(180 - rig.boomYaw));
            ps.mulPose(Axis.XP.rotationDegrees(rig.boomUp));
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(STEEL));
            box(ps, vc, -0.06, -0.06, -CameraRig.BOOM, 0.06, 0.06, 0.8, light);
            VertexConsumer vb = buffers.getBuffer(RenderType.entityCutout(BODY));
            box(ps, vb, -0.16, -0.22, 0.45, 0.16, 0.1, 0.8, light);
            box(ps, vb, -0.1, -0.12, -CameraRig.BOOM - 0.05, 0.1, 0.0, -CameraRig.BOOM + 0.1, light);
            ps.popPose();
        }
        // the head
        ps.pushPose();
        ps.translate(rig.pivot.x - ox, rig.pivot.y - oy, rig.pivot.z - oz);
        ps.mulPose(Axis.YP.rotationDegrees(180 - rig.yaw));
        ps.mulPose(Axis.XP.rotationDegrees(-rig.pitch));
        if (cb.kind.builtInMic) {
            drawMic(ps, buffers, light);
        }
        ps.translate(-0.5, -12.0 / 16, -0.5);
        BakedModel model = ((FabricBakedModelManager) mc.getModelManager()).getModel(HEADS[state.getValue(CameraBlock.TALLY).ordinal()]);
        if (model != null) {
            mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), buffers.getBuffer(RenderType.cutout()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        }
        ps.popPose();
    }


    private static final ResourceLocation WHITE = DirectorSystem.id("textures/misc/white.png");

    /**
     * The crane: the tripod's upper legs and the mast (turning with the arm's yaw), side spreaders and stays, the truss arm
     * (also pitching), counterweights, control box, the operator's monitor and grip bar at the rear, and the remote head hanging
     * under the tip, which keeps its own level.
     */
    private void renderCrane(CameraBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        var mc = Minecraft.getInstance();
        var pos = be.getBlockPos();
        if (Feeds.drawingFrom != null && Feeds.drawingFrom.equals(pos)) {
            return;   // a camera never draws itself into its own picture
        }
        be.ensureArm();
        float yaw = be.armYaw(partial), up = be.armPitch(partial);
        float pan = 0, tilt = 0;
        DeskBlockEntity desk = null;
        if (be.desk != null && mc.level.getBlockEntity(be.desk) instanceof DeskBlockEntity d) {
            desk = d;
            pan = d.pan[be.slot];
            tilt = d.tilt[be.slot];
        }
        CameraRig rig = CameraRig.crane(pos, yaw, up, pan, tilt);
        double ox = pos.getX(), oy = pos.getY(), oz = pos.getZ();
        Vec3 f = dev.tonyd365.directorsystem.CraneGeom.fulcrum(pos);
        VertexConsumer steel = buffers.getBuffer(RenderType.entityCutout(STEEL));
        VertexConsumer dark = buffers.getBuffer(RenderType.entityCutout(BODY));
        // the upper tripod: three legs from the top of the base model up to the fulcrum
        ps.pushPose();
        ps.translate(f.x - ox, f.y - oy, f.z - oz);
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(90 + 120 * i);
            bar(ps, dark, Math.cos(a) * 0.27, -1.0, Math.sin(a) * 0.27, Math.cos(a) * 0.05, -0.1, Math.sin(a) * 0.05, 0.018, light);
        }
        // everything above turns with the arm's yaw
        ps.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        bar(ps, dark, 0, -0.12, 0, 0, 0.5, 0, 0.03, light);
        bar(ps, steel, -0.4, 0.2, 0, 0.4, 0.2, 0, 0.012, light);   // side spreaders
        double cu = Math.cos(Math.toRadians(up)), su = Math.sin(Math.toRadians(up));
        // stays over the mast to the arm: in front (about 3.2 blocks) and behind (0.9)
        bar(ps, steel, 0, 0.5, 0, 0, 3.2 * su + 0.06, -3.2 * cu, 0.008, light);
        bar(ps, steel, 0, 0.5, 0, 0, -0.9 * su + 0.06, 0.9 * cu, 0.008, light);
        bar(ps, steel, -0.4, 0.2, 0, 0, 3.2 * su, -3.2 * cu, 0.006, light);
        bar(ps, steel, 0.4, 0.2, 0, 0, 3.2 * su, -3.2 * cu, 0.006, light);
        // the head hangs from the tip and stays level (drawn in this yaw frame, which has no pitch)
        double tipY = CraneGeom.FRONT * su, tipZ = -CraneGeom.FRONT * cu;
        bar(ps, dark, 0, tipY, tipZ, 0, tipY - CraneGeom.HANG, tipZ, 0.02, light);
        // the arm itself, also pitching
        ps.mulPose(Axis.XP.rotationDegrees(up));
        double zf = -CraneGeom.FRONT, zr = CraneGeom.REAR;
        bar(ps, steel, 0, 0.1, zf, 0, 0.1, zr, 0.022, light);        // top chord
        bar(ps, steel, -0.09, -0.07, zf, -0.09, -0.07, zr, 0.018, light);   // bottom chords
        bar(ps, steel, 0.09, -0.07, zf, 0.09, -0.07, zr, 0.018, light);
        for (double z = zf + 0.3; z < zr; z += 0.5) {                // cross struts
            bar(ps, steel, 0, 0.1, z, -0.09, -0.07, z + 0.25, 0.008, light);
            bar(ps, steel, 0, 0.1, z, 0.09, -0.07, z + 0.25, 0.008, light);
        }
        bar(ps, dark, 0.1, -0.1, zf + 0.2, 0.1, -0.1, zr - 0.2, 0.006, light);   // the cable along the arm
        // counterweights, control box
        for (int i = 0; i < 4; i++) {
            box(ps, steel, -0.17, -0.17, zr - 0.30 + i * 0.07, 0.17, 0.17, zr - 0.25 + i * 0.07, light);
        }
        box(ps, dark, -0.1, -0.3, 0.5, 0.1, -0.12, 0.75, light);
        // the operator's grip bar and the monitor on its bracket
        bar(ps, dark, -0.3, -0.1, zr - 0.05, -0.3, -0.22, zr - 0.05, 0.015, light);
        bar(ps, dark, 0.3, -0.1, zr - 0.05, 0.3, -0.22, zr - 0.05, 0.015, light);
        bar(ps, dark, -0.3, -0.22, zr - 0.05, 0.3, -0.22, zr - 0.05, 0.02, light);
        bar(ps, dark, 0, 0.1, zr - 0.25, 0, 0.36, zr - 0.25, 0.015, light);
        box(ps, dark, -0.22, 0.34, zr - 0.29, 0.22, 0.6, zr - 0.25, light);
        monitor(be, desk, ps, buffers, zr - 0.24, yaw, up, light);
        ps.popPose();
        // the remote head, level
        ps.pushPose();
        ps.translate(rig.pivot.x - ox, rig.pivot.y - oy, rig.pivot.z - oz);
        ps.mulPose(Axis.YP.rotationDegrees(180 - rig.yaw));
        ps.mulPose(Axis.XP.rotationDegrees(-rig.pitch));
        ps.scale(CameraRig.CRANE_HEAD, CameraRig.CRANE_HEAD, CameraRig.CRANE_HEAD);
        ps.translate(-0.5, -12.0 / 16, -0.5);
        BakedModel model = ((FabricBakedModelManager) mc.getModelManager()).getModel(HEADS[be.getBlockState().getValue(CameraBlock.TALLY).ordinal()]);
        if (model != null) {
            mc.getBlockRenderer().getModelRenderer().renderModel(ps.last(), buffers.getBuffer(RenderType.cutout()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        }
        ps.popPose();
    }

    /** The picture on the operator's monitor (this camera's, under the feed budget like any screen) with a tally frame; the frame of the arm's frame, facing the rear. */
    private static void monitor(CameraBlockEntity be, DeskBlockEntity desk, PoseStack ps, MultiBufferSource buffers, double z, float yaw, float up, int light) {
        int col = 0x30333B;
        if (desk != null) {
            var t = desk.tallyOf(be.slot);
            col = t == dev.tonyd365.directorsystem.Tally.PGM ? 0xFF8A1F : t == dev.tonyd365.directorsystem.Tally.PVW ? 0x2EE86A : 0x30333B;
        }
        Matrix4f m = ps.last().pose();
        VertexConsumer wc = buffers.getBuffer(RenderType.text(WHITE));
        // the tally colour as a frame (the whole face, with the picture on top of it)
        quad(wc, m, -0.21F, 0.345F, 0.21F, 0.595F, (float) z, col >> 16 & 255, col >> 8 & 255, col & 255);
        float zf = (float) z + 0.004F;
        if (desk != null && desk.status[be.slot] == DeskBlockEntity.OK) {
            var mc = Minecraft.getInstance();
            var a = dev.tonyd365.directorsystem.CraneGeom.dir(yaw, up);
            var f = dev.tonyd365.directorsystem.CraneGeom.fulcrum(be.getBlockPos()).add(a.scale(-z)).add(dev.tonyd365.directorsystem.CraneGeom.up(yaw, up).scale(0.47));
            double seen = Feeds.seen(f, 0.3, new Vec3(-a.x, 0, -a.z));
            if (seen >= 0) {
                Feeds.Feed feed = Feeds.camera(be.desk, be.slot, seen);
                if (feed.valid) {
                    VertexConsumer vc = buffers.getBuffer(RenderType.text(feed.tex));
                    int l = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
                    // seen from the rear (+z), +x is on the left
                    vc.vertex(m, -0.19F, 0.36F, zf).color(255, 255, 255, 255).uv(1, 0).uv2(l).endVertex();
                    vc.vertex(m, 0.19F, 0.36F, zf).color(255, 255, 255, 255).uv(0, 0).uv2(l).endVertex();
                    vc.vertex(m, 0.19F, 0.58F, zf).color(255, 255, 255, 255).uv(0, 1).uv2(l).endVertex();
                    vc.vertex(m, -0.19F, 0.58F, zf).color(255, 255, 255, 255).uv(1, 1).uv2(l).endVertex();
                }
            }
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x1, float y1, float x2, float y2, float z, int r, int g, int b) {
        int l = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
        vc.vertex(m, x1, y1, z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y1, z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x2, y2, z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
        vc.vertex(m, x1, y2, z).color(r, g, b, 255).uv(0, 0).uv2(l).endVertex();
    }

    /** A thin square bar from one point to another, in the current frame. */
    private static void bar(PoseStack ps, VertexConsumer vc, double x1, double y1, double z1, double x2, double y2, double z2, double thick, int light) {
        double dx = x2 - x1, dy = y2 - y1, dz = z2 - z1, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) {
            return;
        }
        ps.pushPose();
        ps.translate((x1 + x2) / 2, (y1 + y2) / 2, (z1 + z2) / 2);
        ps.mulPose(new org.joml.Quaternionf().rotationTo(0, 0, 1, (float) (dx / len), (float) (dy / len), (float) (dz / len)));
        box(ps, vc, -thick, -thick, -len / 2, thick, thick, len / 2, light);
        ps.popPose();
    }

    /** An axis-aligned box in the current frame, textured with the whole of the bound texture on every face. */
    /** The shotgun microphone on top of a camera that has one, in the head's frame (units are blocks, the origin is the head's pivot). */
    static void drawMic(PoseStack ps, MultiBufferSource buffers, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(STEEL));
        box(ps, vc, -0.03, 0.34, -0.46, 0.03, 0.40, 0.10, light);
        box(ps, buffers.getBuffer(RenderType.entityCutout(BODY)), -0.05, 0.325, -0.56, 0.05, 0.415, -0.40, light);
    }

    private static void box(PoseStack ps, VertexConsumer vc, double x1, double y1, double z1, double x2, double y2, double z2, int light) {
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        float a = (float) x1, b = (float) y1, c = (float) z1, d = (float) x2, e = (float) y2, f = (float) z2;
        face(vc, m, n, light, 0, 1, 0, a, e, c, a, e, f, d, e, f, d, e, c);
        face(vc, m, n, light, 0, -1, 0, a, b, f, a, b, c, d, b, c, d, b, f);
        face(vc, m, n, light, 0, 0, 1, a, b, f, d, b, f, d, e, f, a, e, f);
        face(vc, m, n, light, 0, 0, -1, d, b, c, a, b, c, a, e, c, d, e, c);
        face(vc, m, n, light, -1, 0, 0, a, b, c, a, b, f, a, e, f, a, e, c);
        face(vc, m, n, light, 1, 0, 0, d, b, f, d, b, c, d, e, c, d, e, f);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(255, 255, 255, 255).uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }
}
