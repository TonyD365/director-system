package dev.tonyd365.directorsystem.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tonyd365.directorsystem.DeskBlockEntity;
import dev.tonyd365.directorsystem.DirectorSystem;
import dev.tonyd365.directorsystem.HandheldCameraItem;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * A player with a handheld camera in a hand carries it on that hand's shoulder (main hand: the main arm's side,
 * off hand: the other side). The lamps on it show the player's tally.
 */
public class ShoulderCameraLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public ShoulderCameraLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    /** The desk input a handheld camera in this stack is on, or null. */
    private static int[] slotOf(ItemStack stack) {
        if (!(stack.getItem() instanceof HandheldCameraItem) || stack.getTag() == null || !stack.getTag().contains("desk")) {
            return null;
        }
        return new int[] {stack.getTag().getInt("slot")};
    }

    /** Self-test only: false draws the held item as before, to compare. */
    public static volatile boolean hideHeld = true;

    /** Whether this stack, held by this entity, is shown on the shoulder (and so not in the hand). */
    public static boolean onShoulder(net.minecraft.world.entity.LivingEntity entity, ItemStack stack) {
        return hideHeld && entity instanceof AbstractClientPlayer p && !p.isSpectator() && !p.isInvisible() && stack.getItem() instanceof HandheldCameraItem;
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limb, float limbAmount, float partial, float age, float headYaw, float headPitch) {
        if (player.isSpectator() || player.isInvisible()) {
            return;
        }
        // which hand holds it decides the shoulder: main hand on the main arm's side, off hand on the other
        boolean main = player.getMainHandItem().getItem() instanceof HandheldCameraItem;
        if (!main && !(player.getOffhandItem().getItem() instanceof HandheldCameraItem)) {
            return;
        }
        ItemStack stack = main ? player.getMainHandItem() : player.getOffhandItem();
        HumanoidArm arm = main ? player.getMainArm() : player.getMainArm().getOpposite();
        int[] paired = slotOf(stack);   // a camera that is not paired is carried too, with its lamps dark
        int slot = paired == null ? 0 : paired[0];
        long desk = paired == null ? 0 : stack.getTag().getLong("desk");
        int tally = 0;
        for (DeskBlockEntity d : Feeds.desks) {
            if (paired != null && d.getBlockPos().asLong() == desk && player.getUUID().equals(d.men[slot])) {
                tally = d.tallyOf(slot).ordinal();
            }
        }
        var model = ((FabricBakedModelManager) Minecraft.getInstance().getModelManager()).getModel(CameraRenderer.head(tally));
        if (model == null) {
            return;
        }
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        // model space here is y down and x mirrored; the right arm is at -x
        ps.translate(arm == HumanoidArm.RIGHT ? -0.40F : 0.40F, -0.02F, -0.02F);
        ps.scale(-0.45F, -0.45F, 0.45F);
        CameraRenderer.drawMic(ps, buffers, light);
        ps.translate(-0.5, -0.75, -0.5);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(ps.last(), buffers.getBuffer(RenderType.cutout()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
