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
    /** Counts the real frames (the measurement of the frame rate: Feeds.frames). */
    @Inject(method = "render", at = @At("HEAD"))
    private void directorsystem$frame(float partial, long nanos, boolean tick, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        Feeds.frame(net.minecraft.client.Minecraft.getInstance());
    }

    /** A picture-sized render target has its own aspect ratio, not the window's. */
    @Inject(method = "getProjectionMatrix", at = @At("HEAD"), cancellable = true)
    private void directorsystem$projection(double fov, CallbackInfoReturnable<org.joml.Matrix4f> cir) {
        if (Feeds.aspect > 0) {
            cir.setReturnValue(new org.joml.Matrix4f().perspective((float) (fov * 0.01745329238474369D), Feeds.aspect, 0.05F, ((GameRenderer) (Object) this).getDepthFar()));
        }
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void directorsystem$fov(Camera camera, float partial, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (Feeds.fovOverride > 0) {
            cir.setReturnValue((double) Feeds.fovOverride);
        }
    }
}
