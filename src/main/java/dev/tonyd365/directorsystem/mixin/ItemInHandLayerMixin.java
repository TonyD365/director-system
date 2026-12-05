package dev.tonyd365.directorsystem.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tonyd365.directorsystem.client.ShoulderCameraLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player's handheld camera is on their shoulder ({@link ShoulderCameraLayer}): seen from outside (others, F5, camera pictures) it is not
 * drawn in the hand as well. The player's own first-person hand is drawn elsewhere and is unchanged.
 */
@Mixin(ItemInHandLayer.class)
public class ItemInHandLayerMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void directorsystem$onTheShoulder(LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm, PoseStack ps, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (ShoulderCameraLayer.onShoulder(entity, stack)) {
            ci.cancel();
        }
    }
}
