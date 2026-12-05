package dev.tonyd365.directorsystem.mixin;

import dev.tonyd365.directorsystem.client.Feeds;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Vanilla draws the player of this game only when the camera is on that player ({@code entity instanceof LocalPlayer && camera.getEntity()
 * != entity} skips it). While a camera picture is drawn the camera is the lens, so that rule would leave the player out of every picture:
 * the fourth {@code Camera.getEntity()} of {@code renderLevel} (the one in that rule) answers with the player then.
 */
@Mixin(LevelRenderer.class)
public class LevelRendererSelfMixin {
    @Redirect(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getEntity()Lnet/minecraft/world/entity/Entity;", ordinal = 3))
    private Entity directorsystem$self(Camera camera) {
        Entity self = Feeds.selfInPicture();
        return self != null ? self : camera.getEntity();
    }
}
