package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.Feeds;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A camera picture is drawn with the camera's own field of view, without touching the player's option (which only accepts 30 to 110). */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void directorsystem$fov(Camera camera, float partial, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (Feeds.fovOverride > 0) {
            cir.setReturnValue((double) Feeds.fovOverride);
        }
    }
}
