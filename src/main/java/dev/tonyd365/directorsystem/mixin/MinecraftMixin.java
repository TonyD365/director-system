package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.Cranes;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A right-click on a crane's grip (or any right-click while holding one) goes to the crane, not to the game. */
@Mixin(Minecraft.class)
public class MinecraftMixin {
    /** No hitting or digging while controlling a camera. */
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void directorsystem$noAttack(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.tonyd365.directorsystem.client.CamControlClient.active()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void directorsystem$noDig(boolean attacking, CallbackInfo ci) {
        if (dev.tonyd365.directorsystem.client.CamControlClient.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void directorsystem$useCrane(CallbackInfo ci) {
        if (dev.tonyd365.directorsystem.client.CamControlClient.active()) {
            dev.tonyd365.directorsystem.client.CamControlClient.click();
            ci.cancel();
        } else if (Cranes.click((Minecraft) (Object) this)) {
            ci.cancel();
        }
    }
}
