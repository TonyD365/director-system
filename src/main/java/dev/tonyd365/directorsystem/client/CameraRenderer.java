package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.CameraBlock;
import dev.tonyd365.directorsystem.CameraBlockEntity;
import dev.tonyd365.directorsystem.CameraKind;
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
        float pan = 0, tilt = 0, track = 0.5F;
        if (be.desk != null && mc.level.getBlockEntity(be.desk) instanceof DeskBlockEntity d) {
            pan = d.pan[be.slot];
            tilt = d.tilt[be.slot];
            track = d.track[be.slot];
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
