package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.ScreenBlock;
import dev.tonyd365.directorsystem.ScreenBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draws the program picture of the linked desk on the front of an audience screen; touching screens facing the same way share one picture. */
public class ScreenRenderer implements BlockEntityRenderer<ScreenBlockEntity> {
    private static final int RANGE = 48, MAX = 12;

    public ScreenRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    private static int pageOf(ScreenBlockEntity be) {
        return be.getLevel().getBlockEntity(be.desk) instanceof DeskBlockEntity d ? d.mvPage : 0;
    }

    @Override
    public boolean shouldRenderOffScreen(ScreenBlockEntity be) {
        return false;
    }

    private static int run(Level level, BlockPos pos, Direction facing, Direction step) {
        int n = 0;
        BlockPos p = pos.relative(step);
        while (n < MAX && level.getBlockState(p).getBlock() instanceof ScreenBlock && level.getBlockState(p).getValue(ScreenBlock.FACING) == facing) {
            n++;
            p = p.relative(step);
        }
        return n;
    }

    @Override
    public void render(ScreenBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (be.desk == null || mc.player == null || be.getBlockPos().distSqr(mc.player.blockPosition()) > RANGE * RANGE) {
            return;
        }
        Level level = be.getLevel();
        Direction f = be.getBlockState().getValue(ScreenBlock.FACING);
        Direction right = f.getCounterClockWise();
        int left = run(level, be.getBlockPos(), f, right.getOpposite()), rt = run(level, be.getBlockPos(), f, right);
        int up = run(level, be.getBlockPos(), f, Direction.UP), down = run(level, be.getBlockPos(), f, Direction.DOWN);
        int nx = left + rt + 1, ny = up + down + 1;
        // a picture is only asked for while this screen is in view, faces the player and is near
        Vec3 centre = Vec3.atCenterOf(be.getBlockPos());
        double seen = Feeds.seen(centre, 0.9 * Math.max(nx, ny), Vec3.atLowerCornerOf(f.getNormal()));
        if (seen < 0) {
            return;
        }
        Feeds.Feed feed;
        if (be.getBlockState().getBlock() instanceof ScreenBlock sb && sb.multiview) {
            feed = Feeds.multiview(be.desk, pageOf(be), seen);
        } else if (be.getLevel().getBlockEntity(be.desk) instanceof DeskBlockEntity d && d.screenSrc == 1 && d.pvw >= 0) {
            feed = Feeds.camera(be.desk, d.pvw, seen);
        } else if (be.getLevel().getBlockEntity(be.desk) instanceof DeskBlockEntity d2 && d2.screenSrc == 2) {
            feed = Feeds.multiview(be.desk, pageOf(be), seen);
        } else {
            feed = Feeds.program(be.desk, seen);
        }
        if (!feed.valid) {
            return;
        }
        ps.pushPose();
        ps.translate(0.5, 0, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-f.get2DDataValue() * 90F));
        ps.translate(-0.5, 0, -0.5);
        Matrix4f m = ps.last().pose();
        float u0 = (float) left / nx, u1 = (float) (left + 1) / nx, vTop = 1F - (float) up / ny, vBot = 1F - (float) (up + 1) / ny;
        float z = 3F / 16F + 0.002F;
        VertexConsumer vc = buffers.getBuffer(RenderType.text(feed.tex));
        int l = LightTexture.FULL_BRIGHT;
        vc.vertex(m, 0, 1, z).color(255, 255, 255, 255).uv(u0, vTop).uv2(l).endVertex();
        vc.vertex(m, 0, 0, z).color(255, 255, 255, 255).uv(u0, vBot).uv2(l).endVertex();
        vc.vertex(m, 1, 0, z).color(255, 255, 255, 255).uv(u1, vBot).uv2(l).endVertex();
        vc.vertex(m, 1, 1, z).color(255, 255, 255, 255).uv(u1, vTop).uv2(l).endVertex();
        ps.popPose();
    }
}
